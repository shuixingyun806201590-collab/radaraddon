package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.DataLinkRegistry;
import com.yourname.radaraddon.DeceptionRegistry;
import com.yourname.radaraddon.JammingRegistry;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.RadarSeaMask;
import com.yourname.radaraddon.VirtualTargetRegistry;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.ew.EwJamEval;
import com.yourname.radaraddon.ew.EwJamSpot;
import com.yourname.radaraddon.ew.EwMode;
import com.yourname.radaraddon.ew.EwPodIndex;
import com.yourname.radaraddon.ew.EwShipState;
import com.yourname.radaraddon.ew.GroundEwIndex;
import com.yourname.radaraddon.ew.GroundEwSpot;
import com.yourname.radaraddon.guidance.RadiatingEmitterEntry;
import com.yourname.radaraddon.guidance.RadiatingEmitterIndex;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RadarSightFramePacket;
import com.yourname.radaraddon.sensor.EchoRing;
import com.yourname.radaraddon.sensor.EchoRingCache;
import com.yourname.radaraddon.sensor.EmClimateSlice;
import com.yourname.radaraddon.sensor.PropagationChannel;
import com.yourname.radaraddon.sensor.RadarKernel;
import com.yourname.radaraddon.sensor.RadarQuery;
import com.yourname.radaraddon.sensor.RadarQueryMode;
import com.yourname.radaraddon.sensor.RadarSpan;
import com.yourname.radaraddon.sensor.SensorCore;
import com.yourname.radaraddon.sensor.SensorSnapshot;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Builds OP radar-sight frames from live kernel / consoles. */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RadarSightServer {

    private static final double WORLD_RANGE = 2500.0;
    private static final double VIZ_RANGE = 480.0;
    private static final int MAX_RADAR_BEAMS = 12;
    private static final int MAX_EW_BEAMS = 6;
    private static final int MAX_HITS = 96;
    private static final int MAX_CONTACTS = 40;
    private static final int MAX_STAMPS = 80;
    private static final int MAX_CLIMATE = 14;

    private static final Map<UUID, Boolean> ON = new ConcurrentHashMap<>();
    private static final Map<UUID, Byte> MODE = new ConcurrentHashMap<>();
    private static final Map<UUID, Short> LAYERS = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> XRAY = new ConcurrentHashMap<>();

    private RadarSightServer() {}

    public static boolean isOn(UUID id) {
        return Boolean.TRUE.equals(ON.get(id));
    }

    public static void setOn(UUID id, boolean on) {
        if (id == null) return;
        if (on) ON.put(id, true);
        else ON.remove(id);
    }

    public static byte mode(UUID id) {
        Byte m = MODE.get(id);
        return m == null ? RadarSightCommands.MODE_ALL : m;
    }

    public static void setMode(UUID id, byte mode) {
        if (id == null) return;
        MODE.put(id, mode);
    }

    public static short layers(UUID id) {
        Short s = LAYERS.get(id);
        return s == null ? RadarSightCommands.LAYER_ALL : s;
    }

    public static void setLayers(UUID id, short layers) {
        if (id == null) return;
        LAYERS.put(id, layers);
    }

    public static boolean xray(UUID id) {
        return Boolean.TRUE.equals(XRAY.get(id));
    }

    public static void setXray(UUID id, boolean on) {
        if (id == null) return;
        if (on) XRAY.put(id, true);
        else XRAY.remove(id);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        ON.remove(p.getUUID());
        MODE.remove(p.getUUID());
        LAYERS.remove(p.getUUID());
        XRAY.remove(p.getUUID());
    }

    public static void syncEmpty(ServerPlayer p, boolean on, byte mode) {
        if (p == null) return;
        RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> p),
                new RadarSightFramePacket(on, mode, List.of(), List.of(), List.of(), List.of(),
                        List.of(), List.of(), layers(p.getUUID()), xray(p.getUUID())));
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!(event.player instanceof ServerPlayer p)) return;
        if (!isOn(p.getUUID())) return;
        if (p.tickCount % 4 != 0) return;
        if (!p.hasPermissions(2)) {
            boolean echoOk = mode(p.getUUID()) == RadarSightCommands.MODE_ECHO
                    && com.yourname.radaraddon.ops.ServerOpsControl.echoSightEnabled(p.getServer());
            if (!echoOk) {
                setOn(p.getUUID(), false);
                syncEmpty(p, false, mode(p.getUUID()));
                return;
            }
        }
        if (!(p.level() instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        sendFrame(p, sl);
    }

    private static void sendFrame(ServerPlayer p, ServerLevel sl) {
        byte mode = mode(p.getUUID());
        if (mode == RadarSightCommands.MODE_ECHO) {
            RadarSightEcho echo = null;
            if (com.yourname.radaraddon.ops.ServerOpsControl.echoSightEnabled(sl.getServer())) {
                echo = aimEcho(p, sl);
            }
            RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> p),
                    new RadarSightFramePacket(true, mode, List.of(), List.of(), List.of(), List.of(),
                            List.of(), List.of(), layers(p.getUUID()), xray(p.getUUID()), echo));
            return;
        }
        int layers = layers(p.getUUID()) & 0xFFFF;
        boolean xray = xray(p.getUUID());
        Vec3 eye = p.position();
        List<RadarSightBeam> beams = new ArrayList<>();
        List<RadarSightHit> hits = new ArrayList<>();
        List<RadarSightContact> contacts = new ArrayList<>();
        List<RadarSightStamp> stamps = new ArrayList<>();
        List<RadarSightClimate> climates = new ArrayList<>();
        List<RadarSightClutterBin> clutter = new ArrayList<>();

        Set<BlockPos> consoles = new HashSet<>();
        double max2 = WORLD_RANGE * WORLD_RANGE;
        for (AntennaIndex.Entry e : AntennaIndex.entries(sl)) {
            Vec3 w = AntennaIndex.worldPos(sl, e.pos());
            if (w.distanceToSqr(eye) > max2) continue;
            BlockEntity raw = ExistingBlockEntities.get(sl, e.pos());
            if (!(raw instanceof RadarAntennaBlockEntity ant)) continue;
            consoles.addAll(ant.linkConsoles());
        }
        for (RadiatingEmitterEntry e : RadiatingEmitterIndex.all(sl).values()) {
            if (e == null || e.pos() == null) continue;
            Vec3 w = RadiatingEmitterIndex.worldPos(sl, e.pos());
            if (w.distanceToSqr(eye) > max2) continue;
            consoles.add(e.pos());
        }
        for (String ch : DataLinkRegistry.getAllChannels(sl)) {
            DataLinkRegistry.DataLinkEntry ent = DataLinkRegistry.getEntry(sl, ch);
            if (ent != null && ent.radarPos() != null) consoles.add(ent.radarPos());
        }
        consoles.addAll(RadarRegistry.getTrackingRadars(sl).keySet());
        // 地面站控制台经常没写进天线 softUsers，不能只靠船上绑定名单。
        ExistingBlockEntities.forEach(sl, p.blockPosition(), 192, 96, 192, be -> {
            if (be instanceof SearchRadarBlockEntity
                    || be instanceof AirborneRadarBlockEntity
                    || be instanceof TrackingRadarBlockEntity) {
                consoles.add(be.getBlockPos());
            }
        });

        List<BlockPos> ranked = new ArrayList<>(consoles);
        ranked.sort((a, b) -> Double.compare(sightDist2(sl, a, eye), sightDist2(sl, b, eye)));

        SensorSnapshot snap = SensorCore.snapshot(SensorPlatform.dimKey(sl));
        int sea = RadarSeaMask.seaLevel(sl, eye);

        SearchRadarBlockEntity nearestSr = null;
        BlockPos nearestSrPos = null;
        int used = 0;
        for (BlockPos pos : ranked) {
            if (used >= MAX_RADAR_BEAMS) break;
            BlockEntity be = ExistingBlockEntities.get(sl, pos);
            if (be instanceof SearchRadarBlockEntity sr && sr.isPowered()) {
                if (nearestSr == null) {
                    nearestSr = sr;
                    nearestSrPos = pos;
                }
                addSearch(sl, sr, pos, snap, sea, mode, layers, beams, hits, contacts, climates);
            } else if (be instanceof AirborneRadarBlockEntity ar && ar.isPowered()) {
                addAirborne(sl, ar, pos, snap, sea, mode, layers, beams, hits, contacts, climates);
            } else if (be instanceof TrackingRadarBlockEntity tr && tr.isPowered()) {
                addTracking(sl, tr, pos, snap, sea, mode, layers, beams, hits, contacts, climates);
            } else {
                continue;
            }
            used++;
        }

        if (wantClutter(mode, layers) && nearestSr != null && nearestSrPos != null) {
            clutter.add(sampleClutter(sl, nearestSr, nearestSrPos, snap, sea));
        }

        if (wantAtlas(mode, layers)) {
            SeenTerrainAtlas.collectNear(SensorPlatform.dimKey(sl), eye.x, eye.z, 192, MAX_STAMPS, xyz -> {
                if (stamps.size() >= MAX_STAMPS) return;
                stamps.add(new RadarSightStamp(xyz[0], xyz[1], xyz[2]));
            });
        }

        if (wantEw(mode, layers)) {
            addEwSight(sl, eye, mode, layers, beams, hits, contacts);
        }

        RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> p),
                new RadarSightFramePacket(true, mode, beams, hits, contacts, stamps,
                        climates, clutter, (short) layers, xray));
    }

    /** 准星 100 格内的船。只读已经算好的圈，这里不打射线。没圈的船先排队去算。 */
    private static RadarSightEcho aimEcho(ServerPlayer p, ServerLevel sl) {
        VsShipCache.update(sl);
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getLookAngle();
        VsShipCache.CachedShip surface = null;
        VsShipCache.CachedShip inside = null;
        double bestSurface = 100.0;
        for (VsShipCache.CachedShip ship : VsShipCache.queryAround(sl, eye, 160.0, Double.NEGATIVE_INFINITY)) {
            if (ship == null || ship.pos() == null) continue;
            AABB box = shipBox(ship);
            if (box.contains(eye)) {
                Vec3 ahead = eye.add(look.scale(8.0));
                if (inside == null && box.contains(ahead)) inside = ship;
                continue;
            }
            var hit = box.clip(eye, eye.add(look.scale(100.0)));
            if (hit.isEmpty()) continue;
            double t = hit.get().distanceTo(eye);
            if (t < bestSurface) {
                bestSurface = t;
                surface = ship;
            }
        }
        VsShipCache.CachedShip best = surface != null ? surface : inside;
        if (best == null) {
            p.displayClientMessage(Component.literal("准星没打到 100 格内的船"), true);
            return null;
        }
        EchoBake.watch(best.id(), sl.dimension().location().toString(), sl.getServer().getTickCount());
        EchoRing ring = EchoRingCache.get(best.id());
        if (ring == null || !ring.complete || ring.gloss == null || ring.hullX == null || ring.hullZ == null) {
            p.displayClientMessage(Component.literal("回波圈还在算，继续对准这艘船"), true);
            return null;
        }
        Object vs = VS2ReflectionHelper.getShipById(sl, best.id());
        Vec3 fwd = vs == null ? null : VS2ReflectionHelper.getShipForward(vs);
        Vec3 up = vs == null ? null : VS2ReflectionHelper.transformDirectionToWorld(vs, 0, 1, 0);
        if (fwd == null || up == null) return null;
        double fh = Math.hypot(fwd.x, fwd.z);
        if (fh < 1.0e-3) return null;
        float fx = (float) (fwd.x / fh);
        float fz = (float) (fwd.z / fh);
        double ul = up.length();
        if (ul < 1.0e-3) return null;
        float ux = (float) (up.x / ul);
        float uy = (float) (up.y / ul);
        float uz = (float) (up.z / ul);
        Vec3 c = best.pos().add(ux * best.dy() * 0.5 + ux * 0.8, uy * best.dy() * 0.5 + uy * 0.8,
                uz * best.dy() * 0.5 + uz * 0.8);
        int n = ring.az.length;
        int[] rangeM = new int[n];
        for (int i = 0; i < n; i++) {
            rangeM[i] = EchoSightRange.meters(i / EchoRing.AZ, ring.az[i]);
        }
        return new RadarSightEcho((float) c.x, (float) c.y, (float) c.z, fx, 0f, fz, ux, uy, uz,
                ring.gloss, ring.hullX, ring.hullZ, rangeM);
    }

    private static double sightDist2(ServerLevel sl, BlockPos pos, Vec3 eye) {
        if (pos == null || eye == null) return Double.POSITIVE_INFINITY;
        double d = AntennaIndex.worldPos(sl, pos).distanceToSqr(eye);
        RadiatingEmitterEntry e = RadiatingEmitterIndex.all(sl).get(pos.immutable());
        if (e != null && e.rf() != null && !e.rf().equals(pos)) {
            d = Math.min(d, AntennaIndex.worldPos(sl, e.rf()).distanceToSqr(eye));
        }
        return d;
    }

    private static AABB shipBox(VsShipCache.CachedShip ship) {
        Vec3 c = ship.pos();
        return new AABB(
                c.x - ship.dx() * 0.5, c.y - ship.dy() * 0.5, c.z - ship.dz() * 0.5,
                c.x + ship.dx() * 0.5, c.y + ship.dy() * 0.5, c.z + ship.dz() * 0.5).inflate(2.0);
    }

    private static boolean want(byte mode, byte layer) {
        return mode == RadarSightCommands.MODE_ALL || mode == layer;
    }

    private static boolean wantSweep(byte mode) {
        return mode == RadarSightCommands.MODE_ALL
                || mode == RadarSightCommands.MODE_SWEEP
                || mode == RadarSightCommands.MODE_EM
                || mode == RadarSightCommands.MODE_RF;
    }

    private static boolean wantLos(byte mode, int layers) {
        if (mode == RadarSightCommands.MODE_LOS || mode == RadarSightCommands.MODE_ALL) return true;
        return mode == RadarSightCommands.MODE_EM
                && RadarSightCommands.layerOn(layers, RadarSightCommands.LAYER_FRESNEL);
    }

    private static boolean wantLock(byte mode, int layers) {
        if (mode == RadarSightCommands.MODE_LOCK || mode == RadarSightCommands.MODE_ALL) return true;
        return mode == RadarSightCommands.MODE_EM
                && RadarSightCommands.layerOn(layers, RadarSightCommands.LAYER_MTI);
    }

    private static boolean wantAtlas(byte mode, int layers) {
        if (!RadarSightCommands.layerOn(layers, RadarSightCommands.LAYER_ATLAS)) return false;
        return mode == RadarSightCommands.MODE_ATLAS || mode == RadarSightCommands.MODE_ALL;
    }

    private static boolean wantClimate(byte mode, int layers) {
        if (mode != RadarSightCommands.MODE_ALL && mode != RadarSightCommands.MODE_EM) return false;
        int em = RadarSightCommands.LAYER_RAIN | RadarSightCommands.LAYER_FOG
                | RadarSightCommands.LAYER_DUCT | RadarSightCommands.LAYER_SKIP
                | RadarSightCommands.LAYER_SAG;
        return (layers & em) != 0;
    }

    private static boolean wantClutter(byte mode, int layers) {
        if (!RadarSightCommands.layerOn(layers, RadarSightCommands.LAYER_CLUTTER)) return false;
        return mode == RadarSightCommands.MODE_ALL
                || mode == RadarSightCommands.MODE_EM
                || mode == RadarSightCommands.MODE_SWEEP;
    }

    private static boolean wantEw(byte mode, int layers) {
        if (!RadarSightCommands.layerOn(layers, RadarSightCommands.LAYER_EW)) return false;
        return mode == RadarSightCommands.MODE_ALL
                || mode == RadarSightCommands.MODE_SWEEP
                || mode == RadarSightCommands.MODE_EM;
    }

    private static boolean wantSpark(byte mode) {
        return mode == RadarSightCommands.MODE_ALL
                || mode == RadarSightCommands.MODE_SWEEP
                || mode == RadarSightCommands.MODE_EM;
    }

    private static void addEwSight(ServerLevel sl, Vec3 eye, byte mode, int layers,
                                   List<RadarSightBeam> beams, List<RadarSightHit> hits,
                                   List<RadarSightContact> contacts) {
        double max2 = WORLD_RANGE * WORLD_RANGE;
        int ewBeams = 0;
        for (EwJamSpot spot : JammingRegistry.allVictimSpots(sl)) {
            if (spot == null) continue;
            Vec3 vic = new Vec3(spot.x, spot.y, spot.z);
            if (vic.distanceToSqr(eye) > max2) continue;
            Vec3 jammer = VsShipCache.get(sl, spot.jammerShipId).map(s -> s.pos()).orElse(vic.add(0, 14, 0));
            float hdg = (float) Math.toDegrees(Math.atan2(vic.z - jammer.z, vic.x - jammer.x));
            float rng = (float) Math.max(12.0, spot.isBeam() ? spot.length : jammer.distanceTo(vic));
            float half = spot.isBeam() ? (float) spot.halfDeg : 10f;
            if (wantSweep(mode) && ewBeams < MAX_EW_BEAMS) {
                beams.add(new RadarSightBeam(
                        (float) jammer.x, (float) jammer.y, (float) jammer.z,
                        hdg, hdg, half, rng, RadarSightBeam.KIND_JAM, false, true,
                        2f, 16f, 8f, (byte) 0, 0f, 0f));
                ewBeams++;
            }
            if (wantSpark(mode)) sparkleJam(jammer, vic, hits, 12);
            if (contacts.size() < MAX_CONTACTS) {
                byte flags = EwJamEval.at(sl, vic, null).hdn ? RadarSightContact.FLAG_HDN : 0;
                contacts.add(new RadarSightContact(
                        (float) jammer.x, (float) jammer.y, (float) jammer.z,
                        (float) vic.x, (float) vic.y, (float) vic.z,
                        RadarSightContact.JAM, 0.12f, 0.92f, 0, 0f, flags));
            }
        }
        for (EwShipState st : EwPodIndex.all(sl)) {
            if (st == null || !st.powered()) continue;
            if (st.mode != EwMode.EP && st.mode != EwMode.GST) continue;
            var ship = VsShipCache.get(sl, st.shipId);
            if (ship.isEmpty()) continue;
            Vec3 own = ship.get().pos();
            if (own.distanceToSqr(eye) > max2) continue;
            Vec3 decoy = st.decoyPos;
            if (decoy == null || decoy.lengthSqr() < 1.0) {
                var ids = DeceptionRegistry.getDecoyIds(sl, st.shipId);
                if (!ids.isEmpty()) {
                    decoy = VirtualTargetRegistry.getPos(sl, ids.get(0)).orElse(Vec3.ZERO);
                }
            }
            if (decoy == null || decoy.lengthSqr() < 1.0) continue;
            float hdg = (float) Math.toDegrees(Math.atan2(decoy.z - own.z, decoy.x - own.x));
            float rng = (float) Math.max(8.0, own.distanceTo(decoy));
            if (wantSweep(mode) && ewBeams < MAX_EW_BEAMS) {
                beams.add(new RadarSightBeam(
                        (float) own.x, (float) own.y, (float) own.z,
                        hdg, hdg, 6f, rng, RadarSightBeam.KIND_DECOY, false, false,
                        0f, 10f, 6f, (byte) 0, 0f, 0f));
                ewBeams++;
            }
            if (contacts.size() < MAX_CONTACTS) {
                contacts.add(new RadarSightContact(
                        (float) own.x, (float) own.y, (float) own.z,
                        (float) decoy.x, (float) decoy.y, (float) decoy.z,
                        RadarSightContact.DECOY, 0.35f, 0.55f, 0));
            }
        }
        if (want(mode, RadarSightCommands.MODE_SWEEP)
                || mode == RadarSightCommands.MODE_EM
                || mode == RadarSightCommands.MODE_ALL) {
            int nDome = 0;
            for (GroundEwSpot g : GroundEwIndex.all(sl)) {
                if (g == null || g.world == null) continue;
                if (g.world.distanceToSqr(eye) > max2) continue;
                if (nDome >= 2 || ewBeams >= MAX_EW_BEAMS) break;
                beams.add(new RadarSightBeam(
                        (float) g.world.x, (float) g.world.y + 4f, (float) g.world.z,
                        45f, 135f, 42f, (float) GroundEwIndex.DOME_M, RadarSightBeam.KIND_JAM,
                        false, false, 8f, 20f, 4f, (byte) 0, 0f, 0f));
                if (wantSpark(mode)) sparkleJam(g.world, g.world, hits, 8);
                nDome++;
                ewBeams++;
            }
        }
    }

    private static void sparkleJam(Vec3 from, Vec3 around, List<RadarSightHit> hits, int n) {
        if (from == null || around == null || hits == null) return;
        long h = Double.doubleToLongBits(around.x * 17.0 + around.z)
                ^ Double.doubleToLongBits(around.y + 1.3);
        for (int i = 0; i < n && hits.size() < MAX_HITS; i++) {
            h = h * 6364136223846793005L + 1L;
            double ox = around.x + (((h >> 16) & 31) - 16) * 0.85;
            double oy = around.y + (((h >> 24) & 15) - 4) * 0.7;
            double oz = around.z + (((h >> 8) & 31) - 16) * 0.85;
            hits.add(new RadarSightHit((float) from.x, (float) from.y, (float) from.z,
                    (float) ox, (float) oy, (float) oz, RadarSightHit.JAM_SPARK, 0.18f));
        }
    }

    private static void addSearch(ServerLevel sl, SearchRadarBlockEntity sr, BlockPos pos,
                                  SensorSnapshot snap, int sea, byte mode, int layers,
                                  List<RadarSightBeam> beams, List<RadarSightHit> hits,
                                  List<RadarSightContact> contacts, List<RadarSightClimate> climates) {
        ScanContext ctx = ScanContext.forSearch(sr, sl, pos);
        Vec3 o = ctx.origin;
        float viz = (float) Math.min(VIZ_RANGE, ctx.maxRange);
        RadarQueryMode qm = sr.getRadarMode() == SearchRadarBlockEntity.RadarMode.TWS
                ? RadarQueryMode.TWS : RadarQueryMode.RWS;
        RadarQuery q = SensorScanOps.queryFrom(ctx, sl, qm);
        q.maxRange = viz;
        RadarQuery live = SensorScanOps.searchQuery(sr, sl, pos, ctx);
        byte kind = qm == RadarQueryMode.TWS ? RadarSightBeam.KIND_TWS : RadarSightBeam.KIND_SEARCH;
        boolean dwell = ctx.rotatingBeam && kind == RadarSightBeam.KIND_SEARCH;
        if (wantSweep(mode)) {
            beams.add(makeBeam(o, ctx, q, beamRange(snap, live, ctx.headingDeg, q.pitchDeg, viz),
                    kind, q.lookDown, dwell));
        }
        maybeClimate(snap, o, viz, (float) ctx.headingDeg, mode, layers, climates);
        if (wantSpark(mode) && com.yourname.radaraddon.sensor.RadarJamRules.anyJam(sr.getLastJam())) {
            sparkleJam(o, o, hits, 10);
        }
        if (wantLos(mode, layers)) {
            probeKernel(snap, q, live, ctx.headingDeg, ctx.prevHeadingDeg, ctx.halfAngleDeg, viz, dwell, hits);
        }
        if (wantLock(mode, layers)) {
            boolean hdn = sr.getLastJam().hdn;
            Set<Long> fresh = new HashSet<>();
            var frame = sr.lastSensorFrame();
            if (frame != null) {
                for (RadarSpan s : frame.spans) {
                    if (s == null) continue;
                    fresh.add(s.shipId);
                    byte ck = s.friend ? RadarSightContact.FRIEND
                            : (s.clutterMasked ? RadarSightContact.MASKED : RadarSightContact.PAINT);
                    addContact(sl, snap, q, o, s.cx, s.cy, s.cz, ck, s.snr, s.pd,
                            sr.paintAgeTicks(s.shipId), s.vx, s.vy, s.vz, hdn, contacts);
                    maybeFold(o, q, s.cx, s.cy, s.cz, s.snr, s.pd, contacts);
                    if (contacts.size() >= MAX_CONTACTS) break;
                }
            }
            for (var r : sr.getScanResults()) {
                if (r == null || fresh.contains(r.shipId)) continue;
                byte ck = r.iffFriend ? RadarSightContact.FRIEND : RadarSightContact.COAST;
                Vec3 c = r.center;
                addContact(sl, snap, q, o, c.x, c.y, c.z, ck, 0.25f, 0f,
                        sr.paintAgeTicks(r.shipId), 0, 0, 0, hdn, contacts);
                if (contacts.size() >= MAX_CONTACTS) break;
            }
        }
    }

    private static void addAirborne(ServerLevel sl, AirborneRadarBlockEntity ar, BlockPos pos,
                                    SensorSnapshot snap, int sea, byte mode, int layers,
                                    List<RadarSightBeam> beams, List<RadarSightHit> hits,
                                    List<RadarSightContact> contacts, List<RadarSightClimate> climates) {
        ScanContext ctx = ScanContext.forAirborne(ar, sl, pos);
        Vec3 o = ctx.origin;
        float viz = (float) Math.min(VIZ_RANGE, ctx.maxRange);
        RadarQueryMode qm = RadarQueryMode.RWS;
        if (ar.getMode() == AirborneRadarBlockEntity.AirborneMode.STT) qm = RadarQueryMode.STT;
        else if (ar.getMode() == AirborneRadarBlockEntity.AirborneMode.TWS) qm = RadarQueryMode.TWS;
        RadarQuery q = SensorScanOps.queryFrom(ctx, sl, qm);
        // fillAirborne sends this query at full range and the default ray budget.
        RadarQuery live = q.copy();
        q.maxRange = viz;
        if (wantSweep(mode)) {
            beams.add(makeBeam(o, ctx, q, beamRange(snap, live, ctx.headingDeg, q.pitchDeg, viz),
                    RadarSightBeam.KIND_AIR, q.lookDown, ctx.rotatingBeam));
        }
        maybeClimate(snap, o, viz, (float) ctx.headingDeg, mode, layers, climates);
        if (wantSpark(mode) && com.yourname.radaraddon.sensor.RadarJamRules.anyJam(ar.getLastJam())) {
            sparkleJam(o, o, hits, 10);
        }
        if (wantLos(mode, layers)) {
            probeKernel(snap, q, live, ctx.headingDeg, ctx.prevHeadingDeg, ctx.halfAngleDeg, viz,
                    ctx.rotatingBeam, hits);
        }
        if (wantLock(mode, layers)) {
            boolean hdn = ar.getLastJam().hdn;
            var frame = ar.lastSensorFrame();
            java.util.HashMap<Long, RadarSpan> byId = new java.util.HashMap<>();
            if (frame != null) {
                for (RadarSpan s : frame.spans) {
                    if (s != null) byId.put(s.shipId, s);
                }
            }
            for (var t : ar.getSearchResults()) {
                if (t == null || t.pos() == null) continue;
                RadarSpan s = byId.get(t.shipId);
                byte ck = t.iffFriend() ? RadarSightContact.FRIEND
                        : (t.jammed() ? RadarSightContact.MASKED : RadarSightContact.PAINT);
                Vec3 c = t.pos();
                float snr = s != null ? s.snr : 0.4f;
                float pd = s != null ? s.pd : 0.4f;
                double vx = s != null ? s.vx : 0;
                double vy = s != null ? s.vy : 0;
                double vz = s != null ? s.vz : 0;
                addContact(sl, snap, q, o, c.x, c.y, c.z, ck, snr, pd, 0, vx, vy, vz, hdn, contacts);
                maybeFold(o, q, c.x, c.y, c.z, snr, pd, contacts);
                if (contacts.size() >= MAX_CONTACTS) return;
            }
        }
    }

    private static void addTracking(ServerLevel sl, TrackingRadarBlockEntity tr, BlockPos pos,
                                    SensorSnapshot snap, int sea, byte mode, int layers,
                                    List<RadarSightBeam> beams, List<RadarSightHit> hits,
                                    List<RadarSightContact> contacts, List<RadarSightClimate> climates) {
        ScanContext ctx = ScanContext.forTracking(tr, sl, pos);
        Vec3 o = ctx.origin;
        float viz = (float) Math.min(VIZ_RANGE, tr.getLockRange());
        RadarQuery q = SensorScanOps.queryFrom(ctx, sl, RadarQueryMode.STT);
        q.maxRange = viz;
        q.halfAzDeg = ctx.halfAngleDeg;
        RadarQuery live = SensorScanOps.trackingQuery(sl, o, tr.getLockedShipId(), ctx);
        if (wantSweep(mode)) {
            beams.add(makeBeam(o, ctx, q, beamRange(snap, live, ctx.headingDeg, q.pitchDeg, viz),
                    RadarSightBeam.KIND_STT, q.lookDown, false));
        }
        maybeClimate(snap, o, viz, (float) ctx.headingDeg, mode, layers, climates);
        if (wantSpark(mode) && com.yourname.radaraddon.sensor.RadarJamRules.anyJam(tr.getLastJam())) {
            sparkleJam(o, o, hits, 12);
        }
        if (wantLos(mode, layers)) {
            probeKernel(snap, q, live, ctx.headingDeg, Float.NaN, ctx.halfAngleDeg, viz, false, hits);
        }
        if (wantLock(mode, layers) && tr.getLockedShipId() != 0) {
            boolean hdn = tr.getLastJam().hdn;
            VsShipCache.get(sl, tr.getLockedShipId()).ifPresent(s -> {
                Vec3 c = s.pos();
                float los = SensorRf.clarity(sl, o, c, SensorRf.lambdaOf(tr.getRadarBand()));
                Vec3 vel = s.vel() != null ? s.vel() : Vec3.ZERO;
                addContact(sl, snap, q, o, c.x, c.y, c.z, RadarSightContact.LOCK,
                        los, los >= RadarKernel.LOCK_MIN ? 1f : 0f, 0,
                        vel.x, vel.y, vel.z, hdn, contacts);
                maybeFold(o, q, c.x, c.y, c.z, los, los >= RadarKernel.LOCK_MIN ? 1f : 0f, contacts);
            });
        }
    }

    private static void maybeClimate(SensorSnapshot snap, Vec3 o, float viz, float headingDeg,
                                     byte mode, int layers, List<RadarSightClimate> climates) {
        if (!wantClimate(mode, layers) || climates.size() >= MAX_CLIMATE || o == null) return;
        climates.add(RadarSightClimate.of(PropagationChannel.climate(snap),
                (float) o.x, (float) o.y, (float) o.z, viz, headingDeg));
    }

    private static RadarSightClutterBin sampleClutter(ServerLevel sl, SearchRadarBlockEntity sr, BlockPos pos,
                                                     SensorSnapshot snap, int sea) {
        ScanContext ctx = ScanContext.forSearch(sr, sl, pos);
        RadarQuery q = SensorScanOps.queryFrom(ctx, sl, RadarQueryMode.RWS);
        float viz = (float) Math.min(VIZ_RANGE, ctx.maxRange);
        q.maxRange = viz;
        RadarQuery live = SensorScanOps.searchQuery(sr, sl, pos, ctx);
        EmClimateSlice cl = PropagationChannel.climate(snap);
        boolean seaBiome = cl.biomeClass <= EmClimateSlice.BIOME_DEEP
                || cl.biomeClass == EmClimateSlice.BIOME_UNKNOWN
                || cl.biomeClass == EmClimateSlice.BIOME_COAST
                || ctx.origin.y < sea + 12;
        byte[] pwr = new byte[RadarSightClutterBin.CELLS];
        double span = Math.max(32.0, ctx.halfAngleDeg * 4.0);
        double from = ctx.headingDeg - span * 0.5;
        for (int a = 0; a < RadarSightClutterBin.AZ; a++) {
            double az = from + (a + 0.5) * span / RadarSightClutterBin.AZ;
            double el = q.lookDown ? q.pitchDeg - q.elBelowDeg : q.pitchDeg;
            float hit = RadarKernel.firstReturn(snap, live, az, el);
            for (int r = 0; r < RadarSightClutterBin.RNG; r++) {
                double rng = (r + 0.5) / RadarSightClutterBin.RNG * viz;
                float p = PropagationChannel.clutterPower(snap, q, rng, el, q.lookDown);
                if (hit > 0f && rng > hit) p *= 0.35f;
                int v = (int) Math.max(0, Math.min(255, p * 160f));
                pwr[a * RadarSightClutterBin.RNG + r] = (byte) v;
            }
        }
        return new RadarSightClutterBin(
                (float) ctx.origin.x, (float) ctx.origin.y, (float) ctx.origin.z, viz,
                (float) ctx.headingDeg, (float) Math.max(ctx.halfAngleDeg, span * 0.5),
                q.lookDown, seaBiome, pwr);
    }

    private static RadarSightBeam makeBeam(Vec3 o, ScanContext ctx, RadarQuery q, float range,
                                          byte kind, boolean lookDown, boolean dwell) {
        return new RadarSightBeam((float) o.x, (float) o.y, (float) o.z,
                (float) ctx.headingDeg, ctx.prevHeadingDeg, (float) ctx.halfAngleDeg,
                range, kind, lookDown, dwell,
                (float) ctx.pitchDeg, (float) ctx.halfElDeg, (float) ctx.elBelowDeg, ctx.elPattern,
                RadarKernel.unambRange(q.prfHz), RadarKernel.multipathNullRange(q, 12.0),
                ctx.freqGhz, ctx.feedHpbw, ctx.apW, ctx.apH, ctx.apertureEff);
    }

    private static void addContact(ServerLevel sl, SensorSnapshot snap, RadarQuery q, Vec3 o,
                                   double tx, double ty, double tz, byte kind, float snr, float pd,
                                   int coast, double vx, double vy, double vz, boolean hdn,
                                   List<RadarSightContact> contacts) {
        if (o == null || contacts.size() >= MAX_CONTACTS) return;
        byte flags = 0;
        if (q != null && q.lookDown) flags |= RadarSightContact.FLAG_LOOKDOWN;
        if (hdn) flags |= RadarSightContact.FLAG_HDN;
        float vr = 0f;
        double dx = tx - o.x, dy = ty - o.y, dz = tz - o.z;
        double R = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (R > 1.0) {
            vr = (float) ((vx * dx + vy * dy + vz * dz) / R);
            if (snap != null && q != null) {
                double mti = PropagationChannel.mtiMul(snap, q, vx, vy, vz, dx, dy, dz, q.lookDown);
                if (mti < 0.45) flags |= RadarSightContact.FLAG_MTI_NOTCH;
            }
        }
        contacts.add(new RadarSightContact((float) o.x, (float) o.y, (float) o.z,
                (float) tx, (float) ty, (float) tz, kind, snr, pd, coast, vr, flags));
    }

    private static void maybeFold(Vec3 o, RadarQuery q, double tx, double ty, double tz,
                                  float snr, float pd, List<RadarSightContact> contacts) {
        if (o == null || q == null || contacts.size() >= MAX_CONTACTS) return;
        float u = RadarKernel.unambRange(q.prfHz);
        if (u < 80f) return;
        double dx = tx - o.x, dy = ty - o.y, dz = tz - o.z;
        double R = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (R <= u + 12) return;
        double fold = R % u;
        if (fold < 10) fold = Math.max(16, u * 0.12);
        double s = fold / R;
        contacts.add(new RadarSightContact((float) o.x, (float) o.y, (float) o.z,
                (float) (o.x + dx * s), (float) (o.y + dy * s), (float) (o.z + dz * s),
                RadarSightContact.FOLD, snr * 0.45f, pd * 0.45f, 0));
    }

    /**
     * {@code live} is the radar's live kernel query (full range and ray budget), so the
     * terrain return uses the same sample distances as its clutter map; {@code viz} only clips.
     */
    private static float beamRange(SensorSnapshot snap, RadarQuery live, double heading, double elDeg, float viz) {
        float r = RadarKernel.firstReturn(snap, live, heading, elDeg);
        if (r > 0f && r < viz) return r;
        return viz;
    }

    private static void probeKernel(SensorSnapshot snap, RadarQuery q, RadarQuery live, double heading, float prev,
                                    double half, float viz, boolean dwell, List<RadarSightHit> hits) {
        if (snap == null || q == null || hits.size() >= MAX_HITS) return;
        int rays = dwell ? 9 : 7;
        double from = heading - half;
        double to = heading + half;
        if (dwell && !Float.isNaN(prev)) {
            double span = ScanContext.normalizeAngle(heading - prev);
            if (Math.abs(span) <= 80) {
                from = prev - half;
                to = heading + half;
                if (span < 0) {
                    from = heading - half;
                    to = prev + half;
                }
            }
        }
        for (int i = 0; i < rays && hits.size() < MAX_HITS; i++) {
            double az = from + (to - from) * (i / (double) Math.max(1, rays - 1));
            kernelRay(snap, q, live, az, q.pitchDeg, viz, hits);
        }
        int nEl = q.elPattern == RadarQuery.EL_FAN ? 5 : 3;
        double el0 = q.pitchDeg - q.elBelowDeg;
        double el1 = q.pitchDeg + q.halfElDeg;
        for (int i = 0; i < nEl && hits.size() < MAX_HITS; i++) {
            double el = nEl <= 1 ? q.pitchDeg : el0 + (el1 - el0) * (i / (double) (nEl - 1));
            kernelRay(snap, q, live, heading, el, viz, hits);
        }
    }

    private static void kernelRay(SensorSnapshot snap, RadarQuery q, RadarQuery live, double azDeg, double elDeg,
                                  float viz, List<RadarSightHit> hits) {
        double az = Math.toRadians(azDeg);
        double el = Math.toRadians(elDeg);
        double ce = Math.cos(el), se = Math.sin(el);
        double c = Math.cos(az), s = Math.sin(az);
        double tx = q.ox + c * ce * viz;
        double ty = q.oy + se * viz;
        double tz = q.oz + s * ce * viz;
        float clear = RadarKernel.ridgeClarity(snap, q, tx, ty, tz);
        float r = RadarKernel.firstReturn(snap, live, azDeg, elDeg);
        if (r > 0f && r <= viz) {
            double hx = q.ox + c * ce * r;
            double hy = q.oy + se * r;
            double hz = q.oz + s * ce * r;
            int ground = snap.heightAt(hx, hz);
            byte kind;
            if (ground != Integer.MIN_VALUE && hy < ground + 3.5) {
                kind = Math.abs(elDeg - q.pitchDeg) < 2.5 ? RadarSightHit.LAND : RadarSightHit.CLUTTER;
            } else {
                kind = RadarSightHit.RIDGE;
            }
            if (kind == RadarSightHit.RIDGE) {
                float[] peak = RadarKernel.ridgePeak(snap, q, tx, ty, tz);
                if (peak != null) {
                    hx = peak[0];
                    hy = peak[1];
                    hz = peak[2];
                }
            }
            hits.add(new RadarSightHit((float) q.ox, (float) q.oy, (float) q.oz,
                    (float) hx, (float) hy, (float) hz, kind, clear));
            EmClimateSlice cl = PropagationChannel.climate(snap);
            if (cl.skipMaxR > cl.skipMinR + 8 && hits.size() < MAX_HITS) {
                double sr = 0.5 * (cl.skipMinR + cl.skipMaxR);
                if (sr > 8 && sr <= viz) {
                    hits.add(new RadarSightHit((float) q.ox, (float) q.oy, (float) q.oz,
                            (float) (q.ox + c * ce * sr), (float) (q.oy + se * sr),
                            (float) (q.oz + s * ce * sr), RadarSightHit.SKIP, 0.18f));
                }
            }
            if (cl.ducting() && r > 180 && hits.size() < MAX_HITS) {
                hits.add(new RadarSightHit((float) q.ox, (float) q.oy, (float) q.oz,
                        (float) hx, (float) hy, (float) hz, RadarSightHit.DUCT, clear));
            }
            return;
        }
        float[] peak = RadarKernel.ridgePeak(snap, q, tx, ty, tz);
        if (peak != null) {
            hits.add(new RadarSightHit((float) q.ox, (float) q.oy, (float) q.oz,
                    peak[0], peak[1], peak[2], RadarSightHit.RIDGE, clear));
            return;
        }
        boolean unknown = false;
        for (double d = 16; d <= viz; d += 24) {
            if (snap.heightAt(q.ox + c * ce * d, q.oz + s * ce * d) == Integer.MIN_VALUE) {
                unknown = true;
                break;
            }
        }
        if (unknown) {
            hits.add(new RadarSightHit((float) q.ox, (float) q.oy, (float) q.oz,
                    (float) tx, (float) ty, (float) tz, RadarSightHit.UNKNOWN, 1f));
        }
    }
}
