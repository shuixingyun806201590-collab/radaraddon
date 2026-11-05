package com.yourname.radaraddon.cannon;

import com.verr1.taov.blocks.cannon_control.player_cannon_control.PlayerCannonControllerBlockEntity;
import com.verr1.taov.mixinduck.ICannonAccess;
import com.verr1.taov.util.VariableTicker;
import com.yourname.radaraddon.bread.cannon.MountedAntiairLauncherContraption;
import com.yourname.radaraddon.bread.cannon.MountedOrdinanceContraption;
import com.yourname.radaraddon.firecontrol.FireControlTrack;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelFcr;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestOps;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.lang.reflect.Method;

/**
 * 仅在 taov_core 已装载时由 {@link FcrAaSlewBridge} 触达。
 */
final class FcrAaSlewBridgeInner {

    /** 防空弹近似巡航块/秒，用于前置瞄准 */
    private static final double AA_LEAD_SPEED = 88.0;

    private FcrAaSlewBridgeInner() {}

    static boolean tryApplyScheduleAim(Object ctrlBe, Object tickCallback) {
        if (!(ctrlBe instanceof PlayerCannonControllerBlockEntity ctrl)) return false;
        if (!(tickCallback instanceof VariableTicker.TickCallback callback)) return false;
        Level level = ctrl.getLevel();
        if (!(level instanceof ServerLevel sl) || level.isClientSide) return false;

        BlockPos ctrlPos = ctrl.getBlockPos();
        // 炮镜 / 炮队镜优先；不抢玩家光学接管
        if (ScopeTaovBridge.isControllerClaimed(sl, ctrlPos)) return false;
        if (BatteryTelescopeBridge.isControllerClaimed(sl, ctrlPos)) return false;
        if (!ctrl.running()) return false;
        long sid = com.yourname.radaraddon.navalfc.NavalFcSlewBridge.shipIdAt(sl, ctrlPos);
        if (sid != 0L && !com.yourname.radaraddon.navalfc.NavalFcSlewBridge.cicSlewEnabled(sl, sid)) {
            return false;
        }

        BlockPos slewMount = firstRadarSlewMount(ctrl, sl);
        if (slewMount == null) return false;

        var trackOpt = com.yourname.radaraddon.cannon.TurretRadarBind.trackFor(sl, ctrlPos);
        if (trackOpt.isEmpty()) {
            trackOpt = com.yourname.radaraddon.cannon.TurretRadarBind.trackFor(sl, slewMount);
        }
        if (trackOpt.isEmpty()) {
            // FC-3：没有任何火控锁时，跟操作台火控席的手动视线（ext.fc_slave）
            trackOpt = com.yourname.radaraddon.firecontrol.FcrDirector.nearest(sl, slewMount);
        }
        if (trackOpt.isEmpty()) return false;
        FireControlTrack track = trackOpt.get();

        Vec3 from = VsShipCache.getBlockWorldPos(sl, slewMount);
        Vec3 aimAt = leadPoint(from, track.pos(), track.vel());
        Vec3 worldLook = aimAt.subtract(from);
        if (worldLook.lengthSqr() < 1e-8) {
            callback.setCooldownTicks(2);
            return true;
        }
        worldLook = worldLook.normalize();

        Vector3dc aimDir = toShipOrWorldDir(ctrl, worldLook);
        double yaw = clampYaw(PlayerCannonControllerBlockEntity.yawDeg(aimDir));
        double pitch = clampYaw(PlayerCannonControllerBlockEntity.pitchDeg(aimDir) + ctrl.pitchOffset());
        pitch = sightPitch(ctrl, pitch);

        yaw = ctrl.keepYawInRange(yaw);
        ctrl.setTargetYaw(nonNan(yaw));
        ctrl.setTargetPitch(nonNan(pitch));
        driveLinkedTels(ctrl, nonNan(yaw), nonNan(pitch));
        callback.setCooldownTicks(2);
        return true;
    }

    static boolean isAaMount(Level level, BlockPos mountPos) {
        if (aaContraptionAt(level, mountPos) != null) return true;
        return OrdinanceTelFcr.hasAa(ExistingBlockEntities.get(level, mountPos));
    }

    static boolean tryFireMount(ServerLevel level, BlockPos mountPos) {
        if (OrdinanceTelFcr.fire(level, mountPos)) return true;
        BlockEntity be = ExistingBlockEntities.get(level, mountPos);
        if (!(be instanceof ICannonAccess access) || access.taov$isRemoved()) return false;
        if (!access.taov$isAssembled()) return false;
        if (aaContraptionAt(level, mountPos) == null) return false;
        access.taov$fire(15, true);
        access.taov$fire(0, true);
        return true;
    }

