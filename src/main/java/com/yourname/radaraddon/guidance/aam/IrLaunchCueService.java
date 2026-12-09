package com.yourname.radaraddon.guidance.aam;

import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.guidance.ir.IrCue;
import com.yourname.radaraddon.guidance.ir.IrProbeSample;
import com.yourname.radaraddon.guidance.ir.IrSceneShips;
import com.yourname.radaraddon.guidance.ir.IrRackSeeker;
import com.yourname.radaraddon.guidance.ir.IrRackView;
import com.yourname.radaraddon.guidance.ir.IrSeekerSpec;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.atomic.AtomicLong;

/**
 * 服务端红外捕获（IR-R2）：挂架上的导引头（guidance/ir 同一套）自己看热点，能锁任何够热的东西。
 * 雷达/火控锁定只把光轴转过去（提示），从不当锁；连续 2 次观测锁住同一热源才算捕获。
 * HUD（SetHudCuesPacket）、红石、AI、舰艇火控、单兵都走这里。
 */
public final class IrLaunchCueService {

    public static final String NBT_SHOT = "radaraddon_ir_shot";
    private static final AtomicLong SHOTS = new AtomicLong(1L);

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

    /** HUD 每拍观测：跑挂架导引头一拍，返回判定（含光轴与信号，给 HUD 圆圈与嗡嗡声）。 */
    public static IrRackView observeView(ServerLevel level, ServerPlayer player, BlockPos radarPos, BlockPos rackPos,
                                         long cue, boolean permitted, byte rackKind) {
        long now = level == null ? 0L : level.getGameTime();
        if (level == null || rackPos == null || !permitted || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            return new IrRackView(IrCaptureRules.DENIED, IrCaptureDetail.guard("not-permitted"), null, false, 0, null, now);
        }
        if (now % 200L == 0L) IrRackSeeker.prune(now);
        return rackObserve(level, playerKey(player), radarPos, rackPos, cue, rackKind);
    }

    /** 兼容旧调用：只要判定码和原因。 */
    public static IrObserveResult observeDetailed(ServerLevel level, ServerPlayer player, BlockPos radarPos, BlockPos rackPos,
                                                  long cue, long request, boolean rackOnShip, boolean permitted, byte rackKind) {
        IrRackView v = observeView(level, player, radarPos, rackPos, cue, permitted && rackOnShip, rackKind);
        return new IrObserveResult(v.code, v.detail);
    }

    /** 观测包在判定前被挡下时记一行，HUD 才不会只剩"CUE"。 */
    public static void logGuard(ServerPlayer player, BlockPos rackPos, String why) {
        com.yourname.radaraddon.RadarAddonMod.LOGGER.debug("[ir-capture] rack={} {}",
                rackPos == null ? "-" : rackPos.toShortString(), IrCaptureDetail.guard(why));
    }

    /** HUD 发射：取该玩家这个挂架最近的捕获（4 tick 内），没有就拒绝。 */
    public static IrLaunchDecision evaluate(ServerLevel level, ServerPlayer player,
                                            BlockPos radarPos, BlockPos rackPos,
                                            long cue, long request,
                                            boolean rackOnShip, boolean permitted, byte rackKind) {
        long shot = nextShot();
        if (level == null || rackPos == null || !permitted || !rackOnShip) {
            return new IrLaunchDecision(IrCaptureRules.DENIED, 0L, shot, cue, request, IrCaptureRules.message(IrCaptureRules.DENIED));
        }
        IrRackView v = IrRackSeeker.consume(level, new IrCaptureKey(playerKey(player), rackPos.asLong()));
        return decision(v, shot, cue, request);
    }

    /**
     * 红石/AI/舰艇火控（无 HUD）：挂架导引头锁在正前方观测一拍并维护会话。
     * 单脉冲只够一拍预热，未捕获由调用方走无锁发射（导引头飞行中自己找），不得删弹。
     */
    public static IrLaunchDecision evaluateAutonomous(ServerLevel level, BlockPos rackPos, byte rackKind) {
        if (level == null || rackPos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            return new IrLaunchDecision(IrCaptureRules.NONE, 0L, 0L, 0L, 0L, IrCaptureRules.message(IrCaptureRules.NONE));
        }
        IrRackView v = rackObserve(level, 0L, rackPos, rackPos, 0L, rackKind);
        if (!v.captured()) return new IrLaunchDecision(v.code, 0L, 0L, 0L, 0L, IrCaptureRules.message(v.code));
        long shot = nextShot();
        IrShotTrace.note(shot, "capture", "autonomous " + v.cue.key());
        return decision(v, shot, 0L, 0L);
    }

    private static IrLaunchDecision decision(IrRackView v, long shot, long cue, long request) {
        if (v == null || !v.captured()) {
            int code = v == null ? IrCaptureRules.WARMUP : v.code;
            return new IrLaunchDecision(code == IrCaptureRules.CAPTURED ? IrCaptureRules.STALE : code, 0L, shot, cue, request,
                    IrCaptureRules.message(code == IrCaptureRules.CAPTURED ? IrCaptureRules.STALE : code));
        }
        IrCue c = v.cue;
        IrShotTrace.note(shot, "capture", c.key());
        return new IrLaunchDecision(IrCaptureRules.CAPTURED, c.shipOrZero(), shot, cue, request,
                IrCaptureRules.message(IrCaptureRules.CAPTURED), c);
    }

    private static IrRackView rackObserve(ServerLevel level, long player, BlockPos radarPos, BlockPos rackPos, long cue, byte rackKind) {
        Vec3 from = RackVsLaunch.opticalOrigin(level, rackPos);
        Vec3 nose = RackVsLaunch.seekerBoresight(level, rackPos.getX(), rackPos.getY(), rackPos.getZ());
        Object rackShip = VS2ReflectionHelper.getShipManagingPos(level, rackPos);
        Object radarShip = radarPos == null ? null : VS2ReflectionHelper.getShipManagingPos(level, radarPos);
        long own = rackShip != null ? VS2ReflectionHelper.getShipId(rackShip) : radarShip != null ? VS2ReflectionHelper.getShipId(radarShip) : 0L;
        IrProbeSample trace = IrProbeSample.current();
        if (trace != null) trace.mount(nose, rackShip == null ? null : VS2ReflectionHelper.getShipNose(rackShip));
        // Radar lock = pointing cue only.
        Vec3 cueDir = null;
        if (cue != 0L && cue != own && from != null) {
            Vec3 target = com.yourname.radaraddon.campaign.CampaignSavedData.contactId(cue)
                    ? VsShipCache.get(level, cue).map(VsShipCache.CachedShip::pos).orElse(null)
                    : IrSceneShips.get(level).position(cue);
            if (target != null) cueDir = target.subtract(from);
        }
        return IrRackSeeker.observe(level, new IrCaptureKey(player, rackPos.asLong()), from, nose, cueDir,
                IrSeekerSpec.forRack(rackKind), own, null, true); // AIR-GND-1: aircraft IR racks see air heat only
    }

    private static long playerKey(ServerPlayer player) {
        return player == null ? 0L : IrCaptureSession.playerKey(player.getUUID());
    }
}
