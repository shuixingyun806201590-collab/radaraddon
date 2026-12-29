package com.yourname.radaraddon;

import com.yourname.radaraddon.block.ElectroOpticalPod2Block;
import com.yourname.radaraddon.block.LaserTargetingPodBlock;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 光电吊舱光学几何：POINT / TRACK / LASE 符号，以及 II 型镜头在模型头部。
 */
public final class EoOptics {

    private EoOptics() {}

    public static String modeName(boolean lasing, long lockedShipId) {
        if (lasing) return "LASE";
        if (lockedShipId != 0L) return "TRACK";
        return "POINT";
    }

    /**
     * II 型：先沿机头到光学头，再沿瞄准方向推出镜头，避免侧面瞄准时相机还埋在管子里。
     * 旧遥控站：沿瞄准短推出。
     */
    public static Vec3 opticalTip(BlockState state, Vec3 mount, Vec3 look, @Nullable Object ship) {
        return opticalTip(state, mount, look, ship, null);
    }

    /**
     * @param worldForward 僚机等无 VS 船时，已转到世界系的机头方向；空则仍用方块 FACING + 船变换。
     */
    public static Vec3 opticalTip(BlockState state, Vec3 mount, Vec3 look, @Nullable Object ship,
                                 @Nullable Vec3 worldForward) {
        if (state != null && state.getBlock() instanceof ElectroOpticalPod2Block) {
            Vec3 forward;
            if (worldForward != null && worldForward.lengthSqr() > 1.0e-8) {
                forward = worldForward.normalize();
            } else {
                Direction face = state.getValue(LaserTargetingPodBlock.FACING);
                forward = Vec3.atLowerCornerOf(face.getNormal()).normalize();
                if (ship != null) {
                    Vec3 fw = VS2ReflectionHelper.transformDirectionToWorld(ship, forward);
                    if (fw != null) forward = fw.normalize();
                }
            }
            Vec3 head = mount.add(forward.scale(LaserTargetingPodBlockEntity.TIP_OUT_EO2_HEAD));
            Vec3 aim = (look == null || look.lengthSqr() < 1.0e-8) ? forward : look.normalize();
            return head.add(aim.scale(LaserTargetingPodBlockEntity.TIP_OUT_EO2_LOOK));
        }
        Vec3 aim = (look == null || look.lengthSqr() < 1.0e-8) ? new Vec3(0, 0, 1) : look.normalize();
        return mount.add(aim.scale(LaserTargetingPodBlockEntity.TIP_OUT));
    }

    public static Vec3 opticalTip(BlockState state, BlockPos worldPos, Vec3 mount, Vec3 look, @Nullable Object ship) {
        return opticalTip(state, mount, look, ship);
    }

    public static boolean isGpsCoordKind(byte kind) {
        return LaserPodRackScan.isPgWeaponKind(kind)
                && !LaserPodRackScan.isLaserSeekerKind(kind)
                && !LaserPodRackScan.isRadarSeekerKind(kind);
    }

    /** HUD TOF 用：选中弹种粗估速度（格/秒）。 */
    public static double tofSpeed(byte kind) {
        if (LaserPodRackScan.isLmurKind(kind)) return MissileFlightProfiles.LMUR_305.maxSpeed() * 20 * com.yourname.radaraddon.flight.MissileFlightScale.WORLD_DEFAULT.speed();
        if (kind == LaserPodRackScan.KIND_S25O) return 110.0; // coarse TOF only, ballistic speed varies
        if (LaserPodRackScan.isRocketKind(kind)) return kind == 32 ? 90.0 : 80.0;
        if (LaserPodRackScan.isCruiseKind(kind)) return 90.0;
        if (LaserPodRackScan.isGlideKind(kind)) return 40.0;
        if (LaserPodRackScan.isJdamKind(kind) || (LaserPodRackScan.isBombKind(kind) && kind != 0)) return 70.0;
        if (LaserPodRackScan.isRadarSeekerKind(kind)) return 140.0;
        return 80.0;
    }

    public static boolean canFire(boolean loaded, byte kind, boolean lasing, long lockedShipId) {
        return canFire(loaded, kind, lasing, lockedShipId, false);
    }
    public static boolean canFire(boolean loaded, byte kind, boolean lasing, long lockedShipId, boolean hasGps) {
        if (!loaded) return false;
        if (LaserPodRackScan.isLmurKind(kind)) return true; // Blind TV is available. The station revalidates IR.
        if (LaserPodRackScan.isRocketKind(kind)) return true;
        if (LaserPodRackScan.isDecoyKind(kind)) return true;
        if (LaserPodRackScan.isDumbBombKind(kind)) return true;
        if (LaserPodRackScan.isOrdinanceKind(kind)) return true;
        if (LaserPodRackScan.isLineChargeKind(kind)) return true;
        if (LaserPodRackScan.isAtgmDualKind(kind)) return lasing || lockedShipId != 0L;
        if (LaserPodRackScan.isRadarSeekerKind(kind)) return lockedShipId != 0L;
        if (LaserPodRackScan.isDualModeBombKind(kind)) return lasing || hasGps;
        if (LaserPodRackScan.isLaserSeekerKind(kind)) return lasing;
        if (isGpsCoordKind(kind)) return true;
        return lasing || lockedShipId != 0L;
    }
}
