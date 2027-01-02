package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VSCompat;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannon_control.fixed_cannon_mount.FixedCannonMountBlockEntity;

/**
 * CBC 炮架瞄准：镜头位置/朝向与 {@link CannonScopeAttachments} / 世界渲染同一套。
 */
public final class CannonScopeAim {

    private CannonScopeAim() {}

    @Nullable
    public static CannonScopeAimSample sample(Level level, BlockPos mountPos, float partialTick) {
        if (level == null || mountPos == null) return null;
        BlockEntity be = level.getBlockEntity(mountPos);
        if (!isMount(be)) return null;

        Object ship = VS2ReflectionHelper.getShipManagingPos(level, mountPos);
        if (ship == null) ship = VSCompat.getShipAt(level, mountPos);

        double side = 1;
        CannonScopeAttachments.Attachment att = CannonScopeAttachments.peek(level, mountPos);
        if (att != null && !att.isEmpty()) side = att.side();

        PitchOrientedContraptionEntity poce = contraptionOf(be);
        Vec3 look;
        boolean assembled = poce != null && poce.isAlive();
        Vec3 tip;
        if (assembled) {
            // 与世界渲染同一套：先世界方向，再挂点，再眼点前移
            look = worldLookFromPoce(poce, partialTick, ship);
            tip = CannonScopeAttachments.eyeWorldOnPoce(poce, side, partialTick, look);
        } else if (be instanceof CannonMountBlockEntity mount) {
            look = lookFromMountAngles(mount.getYawOffset(partialTick), mount.getPitchOffset(partialTick),
                    mount.getContraptionDirection());
            look = toWorldDirection(ship, look);
            tip = CannonScopeAttachments.scopeWorldLoose(level, mountPos, side);
            if (look.lengthSqr() > 1e-8) tip = tip.add(look.normalize().scale(CannonScopeAttachments.EYE_FORWARD));
        } else if (be instanceof FixedCannonMountBlockEntity fixed) {
            Direction dir = fixed.getContraptionDirection();
            look = new Vec3(dir.getStepX(), dir.getStepY(), dir.getStepZ());
            look = toWorldDirection(ship, look);
            tip = CannonScopeAttachments.scopeWorldLoose(level, mountPos, side);
            if (look.lengthSqr() > 1e-8) tip = tip.add(look.normalize().scale(CannonScopeAttachments.EYE_FORWARD));
        } else {
            look = new Vec3(0, 0, 1);
            tip = CannonScopeAttachments.scopeWorldLoose(level, mountPos, side);
        }

        if (look.lengthSqr() < 1e-8) look = new Vec3(0, 0, 1);
        else look = look.normalize();

        return new CannonScopeAimSample(tip, look, yawFromLook(look), pitchFromLook(look), assembled);
    }

    /**
     * 现代炮镜镜头：炮管中心 + 左右/前后各最多一格。
     * {@code camSide} -1 左 / 0 / +1 右；{@code camFwd} -1 后 / 0 / +1 前。
     */
    @Nullable
    public static CannonScopeAimSample sampleModern(Level level, BlockPos mountPos, float partialTick, int camSide, int camFwd) {
        if (level == null || mountPos == null) return null;
        BlockEntity be = ExistingBlockEntities.get(level, mountPos);
        if (be instanceof com.yourname.radaraddon.tank.TankCannonBlockEntity gun)
            return TankCannonScope.sample(gun, partialTick, camSide, camFwd, null);
        if (be instanceof com.yourname.radaraddon.turret.TurretRingBlockEntity ring)
            return TankCannonScope.sampleRing(ring, partialTick, camSide, camFwd, null);
        if (!isMount(be)) return null;

        Object ship = VS2ReflectionHelper.getShipManagingPos(level, mountPos);
        if (ship == null) ship = VSCompat.getShipAt(level, mountPos);

        PitchOrientedContraptionEntity poce = contraptionOf(be);
        Vec3 look;
        Vec3 up;
        boolean assembled = poce != null && poce.isAlive();
        Vec3 origin;
        if (assembled) {
            look = worldLookFromPoce(poce, partialTick, ship);
            up = worldUpFromPoce(poce, partialTick, ship);
            origin = poce.toGlobalVector(new Vec3(0.5, 0.5, 0.5), partialTick);
            origin = CannonScopeAttachments.ensureWorldCoords(level, mountPos, origin);
        } else {
            if (be instanceof CannonMountBlockEntity mount) {
                look = lookFromMountAngles(mount.getYawOffset(partialTick), mount.getPitchOffset(partialTick),
                        mount.getContraptionDirection());
                look = toWorldDirection(ship, look);
            } else if (be instanceof FixedCannonMountBlockEntity fixed) {
                Direction dir = fixed.getContraptionDirection();
                look = new Vec3(dir.getStepX(), dir.getStepY(), dir.getStepZ());
                look = toWorldDirection(ship, look);
            } else {
                look = new Vec3(0, 0, 1);
            }
            up = toWorldDirection(ship, new Vec3(0, 1, 0));
            origin = CannonScopeAttachments.scopeWorldLoose(level, mountPos, 0);
        }
        if (look.lengthSqr() < 1e-8) look = new Vec3(0, 0, 1);
        else look = look.normalize();
        if (up.lengthSqr() < 1e-8) up = new Vec3(0, 1, 0);
        else up = up.normalize();
        Vec3 right = look.cross(up);
        if (right.lengthSqr() < 1e-8) {
            right = CannonScopeAttachments.sideRight(CannonScopeAttachments.aimFacing(level, mountPos));
        } else {
            right = right.normalize();
        }
        int side = camSide < 0 ? -1 : (camSide > 0 ? 1 : 0);
        int fwd = camFwd < 0 ? -1 : (camFwd > 0 ? 1 : 0);
        if (side == 0 && fwd == 0) side = 1;
        Vec3 tip = origin
                .add(right.scale(side))
                .add(look.scale(fwd))
                .add(up.scale(0.12));
        return new CannonScopeAimSample(tip, look, yawFromLook(look), pitchFromLook(look), assembled);
    }

