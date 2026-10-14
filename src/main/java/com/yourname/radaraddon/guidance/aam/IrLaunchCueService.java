package com.yourname.radaraddon.guidance.aam;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.radar.SensorScanOps;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.atomic.AtomicLong;

/**
 * 服务端红外捕获。雷达/火控只提供 cue，视场、热度、遮挡和预热不过就不能当锁。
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

    public static IrLaunchDecision evaluate(ServerLevel level, ServerPlayer player,
                                            BlockPos radarPos, BlockPos rackPos,
                                            long cue, long request,
                                            boolean rackOnShip, boolean permitted, byte rackKind) {
        long shot = nextShot();
        long own = 0L;
        Object ownShip = radarPos == null ? null : VS2ReflectionHelper.getShipManagingPos(level, radarPos);
        if (ownShip != null) own = VS2ReflectionHelper.getShipId(ownShip);
        long candidate = request != 0L ? request : cue;
        boolean present = false;
        long generation = 0L;
        double angle = 180.0;
        double range = 1.0e9;
        double heat = 0.0;
        boolean occluded = true;
        boolean friend = false;
        AamKind kind = rackKind == 16 ? AamKind.AA_IR_RADAR : AamKind.IR_FOX2;
        AamProfile profile = AamProfile.of(kind);
        if (candidate != 0L && level != null) {
            VsShipCache.update(level);
            var opt = VsShipCache.get(level, candidate);
            present = opt.isPresent();
            if (present) {
                VsShipCache.CachedShip ship = opt.get();
                generation = ship.updateTick();
                Vec3 from = radarPos == null ? null : VsShipCache.getBlockWorldPos(level, radarPos);
                Vec3 nose = ownShip == null ? null : VS2ReflectionHelper.getShipNose(ownShip);
                if (nose == null && ownShip != null) nose = VS2ReflectionHelper.getShipForward(ownShip);
                if (from != null && nose != null && nose.lengthSqr() > 1.0e-8) {
                    Vec3 to = ship.pos().subtract(from);
                    range = to.length();
                    if (range > 1.0e-6) {
                        double dot = nose.normalize().dot(to.scale(1.0 / range));
                        dot = Math.max(-1.0, Math.min(1.0, dot));
                        angle = Math.toDegrees(Math.acos(dot));
                    }
                    occluded = !SensorScanOps.irClear(level, from, ship.pos());
                }
                heat = IrHeatIndex.heatOfShip(level, candidate);
                friend = own != 0L && IffRegistry.isFriend(level, own, candidate);
            }
        }
        int warmup = request != 0L
                ? IrCaptureRules.WARMUP_TICKS
                : IrCueClock.heldTicks(player == null ? 0L : player.getUUID().getMostSignificantBits(),
                candidate, level == null ? 0L : level.getGameTime());
        int age = request != 0L || (cue != 0L && candidate == cue) ? 0 : IrCaptureRules.MAX_CUE_AGE + 1;
        int code = IrCaptureRules.decide(own, cue, request, permitted, rackOnShip, true, present,
                generation, generation, age, warmup, angle, profile.railHalfConeDeg(), range, profile.seekerRange(),
                heat, IrHeatIndex.COLD_GATE, occluded, friend);
        long target = code == IrCaptureRules.CAPTURED ? candidate : 0L;
        IrLaunchDecision decision = new IrLaunchDecision(code, target, shot, cue, request, IrCaptureRules.message(code));
        IrShotTrace.note(shot, "capture", code + " cue=" + cue + " request=" + request + " target=" + target);
        return decision;
    }
}
