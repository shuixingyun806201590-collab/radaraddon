package com.yourname.radaraddon.guidance.aam;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.radar.SensorScanOps;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 服务端红外捕获。雷达/火控只提供 cue，视场、热度、遮挡和预热不过就不能当锁。
 * 预热只来自 {@link IrCaptureSession}，发射请求本身不加一拍。
 */
public final class IrLaunchCueService {

    public static final String NBT_SHOT = "radaraddon_ir_shot";
    private static final AtomicLong SHOTS = new AtomicLong(1L);
    /** 每个玩家+挂架上一次记日志的判定码；只在变化时写一行，供实测定位。 */
    private static final ConcurrentHashMap<IrCaptureKey, Integer> LAST_LOGGED = new ConcurrentHashMap<>();

    private IrLaunchCueService() {}

    public static long nextShot() {
        long id = SHOTS.getAndIncrement();
        if (id == 0L) id = SHOTS.getAndIncrement();
        return id;
    }

    public static boolean racksAgree(ServerLevel level, BlockPos radar, BlockPos rack) {
        if (level == null || radar == null || rack == null) return false;
        if (!VS2ReflectionHelper.isVS2Present()) return radar.distSqr(rack) <= 96L * 96L;
        Object sa = VS2ReflectionHelper.getShipManagingPos(level, radar);
        Object sb = VS2ReflectionHelper.getShipManagingPos(level, rack);
        if (sa == null && sb == null) return radar.distSqr(rack) <= 96L * 96L;
        if (sa == null || sb == null) return false;
        return VS2ReflectionHelper.getShipId(sa) == VS2ReflectionHelper.getShipId(sb);
    }

    /** 观测一拍并累加会话。不分配弹号。 */
    public static int observe(ServerLevel level, ServerPlayer player, BlockPos radarPos, BlockPos rackPos,
                              long cue, long request, boolean rackOnShip, boolean permitted, byte rackKind) {
        return observeDetailed(level, player, radarPos, rackPos, cue, request, rackOnShip, permitted, rackKind).code;
    }

    /** 同 {@link #observe}，另带拒绝原因文本；判定码变化时写一行日志。 */
    public static IrObserveResult observeDetailed(ServerLevel level, ServerPlayer player, BlockPos radarPos, BlockPos rackPos,
                                                  long cue, long request, boolean rackOnShip, boolean permitted, byte rackKind) {
        IrCaptureView view = measure(level, radarPos, rackPos, cue, request, rackKind);
        long now = level == null ? 0L : level.getGameTime();
        long fresh = IrLockEpoch.observe(view.candidate, view.present);
        long playerId = playerKey(player);
        long rackId = rackPos == null ? 0L : rackPos.asLong();
        IrCaptureSession session = IrCaptureSession.get(playerId, rackId);
        boolean geometry = geometryHolds(view, cue, request, permitted, rackOnShip, fresh);
        session.touch(playerId, rackId, view.candidate, fresh, now, geometry);
        int code = IrCaptureSession.judge(session, now, fresh, view.own, cue, request, permitted, rackOnShip, view.present,
                view.angle, view.cone, view.range, view.maxRange, view.heat, IrHeatIndex.COLD_GATE, view.occluded, view.friend);
        String detail = IrCaptureDetail.of(code, view, IrHeatIndex.COLD_GATE);
        logChange(playerId, rackId, view.candidate, code, detail);
        return new IrObserveResult(code, detail);
    }

    /** 观测包在判定前被挡下时也记一次，HUD 才不会只剩“CUE”。 */
    public static void logGuard(ServerPlayer player, BlockPos rackPos, String why) {
        logChange(playerKey(player), rackPos == null ? 0L : rackPos.asLong(), 0L, IrCaptureRules.DENIED,
                IrCaptureDetail.guard(why));
    }