    /**
     * GPS-LOS：镜头用给定炮座角（视线），不跟炮管超仰。原点在炮座格，不跟 POCE 俯仰走。
     */
    @Nullable
    public static CannonScopeAimSample sampleModernSight(Level level, BlockPos mountPos, float partialTick,
                                           int camSide, int camFwd, float yawDeg, float pitchDeg) {
        if (level == null || mountPos == null) return null;
        BlockEntity be = ExistingBlockEntities.get(level, mountPos);
        if (be instanceof com.yourname.radaraddon.tank.TankCannonBlockEntity gun)
            return TankCannonScope.sample(gun, partialTick, camSide, camFwd, lookFromMountAngles(yawDeg, pitchDeg, gun.facing()));
        if (be instanceof com.yourname.radaraddon.turret.TurretRingBlockEntity ring)
            return TankCannonScope.sampleRing(ring, partialTick, camSide, camFwd, lookFromMountAngles(yawDeg, pitchDeg, ring.ringFacing()));
        if (!isMount(be)) return null;

        Object ship = VS2ReflectionHelper.getShipManagingPos(level, mountPos);
        if (ship == null) ship = VSCompat.getShipAt(level, mountPos);

        Direction facing = mountFacing(be);
        Vec3 look = lookFromMountAngles(yawDeg, pitchDeg, facing);
        look = toWorldDirection(ship, look);
        if (look.lengthSqr() < 1e-8) look = new Vec3(0, 0, 1);
        else look = look.normalize();
        Vec3 up = toWorldDirection(ship, new Vec3(0, 1, 0));
        if (up.lengthSqr() < 1e-8) up = new Vec3(0, 1, 0);
        else up = up.normalize();
        Vec3 right = look.cross(up);
        if (right.lengthSqr() < 1e-8) {
            right = CannonScopeAttachments.sideRight(facing);
        } else {
            right = right.normalize();
        }
        up = right.cross(look);
        if (up.lengthSqr() > 1e-8) up = up.normalize();

        PitchOrientedContraptionEntity poce = contraptionOf(be);
        boolean assembled = poce != null && poce.isAlive();
        Vec3 origin = CannonScopeAttachments.scopeWorldLoose(level, mountPos, 0);
        int side = camSide < 0 ? -1 : (camSide > 0 ? 1 : 0);
        int fwd = camFwd < 0 ? -1 : (camFwd > 0 ? 1 : 0);
        if (side == 0 && fwd == 0) side = 1;
        Vec3 tip = origin
                .add(right.scale(side))
                .add(look.scale(fwd))
                .add(up.scale(0.12));
        return new CannonScopeAimSample(tip, look, yawFromLook(look), pitchFromLook(look), assembled);
    }

    public static Direction mountFacing(@Nullable BlockEntity be) {
        try {
            if (be instanceof CannonMountBlockEntity mount) return mount.getContraptionDirection();
            if (be instanceof FixedCannonMountBlockEntity fixed) return fixed.getContraptionDirection();
        } catch (Throwable ignored) {
        }
        return Direction.NORTH;
    }

    @Nullable
    public static PitchOrientedContraptionEntity contraptionOf(@Nullable BlockEntity be) {
        if (be instanceof CannonMountBlockEntity mount) return mount.getContraption();
        if (be instanceof FixedCannonMountBlockEntity fixed) return fixed.getContraption();
        // CREW-P3T card 3.3: a turret trunnion's gun is a POCE as well (its yaw includes the turret's turn)
        if (be instanceof com.yourname.radaraddon.turret.TurretTrunnionBlockEntity trunnion) return trunnion.gun();
        return null;
    }

    public static boolean isMount(@Nullable BlockEntity be) {
        return be instanceof CannonMountBlockEntity || be instanceof FixedCannonMountBlockEntity;
    }

