package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.DataLinkRegistry;
import com.yourname.radaraddon.DeceptionRegistry;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ScanExposureRegistry;
import com.yourname.radaraddon.VirtualTargetRegistry;
import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.ShipScanResult;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 雷达机驱天线 + 扫描（PL-008 D3a，从 SearchRadarBlockEntity.driveAntenna / performScan 原样搬出）。
 * 搜索雷达 BE 与操作台核心共用；键 = {@link RadarSetHost#radarSetPos()}。只在服务端主线程调用（drive 客户端也调）。
 */
public final class RadarSetScan {

    /** 钻进山影：残影约 2.4s 钉在最后可见点。 */
    private static final int TERRAIN_COAST_TTL = 48;

    private RadarSetScan() {}

    public static void drive(Level level, BlockPos console, RadarSetState s) {
        if (level == null || s == null || !s.active()) return;
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(level, console);
        RadarSetAntennaCmd cmd = RadarSetAntennaCmd.decide(true, ant != null, ant != null && ant.isOwner(console),
                () -> TrackingRadarBlockEntity.isLockedUsingDish(level, ant.getBlockPos()),
                // 火控已脱锁但船坞姿态包没到：客户端碟还钉在盯视上，不交还 TWS 永远转不起来
                () -> ant.driveMode() == RadarAntennaBlockEntity.Drive.STARE,
                s.tws);
        if (cmd == RadarSetAntennaCmd.NONE) return;
        if (cmd.endStare()) ant.endStare();
        if (cmd.sector()) {
            ant.commandSector(RadarAntennaBlockEntity.PRI_SEARCH_TWS,
                    ant.headingFromWorldAzimuth(s.sectorCtr), s.sectorHalf, console);
        } else {
            ant.commandSpin(RadarAntennaBlockEntity.PRI_SEARCH_SCAN, console);
        }
    }

    public static void scan(RadarSetHost h, Level level) {
        RadarSetState s = h.radarSet();
        if (!s.active()) return;
        if (!(level instanceof ServerLevel sl)) return;
        BlockPos pos = h.radarSetPos();
        List<ShipScanResult> scanResults = h.radarSetResults();
        Map<Long, ShipScanResult> painted = h.radarSetPainted();
        Map<Long, Integer> paintedAt = h.radarSetPaintedAt();
        ScanContext ctx = ScanContext.forSearch(h, sl, pos);
        h.noteScanHeading((float) ctx.headingDeg);
        Vec3 radarPos = ctx.origin;

        if (!ctx.dishBound) {
            scanResults.clear();
            painted.clear();
            paintedAt.clear();
            h.setLastSensorFrame(null);
            h.sensorField().clear();
            h.setLastJam(com.yourname.radaraddon.sensor.RadarJamVerdict.NONE);
            DataLinkRegistry.unregister(sl, pos);
            emit(h, sl, new ArrayList<>(), false, ctx);
            h.setChanged();
            return;
        }

        // 搜索雷达潜太深：失效（有效海平面，避免超平坦 getSeaLevel=63 误判）
        if (ctx.searchFlooded()) {
            scanResults.clear();
            painted.clear();
            paintedAt.clear();
            h.setLastJam(com.yourname.radaraddon.sensor.RadarJamVerdict.NONE);
            DataLinkRegistry.unregister(sl, pos);
            emit(h, sl, new ArrayList<>(), false, ctx);
            h.setChanged();
            return;
        }

        long myShipId = ctx.ownShipId;
        com.yourname.radaraddon.sensor.RadarQuery jamQuery =
                SensorScanOps.queryFrom(ctx, sl, com.yourname.radaraddon.sensor.RadarQueryMode.RWS);
        h.setLastJam(SensorScanOps.jamVerdict(sl, jamQuery));
        if (com.yourname.radaraddon.sensor.RadarJamRules.suppressed(h.getLastJam())) {
            scanResults.removeIf(x -> x == null || !x.iffFriend);
            painted.entrySet().removeIf(e -> e.getValue() == null || !e.getValue().iffFriend);
            paintedAt.keySet().removeIf(id -> !painted.containsKey(id));
            h.setLastSensorFrame(null);
            h.sensorField().clear();
            refreshIffFriends(h, sl, ctx);
            emit(h, sl, new ArrayList<>(scanResults), true, ctx);
            h.setChanged();
            return;
        }

        scanResults.clear();

        // 口径表决定距离，searchRadius 只做显示上限
        double effectiveRadius = ctx.maxRange;

        boolean usedCore = false;
        if (com.yourname.radaraddon.sensor.SensorCore.enabled()) {
            try {
                usedCore = SensorScanOps.fillSearch(h, sl, pos, ctx);
            } catch (Throwable t) {
                RadarAddonMod.LOGGER.warn("[sensor] search core failed, legacy scan", t);
            }
        }

        if (!usedCore) {
            h.setLastSensorFrame(null);
            if (VS2ReflectionHelper.isVS2Present()) {
                // 统一 VsShipCache，不再每雷达二次 getAllShips 反射
                List<ShipScanResult> all = VsShipCache.scanCached(sl, radarPos, effectiveRadius);

                for (ShipScanResult ship : all) {
                    if (ship.shipId == myShipId) continue;
                    if (ship.distance < com.yourname.radaraddon.combat.CombatRangeConfig.SEARCH_MIN_EFFECTIVE) continue;
                    if (!ctx.targetVisible(ship.center)) continue;
                    if (isIffFriend(s, sl, myShipId, ship.shipId)) continue;
                    if (!ctx.inSector(ship.center)) continue;
                    if (!ctx.rfDetect(ship.center)) continue;
                    scanResults.add(ship.withIff(false));
                }
            }

            for (ShipScanResult ship : scanResults) {
                ScanExposureRegistry.register(sl, ship.shipId, pos);
            }

            // 幽灵舰载机：判为小型目标；同舰己方编队过滤
            for (var g : com.yourname.radaraddon.carrier.GhostAircraftRegistry.inRange(sl, radarPos, effectiveRadius)) {
                if (myShipId != 0 && g.hostShipId() == myShipId) continue;
                if (isIffFriend(s, sl, myShipId, g.hostShipId())) continue;
                if (!ctx.targetVisible(g.pos())) continue;
                if (!ctx.inSector(g.pos())) continue;
                if (!ctx.rfDetect(g.pos())) continue;
                double dist = radarPos.distanceTo(g.pos());
                scanResults.add(new ShipScanResult(
                        g.id(), g.pos(), g.vel(),
                        g.dx(), g.dy(), g.dz(),
                        g.volume(), g.maxDim(), dist, "小型目标"));
            }
        }

        if (!usedCore) {
        List<ShipScanResult> decoys = new ArrayList<>();
        final Vec3 finalRadarPos = radarPos;
        for (ShipScanResult ship : new ArrayList<>(scanResults)) {
            List<Long> ids = DeceptionRegistry.getDecoyIds(sl, ship.shipId);
            for (Long vid : ids) {
                VirtualTargetRegistry.get(sl, vid).ifPresent(vt -> {
                    if (!ctx.rfDetect(vt.worldPos())) return;
                    double dist = finalRadarPos.distanceTo(vt.worldPos());
                    decoys.add(new ShipScanResult(vid, vt.worldPos(), vt.vel() != null ? vt.vel() : Vec3.ZERO,
                            12, 12, 12, 5000, 12, dist, "中型目标"));
                });
            }
        }
        scanResults.addAll(decoys);
        for (com.yourname.radaraddon.ew.EwShipState st : com.yourname.radaraddon.ew.EwPodIndex.all(sl)) {
            if (st == null || !st.spoofLive || st.shipId == myShipId) continue;
            if (isIffFriend(s, sl, myShipId, st.shipId)) continue;
            for (Long vid : DeceptionRegistry.getDecoyIds(sl, st.shipId)) {
                if (vid == null) continue;
                boolean have = false;
                for (ShipScanResult x : scanResults) {
                    if (x.shipId == vid) { have = true; break; }
                }
                if (have) continue;
                VirtualTargetRegistry.get(sl, vid).ifPresent(vt -> {
                    if (!ctx.rfDetect(vt.worldPos())) return;
                    if (!ctx.inSector(vt.worldPos())) return;
                    double dist = radarPos.distanceTo(vt.worldPos());
                    if (dist > effectiveRadius) return;
                    scanResults.add(new ShipScanResult(vid, vt.worldPos(),
                            vt.vel() != null ? vt.vel() : Vec3.ZERO,
                            10, 8, 10, 3200, 10, dist, "小型目标"));
                });
            }
        }

        mergePainted(h, ctx);
        }

        keepByWave(h, sl);
        refreshIffFriends(h, sl, ctx);

        publishLink(h, sl);

        h.setChanged();
        emit(h, sl, scanResults,
                com.yourname.radaraddon.sensor.RadarJamRules.suppressed(h.getLastJam()), ctx);
        com.yourname.radaraddon.display.SensorFeedWatchRegistry.forEachWatcher(sl, pos, h::syncToPlayer);
    }

    /** 发波差的时候，这一圈有机会刷不到，航迹靠余晖撑。对准锅张角时不丢。 */
    private static void keepByWave(RadarSetHost h, ServerLevel sl) {
        List<ShipScanResult> scanResults = h.radarSetResults();
        if (sl == null || scanResults.isEmpty()) return;
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(sl, h.radarSetPos());
        float tx = ant != null && ant.hasFeed() ? ant.illuminEta() : 1f;
        float mul = RadarWaveQuality.echoMul(tx);
        if (mul >= 0.80f) return;
        float drop = (1f - mul) * 0.22f;
        scanResults.removeIf(x -> x != null && !x.iffFriend && sl.random.nextFloat() < drop);
    }

    private static void mergePainted(RadarSetHost h, ScanContext ctx) {
        List<ShipScanResult> scanResults = h.radarSetResults();
        Map<Long, ShipScanResult> painted = h.radarSetPainted();
        Map<Long, Integer> paintedAt = h.radarSetPaintedAt();
        int now = h.peekTickCounter();
        java.util.HashSet<Long> fresh = new java.util.HashSet<>();
        for (ShipScanResult x : scanResults) {
            painted.put(x.shipId, x);
            paintedAt.put(x.shipId, now);
            fresh.add(x.shipId);
        }
        ServerLevel sl = ctx.level;
        Vec3 origin = ctx.origin;
        double range = ctx.maxRange;
        long gt = sl != null ? sl.getGameTime() : 0L;
        for (Long id : new java.util.ArrayList<>(painted.keySet())) {
            ShipScanResult old = painted.get(id);
            if (old == null) continue;
            if (old.iffFriend) continue;
            int age = now - paintedAt.getOrDefault(id, now);
            if (age > paintTtl(ctx)) {
                painted.remove(id);
                paintedAt.remove(id);
                continue;
            }
            if (fresh.contains(id)) continue;
            ShipScanResult coasted = coastContact(sl, origin, range, gt, old, age, h.getRadarBand());
            if (coasted == null) {
                painted.remove(id);
                paintedAt.remove(id);
            } else {
                painted.put(id, coasted);
            }
        }
        painted.keySet().removeIf(id -> !paintedAt.containsKey(id));
        scanResults.clear();
        scanResults.addAll(painted.values());
    }

    @Nullable
    private static ShipScanResult coastContact(ServerLevel sl, Vec3 origin, double range, long gameTime,
                                               ShipScanResult old, int age,
                                               com.yourname.radaraddon.RadarBand band) {
        if (old == null || origin == null) return null;
        Vec3 vel = old.velocity != null ? old.velocity : Vec3.ZERO;
        Vec3 pos = old.center.add(vel.scale(age / 20.0));
        double dx = old.dx, dy = old.dy, dz = old.dz;
        double dist = origin.distanceTo(pos);
        if (dist > range) return null;
        if (sl != null && !com.yourname.radaraddon.RadarSeaMask.isVisible(sl, pos)) return null;
        if (sl != null && !SensorRf.detect(sl, origin, pos, SensorRf.lambdaOf(band))) {
            if (age > TERRAIN_COAST_TTL) return null;
            dist = origin.distanceTo(old.center);
            if (dist > range) return null;
            return new ShipScanResult(old.shipId, old.center, Vec3.ZERO, old.dx, old.dy, old.dz,
                    old.volume, old.maxDim, dist, old.targetType, old.iffFriend);
        }
        return new ShipScanResult(old.shipId, pos, vel, dx, dy, dz, old.volume, old.maxDim, dist,
                old.targetType, old.iffFriend);
    }

    /** Hold a plot for about one antenna revolution (CHL / WT phosphor + plot table). */
    private static int paintTtl(ScanContext ctx) {
        float rate = RadarAntennaMotion.SPIN_DEG_PER_TICK;
        if (ctx != null && ctx.level != null && ctx.radarBlock != null) {
            RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(ctx.level, ctx.radarBlock);
            if (ant != null) rate = Math.abs(ant.headingRateDegPerTick());
        }
        int rev = (int) Math.ceil(360.0f / Math.max(0.6f, rate));
        return Mth.clamp(rev + 12, 48, 240);
    }

    /** 本舰 IFF 码（BE 优先，避免注册表晚一拍）。 */
    private static int ownIff(RadarSetState s, ServerLevel sl, long myShipId) {
        if (s.iffCode != 0) return s.iffCode;
        return IffRegistry.get(sl, myShipId);
    }

    private static boolean isIffFriend(RadarSetState s, ServerLevel sl, long myShipId, long otherId) {
        if (otherId == 0L || otherId == myShipId) return false;
        int mine = ownIff(s, sl, myShipId);
        if (mine != 0) {
            int other = IffRegistry.get(sl, otherId);
            if (other != 0 && other == mine) return true;
        }
        return IffRegistry.isFriend(sl, myShipId, otherId);
    }

    /** IFF 同码或 TAOV 雇佣友军：全向、不掷 RCS、持续上图。 */
    public static void refreshIffFriends(RadarSetHost h, ServerLevel sl, ScanContext ctx) {
        RadarSetState s = h.radarSet();
        List<ShipScanResult> scanResults = h.radarSetResults();
        Map<Long, ShipScanResult> painted = h.radarSetPainted();
        Map<Long, Integer> paintedAt = h.radarSetPaintedAt();
        if (!s.powered || !ctx.dishBound || ctx.searchFlooded()) {
            stripIffFriends(h);
            return;
        }
        Set<Long> live = new HashSet<>();
        Vec3 origin = ctx.origin;
        double range = ctx.maxRange;
        long myId = ctx.ownShipId;
        int min = com.yourname.radaraddon.combat.CombatRangeConfig.SEARCH_MIN_EFFECTIVE;
        if (VS2ReflectionHelper.isVS2Present()) {
            for (ShipScanResult ship : VsShipCache.scanCached(sl, origin, range)) {
                if (ship.shipId == myId) continue;
                if (ship.distance < min) continue;
                if (!isIffFriend(s, sl, myId, ship.shipId)) continue;
                if (!ctx.targetVisible(ship.center)) continue;
                live.add(ship.shipId);
                replaceContact(h, ship.withIff(true));
            }
        }
        for (var g : com.yourname.radaraddon.carrier.GhostAircraftRegistry.inRange(sl, origin, range)) {
            if (myId != 0 && g.hostShipId() == myId) continue;
            if (!isIffFriend(s, sl, myId, g.hostShipId())) continue;
            if (!ctx.targetVisible(g.pos())) continue;
            live.add(g.id());
            double dist = origin.distanceTo(g.pos());
            replaceContact(h, new ShipScanResult(
                    g.id(), g.pos(), g.vel(),
                    g.dx(), g.dy(), g.dz(),
                    g.volume(), g.maxDim(), dist, "小型目标", true));
        }
        scanResults.removeIf(x -> x.iffFriend && !live.contains(x.shipId));
        painted.entrySet().removeIf(e -> e.getValue() != null && e.getValue().iffFriend && !live.contains(e.getKey()));
        paintedAt.keySet().removeIf(id -> !painted.containsKey(id));
    }

    private static void stripIffFriends(RadarSetHost h) {
        Map<Long, ShipScanResult> painted = h.radarSetPainted();
        h.radarSetResults().removeIf(x -> x.iffFriend);
        painted.entrySet().removeIf(e -> e.getValue() != null && e.getValue().iffFriend);
        h.radarSetPaintedAt().keySet().removeIf(id -> !painted.containsKey(id));
    }

    private static void replaceContact(RadarSetHost h, ShipScanResult x) {
        List<ShipScanResult> scanResults = h.radarSetResults();
        scanResults.removeIf(y -> y.shipId == x.shipId);
        scanResults.add(x);
        h.radarSetPainted().put(x.shipId, x);
        h.radarSetPaintedAt().put(x.shipId, h.peekTickCounter());
    }

    public static void publishLink(RadarSetHost h, ServerLevel sl) {
        RadarSetState s = h.radarSet();
        BlockPos pos = h.radarSetPos();
        if (!s.active() || !s.dlink || AntennaIndex.findForConsole(sl, pos) == null) {
            DataLinkRegistry.unregister(sl, pos);
            return;
        }
        long sid = ScanContext.ownShipId(sl, pos);
        java.util.List<Long> ids = h.radarSetResults().stream().map(x -> x.shipId).collect(Collectors.toList());
        DataLinkRegistry.register(sl, pos, ids, java.util.Set.of(),
                DataLinkRegistry.Kind.SEARCH, sid, h.effectiveCallsign(), s.iffCode);
    }

    /** 广播扫描包给附近玩家（键 = radarSetPos）。 */
    public static void emit(RadarSetHost h, ServerLevel sl, List<ShipScanResult> results, boolean jammed,
                            ScanContext ctx) {
        RadarAddonNetwork.sendToNearbyPlayers(sl, h.radarSetPos(), packet(h, results, jammed, ctx));
    }

    /** 把当前扫描包单发给一名玩家（不重扫）。 */
    public static void emitTo(RadarSetHost h, ServerPlayer player, ScanContext ctx) {
        boolean jammed = com.yourname.radaraddon.sensor.RadarJamRules.suppressed(h.getLastJam());
        RadarAddonNetwork.sendToClient(player, packet(h, new ArrayList<>(h.radarSetResults()), jammed, ctx));
    }

    private static com.yourname.radaraddon.network.ScanDataPacket packet(RadarSetHost h, List<ShipScanResult> results,
                                                                        boolean jammed, ScanContext ctx) {
        RadarSetState s = h.radarSet();
        return RadarSetEmit.packet(h.radarSetPos(), ctx.origin, results, RadarSetEmit.radius(s, ctx.maxRange), jammed,
                s, h.effectiveCallsign(), h.getRadarBand(), RadarSetEmit.sweepHeading(s, ctx.headingForPacket()),
                h.getBandSwitchCooldown(), ctx.feedOk, ctx.aperture, ctx.physicalHalfDeg, h.lastSensorFrame(),
                ctx.freqGhz, ctx.feedHpbw, ctx.apW, ctx.apH);
    }
}