    private static void logChange(long playerId, long rackId, long candidate, int code, String detail) {
        Integer prev = LAST_LOGGED.put(new IrCaptureKey(playerId, rackId), code);
        if (prev != null && prev == code) return;
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[ir-capture] rack={} target={} {}",
                BlockPos.of(rackId).toShortString(), candidate, detail);
    }

    public static void clearLog() {
        LAST_LOGGED.clear();
    }

    public static IrLaunchDecision evaluate(ServerLevel level, ServerPlayer player,
                                            BlockPos radarPos, BlockPos rackPos,
                                            long cue, long request,
                                            boolean rackOnShip, boolean permitted, byte rackKind) {
        long shot = nextShot();
        IrCaptureView view = measure(level, radarPos, rackPos, cue, request, rackKind);
        long now = level == null ? 0L : level.getGameTime();
        long fresh = IrLockEpoch.observe(view.candidate, view.present);
        IrCaptureSession session = IrCaptureSession.find(playerKey(player), rackPos == null ? 0L : rackPos.asLong());
        if (session != null && session.candidate != view.candidate) session = null;
        int code = IrCaptureSession.judge(session, now, fresh, view.own, cue, request, permitted, rackOnShip, view.present,
                view.angle, view.cone, view.range, view.maxRange, view.heat, IrHeatIndex.COLD_GATE, view.occluded, view.friend);
        long target = code == IrCaptureRules.CAPTURED ? view.candidate : 0L;
        IrLaunchDecision decision = new IrLaunchDecision(code, target, shot, cue, request, IrCaptureRules.message(code));
        IrShotTrace.note(shot, "request", "cue=" + cue + " request=" + request);
        IrShotTrace.note(shot, "capture", code + " cue=" + cue + " request=" + request + " target=" + target);
        return decision;
    }

    /**
     * 红石/无 HUD：光轴评估并维护自主捕获会话。单脉冲只算一拍预热，未捕获走无锁发射，不得删弹。
     */
    public static IrLaunchDecision evaluateAutonomous(ServerLevel level, BlockPos rackPos, byte rackKind) {
        if (level == null || rackPos == null) {
            return new IrLaunchDecision(IrCaptureRules.NONE, 0L, 0L, 0L, 0L, IrCaptureRules.message(IrCaptureRules.NONE));
        }
        long candidate = pickBoresight(level, rackPos, rackKind);
        if (candidate == 0L) {
            return new IrLaunchDecision(IrCaptureRules.NONE, 0L, 0L, 0L, 0L, IrCaptureRules.message(IrCaptureRules.NONE));
        }
        IrCaptureView view = measure(level, rackPos, rackPos, 0L, candidate, rackKind);
        boolean onShip = !VS2ReflectionHelper.isVS2Present()
                || VS2ReflectionHelper.getShipManagingPos(level, rackPos) != null;
        boolean geometry = geometryHolds(view, 0L, candidate, true, onShip, 1L);
        long now = level.getGameTime();
        long fresh = IrLockEpoch.observe(view.candidate, view.present);
        IrCaptureSession session = IrCaptureSession.get(0L, rackPos.asLong());
        session.touch(0L, rackPos.asLong(), view.candidate, fresh, now, geometry);
        int code = IrCaptureSession.judge(session, now, fresh, view.own, 0L, candidate, true, onShip, view.present,
                view.angle, view.cone, view.range, view.maxRange, view.heat, IrHeatIndex.COLD_GATE, view.occluded, view.friend);
        if (code != IrCaptureRules.CAPTURED || view.candidate == 0L) {
            return new IrLaunchDecision(code, 0L, 0L, 0L, candidate, IrCaptureRules.message(code));
        }
        long shot = nextShot();
        IrLaunchDecision decision = new IrLaunchDecision(code, view.candidate, shot, 0L, candidate, IrCaptureRules.message(code));
        IrShotTrace.note(shot, "request", "autonomous");
        IrShotTrace.note(shot, "capture", code + " target=" + view.candidate);
        return decision;
    }

    private static long pickBoresight(ServerLevel level, BlockPos rackPos, byte rackKind) {
        if (level == null || rackPos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return 0L;
        Vec3 from = RackVsLaunch.opticalOrigin(level, rackPos);
        Vec3 nose = RackVsLaunch.seekerBoresight(level, rackPos.getX(), rackPos.getY(), rackPos.getZ());
        if (from == null || nose == null || nose.lengthSqr() < 1.0e-8) return 0L;
        AamKind kind = rackKind == 16 ? AamKind.AA_IR_RADAR : AamKind.IR_FOX2;
        AamProfile profile = AamProfile.of(kind);
        double cone = profile.railHalfConeDeg();
        double maxRange = profile.seekerRange();
        Object rackShip = VS2ReflectionHelper.getShipManagingPos(level, rackPos);
        long own = rackShip == null ? 0L : VS2ReflectionHelper.getShipId(rackShip);
        VsShipCache.update(level);
        Vec3 dir = nose.normalize();
        double bestApp = -1.0;
        long best = 0L;
        for (VsShipCache.CachedShip ship : VsShipCache.queryAround(level, from, maxRange, Double.NEGATIVE_INFINITY)) {
            if (ship.id() == 0L || ship.id() == own) continue;
            if (own != 0L && IffRegistry.isFriend(level, own, ship.id())) continue;
            Vec3 to = ship.pos().subtract(from);
            double dist = to.length();
            if (dist < 8.0 || dist > maxRange) continue;
            double cos = dir.dot(to.scale(1.0 / dist));
            cos = Math.max(-1.0, Math.min(1.0, cos));
            double ang = Math.toDegrees(Math.acos(cos));
            if (ang > cone) continue;
            double heat = IrHeatIndex.heatOfShip(level, ship.id());
            if (!IrHeatIndex.isHot(heat)) continue;
            if (!SensorScanOps.irClear(level, from, ship.pos())) continue;
            double app = IrHeatIndex.apparent(heat, dist);
            if (app > bestApp) {
                bestApp = app;
                best = ship.id();
            }
        }
        return best;
    }

    private static boolean geometryHolds(IrCaptureView view, long cue, long request, boolean permitted, boolean rackOnShip, long fresh) {
        int code = IrCaptureRules.decide(view.own, cue, request, permitted, rackOnShip, true, view.present,
                fresh, fresh, 0, IrCaptureRules.WARMUP_TICKS, view.angle, view.cone, view.range, view.maxRange,
                view.heat, IrHeatIndex.COLD_GATE, view.occluded, view.friend);
        return code == IrCaptureRules.CAPTURED;
    }

    private static long playerKey(ServerPlayer player) {
        return player == null ? 0L : IrCaptureSession.playerKey(player.getUUID());
    }

    private static IrCaptureView measure(ServerLevel level, BlockPos radarPos, BlockPos rackPos, long cue, long request, byte rackKind) {
        IrCaptureView view = new IrCaptureView();
        view.candidate = request != 0L ? request : cue;
        AamKind kind = rackKind == 16 ? AamKind.AA_IR_RADAR : AamKind.IR_FOX2;
        AamProfile profile = AamProfile.of(kind);
        view.cone = profile.railHalfConeDeg();
        view.maxRange = profile.seekerRange();
        if (view.candidate == 0L || level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return view;
        Object rackShip = rackPos == null ? null : VS2ReflectionHelper.getShipManagingPos(level, rackPos);
        Object radarShip = radarPos == null ? null : VS2ReflectionHelper.getShipManagingPos(level, radarPos);
        if (rackShip != null) view.own = VS2ReflectionHelper.getShipId(rackShip);
        else if (radarShip != null) view.own = VS2ReflectionHelper.getShipId(radarShip);
        VsShipCache.update(level);
        var opt = VsShipCache.get(level, view.candidate);
        view.present = opt.isPresent();
        if (!view.present) return view;
        VsShipCache.CachedShip ship = opt.get();
        if (rackPos != null) {
            Vec3 from = RackVsLaunch.opticalOrigin(level, rackPos);
            Vec3 nose = RackVsLaunch.seekerBoresight(level, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            if (from != null && nose != null && nose.lengthSqr() > 1.0e-8) {
                Vec3 to = ship.pos().subtract(from);
                view.range = to.length();
                if (view.range > 1.0e-6) {
                    double dot = nose.normalize().dot(to.scale(1.0 / view.range));
                    dot = Math.max(-1.0, Math.min(1.0, dot));
                    view.angle = Math.toDegrees(Math.acos(dot));
                }
                view.occluded = !SensorScanOps.irClear(level, from, ship.pos());
            }
        }
        view.heat = IrHeatIndex.heatOfShip(level, view.candidate);
        view.friend = view.own != 0L && IffRegistry.isFriend(level, view.own, view.candidate);
        return view;
    }
}
