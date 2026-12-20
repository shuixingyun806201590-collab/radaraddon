package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.JammingEntry;
import com.yourname.radaraddon.JammingRegistry;
import com.yourname.radaraddon.RadarSeaMask;
import com.yourname.radaraddon.ew.GroundEwIndex;
import com.yourname.radaraddon.ew.GroundEwSpot;
import com.yourname.radaraddon.sensor.SensorAabbFaces;
import com.yourname.radaraddon.sensor.SensorBody;
import com.yourname.radaraddon.sensor.SensorCore;
import com.yourname.radaraddon.sensor.SensorFace;
import com.yourname.radaraddon.sensor.SensorHeightGrid;
import com.yourname.radaraddon.sensor.SensorJamSource;
import com.yourname.radaraddon.sensor.SensorSnapshot;
import com.yourname.radaraddon.sensor.RadarEmitterModel;
import com.yourname.radaraddon.vs2.ShipEchoProjector;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Main-thread ingest: VS poses + loaded heightmap → sensor snapshot. Never getBlockEntity.
 */
public final class SensorPlatform {
    private static final ConcurrentHashMap<Long, Long> TERRAIN_TICK = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Long> INGEST_TICK = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Long> BODY_TICK = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, SensorBody[]> BODY_FRAME = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Long> SHIPS_PUBLISH_TICK = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Integer> STRUCTURE_CURSOR = new ConcurrentHashMap<>();
    private static final int STRUCTURE_INTEREST_PER_TICK = 8;
    /** Terrain remains local; bodies are shared across the entire loaded dimension. */
    private static final ConcurrentHashMap<Long, double[]> INGEST_COVER = new ConcurrentHashMap<>();
    /** 地形网格按 32 格原点桶缓存；以前命中时返回“当前快照的地形”，可能是别处雷达的网格。 */
    private static final ConcurrentHashMap<Long, SensorHeightGrid> TERRAIN_GRID = new ConcurrentHashMap<>();
    private static final double COVER_SLACK = 64.0;
    /** 快速移动的载机每 2 tick 换一个 32 格桶；128 格粗桶内、5 s 内的网格直接复用（地形不会变，偏心 ≤~180 m）。 */
    private static final ConcurrentHashMap<Long, SensorHeightGrid> TERRAIN_COARSE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Long> TERRAIN_COARSE_TICK = new ConcurrentHashMap<>();
    private static final long TERRAIN_REUSE_TICKS = 100L;

    private SensorPlatform() {}

    public static long dimKey(ServerLevel sl) {
        if (sl == null) return 0L;
        return sl.dimension().location().hashCode() & 0xFFFFFFFFL;
    }

    public static void ingest(ServerLevel sl, Vec3 origin, double range) {
        if (sl == null || origin == null) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        if (!SensorCore.enabled()) return;
        long dim = dimKey(sl);
        long gt = sl.getGameTime();
        Long lastIngest = INGEST_TICK.get(dim);
        double[] cover = INGEST_COVER.get(dim);
        if (lastIngest != null && lastIngest == gt && covers(cover, origin, range)) {
            SeenTerrainAtlas.stampAround(sl, origin.x, origin.z, RadarSeaMask.seaLevel(sl, origin), gt);
            return;
        }
        INGEST_TICK.put(dim, gt);
        INGEST_COVER.put(dim, new double[]{origin.x, origin.y, origin.z, range});
        int sea = RadarSeaMask.seaLevel(sl, origin);
        SensorBody[] bodies = sharedBodies(sl, dim, gt);
        SeenTerrainAtlas.stampAround(sl, origin.x, origin.z, sea, gt);
        SensorHeightGrid grid = sampleTerrain(sl, origin, range, sea, dim, gt);
        List<SensorJamSource> jams = collectJams(sl);
        var climate=EmClimateAtlas.sample(sl,origin,sea,gt);
        SensorSnapshot snap = new SensorSnapshot(dim,
                SensorCore.bank().nextTerrain(),
                SensorCore.bank().nextDynamic(),
                SensorCore.bank().nextRadar(),
                gt, sl.getSeed(), sea,
                bodies, grid,
                jams.toArray(new SensorJamSource[0]),
                SeenTerrainAtlas.freeze(dim),
                climate,com.yourname.radaraddon.weather.RegionalWeatherAccess.enabled(sl)?EmClimateAtlas::receiver:null);
        SensorCore.publish(snap);
    }

    /** 同 tick 已有快照的船体半径与地形原点是否也覆盖这次查询。 */
    static boolean covers(double[] cover, Vec3 origin, double range) {
        if (cover == null || origin == null) return false;
        double dx = origin.x - cover[0], dy = origin.y - cover[1], dz = origin.z - cover[2];
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return d <= COVER_SLACK && range + d <= cover[3] + 1e-6;
    }