    @Nullable
    private static BlockPos firstRadarSlewMount(PlayerCannonControllerBlockEntity ctrl, ServerLevel level) {
        try {
            for (ICannonAccess c : ctrl.all()) {
                if (c == null || c.taov$isRemoved() || !c.taov$isAssembled()) continue;
                BlockPos mount = c.taov$getBlockPos();
                if (mount == null) continue;
                BlockPos at = OrdinanceTelNestOps.bindPos(level, mount);
                if (at == null) at = mount;
                BlockEntity be = ExistingBlockEntities.get(level, at);
                if (aaContraptionAt(level, at) != null || OrdinanceTelFcr.hasAa(be)) {
                    return at.immutable();
                }
                if (ordinanceContraptionAt(level, at) != null || OrdinanceTelFcr.firstOrdinance(be) != null) {
                    return at.immutable();
                }
                if (c instanceof OrdinanceTelBlockEntity tel && tel.yawAxis()) {
                    return at.immutable();
                }
                PitchOrientedContraptionEntity poce = null;
                try {
                    poce = c.taov$getContraption();
                } catch (Throwable ignored) {
                }
                if (poce != null && poce.isAlive()
                        && poce.getContraption() instanceof MountedOrdinanceContraption) {
                    return at.immutable();
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    @Nullable
    static MountedOrdinanceContraption ordinanceContraptionAt(Level level, BlockPos mountPos) {
        BlockEntity be = ExistingBlockEntities.get(level, mountPos);
        PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(be);
        if (poce == null) poce = OrdinanceTelFcr.firstOrdinance(be);
        if (poce == null || !poce.isAlive()) return null;
        if (poce.getContraption() instanceof MountedOrdinanceContraption mo) {
            return mo;
        }
        return null;
    }

    @Nullable
    static MountedAntiairLauncherContraption aaContraptionAt(Level level, BlockPos mountPos) {
        BlockEntity be = ExistingBlockEntities.get(level, mountPos);
        PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(be);
        if (poce == null) poce = OrdinanceTelFcr.firstAa(be);
        if (poce == null || !poce.isAlive()) return null;
        if (poce.getContraption() instanceof MountedAntiairLauncherContraption aa) {
            return aa;
        }
        return null;
    }

    private static void driveLinkedTels(PlayerCannonControllerBlockEntity ctrl, double yaw, double pitch) {
        try {
            for (ICannonAccess c : ctrl.all()) {
                if (!(c instanceof OrdinanceTelBlockEntity tel) || tel.taov$isRemoved()) continue;
                if (!tel.yawAxis()) continue;
                tel.taov$setYaw((float) yaw);
                tel.taov$setPitch((float) pitch);
            }
        } catch (Throwable ignored) {
        }
    }

    private static Vec3 leadPoint(Vec3 from, Vec3 targetPos, Vec3 targetVel) {
        if (targetVel == null) targetVel = Vec3.ZERO;
        try {
            return com.yourname.radaraddon.MissileGuidanceSystem.computeInterceptPoint(
                    from, AA_LEAD_SPEED, targetPos, targetVel);
        } catch (Throwable t) {
            double dist = from.distanceTo(targetPos);
            double tsec = dist / Math.max(8.0, AA_LEAD_SPEED);
            return targetPos.add(targetVel.scale(Math.min(6.0, tsec)));
        }
    }

    /** 船上把世界视线转到船体坐标系；失败则退回世界方向。 */
    private static Vector3dc toShipOrWorldDir(PlayerCannonControllerBlockEntity ctrl, Vec3 worldLook) {
        Vector3d world = new Vector3d(worldLook.x, worldLook.y, worldLook.z);
        try {
            Method isOnShip = ctrl.getClass().getMethod("isOnShip");
            Object onShip = isOnShip.invoke(ctrl);
            if (!(onShip instanceof Boolean b) || !b) return world;

            Method readSelf = ctrl.getClass().getMethod("readSelf");
            Object shipPhys = readSelf.invoke(ctrl);
            if (shipPhys == null) return world;
            Method w2s = shipPhys.getClass().getMethod("w2sTransform");
            Object transform = w2s.invoke(shipPhys);
            if (transform == null) return world;
            Method td = transform.getClass().getMethod("transformDirection", Vector3dc.class, Vector3d.class);
            Object out = td.invoke(transform, world, new Vector3d());
            if (out instanceof Vector3dc v) return v;
        } catch (Throwable ignored) {
        }
        return world;
    }

    private static double clampYaw(double y) {
        return y < 0.0 ? y + 360.0 : (y > 360.0 ? y - 360.0 : y);
    }

    private static double nonNan(double v) {
        return Double.isNaN(v) || Double.isInfinite(v) ? 0.0 : v;
    }

    private static double sightPitch(PlayerCannonControllerBlockEntity ctrl, double pitch) {
        try {
            var m = PlayerCannonControllerBlockEntity.class.getDeclaredMethod("airshipSightPitch", double.class);
            m.setAccessible(true);
            return (Double) m.invoke(ctrl, pitch);
        } catch (Throwable t) {
            return Math.max(-85.0, Math.min(60.0, Math.IEEEremainder(pitch, 360.0)));
        }
    }
}