    /**
     * CREW-P3T card 3.3 (only added to): where the T0 scope item may be hung - a CBC mount ({@link #isMount}) or a turret's
     * trunnion ({@code radaraddon:turret_trunnion}). The other scope paths keep {@link #isMount}: a scope on a trunnion is the
     * crew's sight only (P3S S1).
     */
    public static boolean isScopeMount(@Nullable BlockEntity be) {
        return isMount(be) || be instanceof com.yourname.radaraddon.rcws.DualTurretEntity
                || be instanceof com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity
                || be instanceof com.yourname.radaraddon.rcws.RcwsStationBlockEntity
                || be instanceof com.yourname.radaraddon.turret.TurretRingBlockEntity
                || be instanceof com.yourname.radaraddon.turret.TurretRingPartBlockEntity
                || be instanceof com.yourname.radaraddon.turret.TurretTrunnionBlockEntity
                || be instanceof com.yourname.radaraddon.tank.ITankMainGun;
    }

    public static boolean isAssembled(@Nullable BlockEntity be) {
        PitchOrientedContraptionEntity poce = contraptionOf(be);
        return poce != null && poce.isAlive();
    }

    private static Vec3 lookFromPoce(PitchOrientedContraptionEntity poce, float pt) {
        Direction init = poce.getInitialOrientation();
        Vec3 localFwd = new Vec3(init.getStepX(), init.getStepY(), init.getStepZ());
        Vec3 look = poce.applyRotation(localFwd, pt);
        if (look.lengthSqr() < 1e-8) return localFwd;
        return look.normalize();
    }

    private static Vec3 upFromPoce(PitchOrientedContraptionEntity poce, float pt) {
        Vec3 localUp = new Vec3(0, 1, 0);
        Vec3 up = poce.applyRotation(localUp, pt);
        if (up.lengthSqr() < 1e-8) return localUp;
        return up.normalize();
    }

    /**
     * 组装炮开火方向（世界系）。实体在船坞坐标时对方向做船变换，与挂点 {@code ensureWorldCoords} 对齐。
     */
    public static Vec3 worldLookFromPoce(PitchOrientedContraptionEntity poce, float pt, @Nullable Object ship) {
        Vec3 look = lookFromPoce(poce, pt);
        return maybeShipDirection(poce, pt, ship, look);
    }

    public static Vec3 worldUpFromPoce(PitchOrientedContraptionEntity poce, float pt, @Nullable Object ship) {
        Vec3 up = upFromPoce(poce, pt);
        return maybeShipDirection(poce, pt, ship, up);
    }

    private static Vec3 maybeShipDirection(PitchOrientedContraptionEntity poce, float pt,
                                          @Nullable Object ship, Vec3 dir) {
        if (ship == null || dir == null) return dir;
        double ex = Mth.lerp(pt, poce.xo, poce.getX());
        double ez = Mth.lerp(pt, poce.zo, poce.getZ());
        if (!CannonScopeAttachments.looksShipyard(ex, ez)) return dir.normalize();
        return toWorldDirection(ship, dir);
    }

    /** 供世界渲染等复用。 */
    public static Vec3 lookFromPocePublic(PitchOrientedContraptionEntity poce, float pt) {
        return lookFromPoce(poce, pt);
    }

    public static Vec3 upFromPocePublic(PitchOrientedContraptionEntity poce, float pt) {
        return upFromPoce(poce, pt);
    }

    public static Vec3 lookFromMountAngles(float yawDeg, float pitchDeg, Direction facing) {
        float sgn = -1f;
        double yaw = Math.toRadians(sgn * yawDeg);
        double pitch = Math.toRadians(pitchDeg);
        Vec3 look = new Vec3(
                Math.cos(pitch) * Math.sin(yaw),
                Math.sin(pitch),
                Math.cos(pitch) * Math.cos(yaw));
        if (look.lengthSqr() < 1e-8) {
            return new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ());
        }
        return look.normalize();
    }

    public static Vec3 toWorldDirectionPublic(@Nullable Object ship, Vec3 localOrWorld) {
        return toWorldDirection(ship, localOrWorld);
    }

    private static Vec3 toWorldDirection(@Nullable Object ship, Vec3 localOrWorld) {
        if (ship == null) return localOrWorld;
        Vec3 w = VS2ReflectionHelper.transformDirectionToWorld(ship, localOrWorld);
        return w != null && w.lengthSqr() > 1e-8 ? w.normalize() : localOrWorld.normalize();
    }

    public static float yawFromLook(Vec3 look) {
        return (float) Math.toDegrees(Math.atan2(-look.x, look.z));
    }

    public static float pitchFromLook(Vec3 look) {
        double h = Math.sqrt(look.x * look.x + look.z * look.z);
        return (float) Math.toDegrees(Math.atan2(-look.y, h));
    }

    public static float wrapYaw(float yaw) {
        return Mth.wrapDegrees(yaw);
    }
}