    public static void ingestShips(ServerLevel sl) {
        if (sl == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        if (!SensorCore.enabled()) return;
        long dim = dimKey(sl);
        long gt = sl.getGameTime();
        Long published = SHIPS_PUBLISH_TICK.get(dim);
        if (published != null && published == gt) return;
        SHIPS_PUBLISH_TICK.put(dim, gt);
        boolean refreshEnvironment = gt % 20 == 0;
        if (refreshEnvironment) {
            SeenTerrainAtlas.stampOccupants(sl);
        }
        SensorBody[] bodies = sharedBodies(sl, dim, gt);
        SensorSnapshot prev = SensorCore.snapshot(dim);
        Vec3 climateAt = bodies.length == 0
                ? new Vec3(0, prev.seaLevel, 0)
                : new Vec3(bodies[0].x, bodies[0].y, bodies[0].z);
        var climate=refreshEnvironment?EmClimateAtlas.sample(sl,climateAt,prev.seaLevel,gt):prev.climate;
        List<SensorJamSource> jams = collectJams(sl);
        SensorSnapshot snap = new SensorSnapshot(dim, prev.terrainVer,
                SensorCore.bank().nextDynamic(), prev.radarVer,
                gt, sl.getSeed(), prev.seaLevel,
                bodies, prev.terrain,
                jams.toArray(new SensorJamSource[0]),
                refreshEnvironment ? SeenTerrainAtlas.freeze(dim) : prev.seen,
                climate,com.yourname.radaraddon.weather.RegionalWeatherAccess.enabled(sl)?EmClimateAtlas::receiver:null);
        SensorCore.publish(snap);
    }

    /** No spatial query or chunk access. Local radars cannot erase another receiver's loaded targets. */
    private static SensorBody[] sharedBodies(ServerLevel sl, long dim, long tick) {
        Long last = BODY_TICK.get(dim);
        SensorBody[] previous = BODY_FRAME.get(dim);
        if (last != null && last == tick && previous != null) return previous;
        List<VsShipCache.CachedShip> ships = new ArrayList<>(VsShipCache.all(sl));
        SensorBody[] bodies = new SensorBody[ships.size()];
        for (int i = 0; i < ships.size(); i++) bodies[i] = toBody(sl, ships.get(i), tick);
        // Interest registration is bounded; the baker separately budgets all voxel and ray work.
        if (!ships.isEmpty()) {
            int first = Math.floorMod(STRUCTURE_CURSOR.getOrDefault(dim, 0), ships.size());
            int count = Math.min(STRUCTURE_INTEREST_PER_TICK, ships.size());
            String dimension = sl.dimension().location().toString();
            long bakeTick = sl.getServer() == null ? tick : sl.getServer().getTickCount();
            for (int i = 0; i < count; i++) EchoBake.interest(ships.get((first + i) % ships.size()).id(), dimension, bakeTick);
            STRUCTURE_CURSOR.put(dim, (first + count) % ships.size());
        }
        BODY_FRAME.put(dim, bodies);
        BODY_TICK.put(dim, tick);
        return bodies;
    }

    public static void clearDimension(ResourceKey<Level> dimension) {
        if (dimension == null) return;
        long dim = dimension.location().hashCode() & 0xFFFFFFFFL;
        BODY_TICK.remove(dim);
        SensorBody[] bodies = BODY_FRAME.remove(dim);
        if (bodies != null) for (SensorBody body : bodies) {
            com.yourname.radaraddon.sensor.EchoRingCache.clear(body.id);
            ShipEchoProjector.clear(body.id);
        }
        SHIPS_PUBLISH_TICK.remove(dim);
        STRUCTURE_CURSOR.remove(dim);
        INGEST_TICK.remove(dim);
        INGEST_COVER.remove(dim);
        // These legacy spatial keys combine the dimension hash with coordinates; dropping the small
        // shared terrain cache on unload avoids retaining stale world data without a second key format.
        TERRAIN_TICK.clear();
        TERRAIN_GRID.clear();
        TERRAIN_COARSE.clear();
        TERRAIN_COARSE_TICK.clear();
        EchoBake.clearDimension(dimension.location().toString());
    }

    public static List<SensorJamSource> collectJams(ServerLevel sl) {
        List<SensorJamSource> jams = new ArrayList<>();
        for (JammingEntry e : JammingRegistry.allActive(sl)) {
            Vec3 jp = VsShipCache.getRadarWorldPos(sl, e.jammerPos());
            jams.add(new SensorJamSource(0L, jp.x, jp.y, jp.z, 2.4, e.range()));
        }
        for (com.yourname.radaraddon.ew.EwJamSpot spot : JammingRegistry.allVictimSpots(sl)) {
            boolean known = false;
            double jx = 0, jy = 0, jz = 0, jvx = 0, jvy = 0, jvz = 0;
            var jammer = VsShipCache.get(sl, spot.jammerShipId);
            if (!jammer.isEmpty()) {
                Vec3 from = jammer.get().pos();
                Vec3 fromVel = jammer.get().vel() != null ? jammer.get().vel() : Vec3.ZERO;
                if (from != null) {
                    known = true;
                    jx = from.x;
                    jy = from.y;
                    jz = from.z;
                    jvx = fromVel.x;
                    jvy = fromVel.y;
                    jvz = fromVel.z;
                }
            }
            SensorJamSource legacy = new SensorJamSource(
                    SensorJamSource.KIND_VICTIM, spot.jammerShipId, spot.x, spot.y, spot.z, spot.power, spot.radius,
                    spot.ox, spot.oy, spot.oz, spot.halfDeg, spot.length,
                    known, jx, jy, jz, jvx, jvy, jvz,
                    com.yourname.radaraddon.ew.EwBurnThrough.FAST_CLOSING, 0, 0);
            jams.add(legacy.forReceiverModel(SensorJamSource.MODEL_LEGACY));
            var pod = com.yourname.radaraddon.ew.EwPodIndex.get(sl, spot.jammerShipId);
            if (pod != null && RadarEmitterModel.activePod(pod.powered(), pod.beamLive,
                    pod.mode == com.yourname.radaraddon.ew.EwMode.EA, sl.getGameTime(), pod.updatedTick)) {
                jams.add(RadarEmitterModel.pod(legacy));
            }
        }
        for (GroundEwSpot g : GroundEwIndex.all(sl)) {
            if (g == null || g.world == null) continue;
            SensorJamSource legacy = new SensorJamSource(
                    SensorJamSource.KIND_DOME, g.shipId, g.world.x, g.world.y, g.world.z, 3.2, GroundEwIndex.DOME_M,
                    0, 0, 0, 0, 1,
                    false, 0, 0, 0, 0, 0, 0,
                    0, g.iffCode, GroundEwIndex.BURN_THROUGH_M);
            jams.add(legacy.forReceiverModel(SensorJamSource.MODEL_LEGACY));
            jams.add(RadarEmitterModel.ground(legacy));
        }
        for (var station : com.yourname.radaraddon.ew.AiGroundEwIndex.noiseSources(sl)) {
            int iff = station.shipId == 0L ? 0 : IffRegistry.get(sl, station.shipId);
            SensorJamSource source = new SensorJamSource(
                    SensorJamSource.KIND_DOME, station.shipId, station.world.x, station.world.y, station.world.z,
                    0.0, 1.0, station.world.x, station.world.y, station.world.z, 0.0, 1.0,
                    false, 0, 0, 0, 0, 0, 0, 0, iff, 0);
            jams.add(RadarEmitterModel.ground(source));
        }
        return jams;
    }

    public static SensorBody toBody(VsShipCache.CachedShip ship, long gt) {
        return toBody(null, ship, gt);
    }

    public static SensorBody toBody(ServerLevel sl, VsShipCache.CachedShip ship, long gt) {
        if(sl!=null){var campaign=com.yourname.radaraddon.campaign.CampaignRuntime.unit(sl,ship.id());if(campaign!=null&&campaign.alive())return com.yourname.radaraddon.campaign.CampaignIntel.body(campaign,gt);}
        Vec3 p = ship.pos();
        Vec3 v = ship.vel() != null ? ship.vel() : Vec3.ZERO;
        SensorFace[] faces = SensorAabbFaces.box(ship.dx(), ship.dy(), ship.dz());
        var echo = ShipEchoProjector.get(ship.id());
        if (echo != null && echo.complete() && echo.hasBits()) {
            faces = SensorAabbFaces.fromOccupancy(ship.dx(), ship.dy(), ship.dz(),
                    echo.top(), ShipEchoProjector.GRID_W, ShipEchoProjector.GRID_H);
        }
        int iff = (SensorCore.iffInSnapshot() && sl != null) ? IffRegistry.get(sl, ship.id()) : 0;
        float bowX = 0f, bowZ = 0f, upX = 0f, upY = 1f, upZ = 0f;
        if (sl != null && com.yourname.radaraddon.sensor.EchoRingCache.has(ship.id())) {
            Object vs = VS2ReflectionHelper.getShipById(sl, ship.id());
            if (vs != null) {
                Vec3 fwd = VS2ReflectionHelper.getShipForward(vs);
                Vec3 up = VS2ReflectionHelper.transformDirectionToWorld(vs, 0, 1, 0);
                if (fwd != null) {
                    double h = Math.hypot(fwd.x, fwd.z);
                    if (h > 1.0e-4) {
                        bowX = (float) (fwd.x / h);
                        bowZ = (float) (fwd.z / h);
                    }
                }
                if (up != null && up.lengthSqr() > 1.0e-6) {
                    double ul = up.length();
                    upX = (float) (up.x / ul);
                    upY = (float) (up.y / ul);
                    upZ = (float) (up.z / ul);
                }
            }
        }
        // 位姿是缓存采样那一 tick 的；按采样 tick 打戳，内核才会把缓存滞后外推掉（高速机差一 tick 就是十几格）。
        long sampled = ship.updateTick() > 0L && ship.updateTick() <= gt ? ship.updateTick() : gt;
        return new SensorBody(ship.id(), p.x, p.y, p.z, v.x, v.y, v.z,
                ship.dx(), ship.dy(), ship.dz(), sampled, faces, false, false, false, null, iff,
                bowX, bowZ, upX, upY, upZ);
    }

    public static SensorBody ghost(long id, Vec3 p, Vec3 v, double dx, double dy, double dz,
                                  long gt, boolean friend) {
        return new SensorBody(id, p.x, p.y, p.z, v.x, v.y, v.z, dx, dy, dz, gt,
                SensorAabbFaces.box(dx, dy, dz), friend, false, true, "小型目标");
    }

    public static SensorBody decoy(long id, Vec3 p, long gt) {
        return decoy(id, p, Vec3.ZERO, gt);
    }

    public static SensorBody decoy(long id, Vec3 p, Vec3 v, long gt) {
        Vec3 vel = v != null ? v : Vec3.ZERO;
        return new SensorBody(id, p.x, p.y, p.z, vel.x, vel.y, vel.z, 12, 12, 12, gt,
                SensorAabbFaces.box(12, 12, 12), false, true, false, "中型目标");
    }

    private static SensorHeightGrid sampleTerrain(ServerLevel sl, Vec3 origin, double range,
                                                 int sea, long dim, long gt) {
        int qox = (int) Math.floor(origin.x / 32.0) * 32;
        int qoz = (int) Math.floor(origin.z / 32.0) * 32;
        long tKey = dim ^ (((long) qox) << 21) ^ (qoz & 0x1FFFFF);
        Long last = TERRAIN_TICK.get(tKey);
        int cell = SensorHeightGrid.CELL;
        int half = Math.min(80, Math.max(8, (int) (Math.min(range, 1280) / cell)));
        int originCx = Math.floorDiv(qox, cell);
        int originCz = Math.floorDiv(qoz, cell);
        SensorHeightGrid cached = TERRAIN_GRID.get(tKey);
        if (last != null && gt >= last && gt - last < 20 && cached != null && cached.half >= half) {
            return cached;
        }
        int cox = (int) Math.floor(origin.x / 128.0);
        int coz = (int) Math.floor(origin.z / 128.0);
        long cKey = dim ^ (((long) cox) << 24) ^ (coz & 0xFFFFFFL) ^ 0x5DEECE66DL;
        Long cAt = TERRAIN_COARSE_TICK.get(cKey);
        SensorHeightGrid coarse = TERRAIN_COARSE.get(cKey);
        if (cAt != null && coarse != null && gt >= cAt && gt - cAt < TERRAIN_REUSE_TICKS && coarse.half >= half) {
            return coarse;
        }
        TERRAIN_TICK.put(tKey, gt);
        if (TERRAIN_COARSE.size() > 256) {
            TERRAIN_COARSE_TICK.entrySet().removeIf(en -> gt - en.getValue() >= TERRAIN_REUSE_TICKS);
            TERRAIN_COARSE.keySet().removeIf(k -> !TERRAIN_COARSE_TICK.containsKey(k));
        }
        if (TERRAIN_GRID.size() > 256) {
            TERRAIN_TICK.entrySet().removeIf(en -> gt - en.getValue() >= 20);
            TERRAIN_GRID.keySet().removeIf(k -> !TERRAIN_TICK.containsKey(k));
        }
        int side = half * 2 + 1;
        short[] h = new short[side * side];
        for (int iz = -half; iz <= half; iz++) {
            for (int ix = -half; ix <= half; ix++) {
                int gx = (originCx + ix) * cell + 4;
                int gz = (originCz + iz) * cell + 4;
                int y = RadarTerrainLos.sampleLoadedHeight(sl, gx, gz, sea);
                if (y == Integer.MIN_VALUE) continue;
                int v = Math.max(1, Math.min(65535, y + 1));
                h[(iz + half) * side + (ix + half)] = (short) v;
            }
        }
        SensorHeightGrid grid = new SensorHeightGrid(originCx, originCz, half, sea, h);
        TERRAIN_GRID.put(tKey, grid);
        TERRAIN_COARSE.put(cKey, grid);
        TERRAIN_COARSE_TICK.put(cKey, gt);
        return grid;
    }
}
