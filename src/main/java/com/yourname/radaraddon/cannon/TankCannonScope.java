package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.tank.TankCannonBlockEntity;
import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.turret.TurretLease;
import com.yourname.radaraddon.turret.TurretRingBlock;
import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** The existing modern sight has its own cursor, independent of bore superelevation. Supports both TankCannon and TurretRing. */
final class TankCannonScope {
    private TankCannonScope() {}

    static TankCannonBlockEntity gun(Level level, BlockPos mount) {
        return ExistingBlockEntities.get(level, mount) instanceof TankCannonBlockEntity gun ? gun : null;
    }

    @Nullable
    static TurretRingBlockEntity ring(Level level, BlockPos mount) {
        return TurretRingBlock.resolveMaster(level, mount);
    }

    @Nullable
    static TankCannonBlockEntity mainGunOn(@Nullable TurretRingBlockEntity ring) {
        if (ring == null || ring.getLevel() == null || !ring.active()) return null;
        Level level = ring.getLevel();
        for (BlockPos cell : ring.liveCells()) {
            if (ExistingBlockEntities.get(level, cell) instanceof TankCannonBlockEntity gun && !gun.isRemoved()) {
                return gun;
            }
        }
        return null;
    }

    static float[] angles(TankCannonBlockEntity gun, float pt) {
        TurretRingBlockEntity ring = TurretFrames.ringAt(gun.getLevel(), gun.getBlockPos());
        float yaw = gun.facing().toYRot() + (ring == null ? 0 : (float) ring.yaw(pt));
        return new float[]{yaw, gun.pitch(pt)};
    }

    static float[] ringAngles(TurretRingBlockEntity ring, float pt) {
        TankCannonBlockEntity gun = mainGunOn(ring);
        if (gun != null) return angles(gun, pt);
        float yaw = ring.sightBaseYaw() + (float) ring.yaw(pt);
        return new float[]{yaw, 0f};
    }

    static CannonScopeAimSample sample(TankCannonBlockEntity gun, float pt, int side, int fwd, Vec3 aim) {
        Vec3 look = aim == null ? gun.directionWorld(pt) : gun.worldAxis(aim);
        Vec3 up = gun.worldAxis(new Vec3(0, 1, 0));
        Vec3 right = look.cross(up).normalize();
        if (side == 0 && fwd == 0) side = 1;
        Vec3 tip = gun.pivotWorld(pt).add(right.scale(Integer.signum(side))).add(look.scale(Integer.signum(fwd)))
                .add(up.scale(.12));
        return new CannonScopeAimSample(tip, look, CannonScopeAim.yawFromLook(look),
                CannonScopeAim.pitchFromLook(look), true);
    }

    static CannonScopeAimSample sampleRing(TurretRingBlockEntity ring, float pt, int side, int fwd, @Nullable Vec3 aim) {
        TankCannonBlockEntity gun = mainGunOn(ring);
        if (gun != null) return sample(gun, pt, side, fwd, aim);
        Level level = ring.getLevel();
        Direction facing = ring.ringFacing();
        Vec3 localLook = aim != null ? aim : CannonScopeAim.lookFromMountAngles(ring.sightBaseYaw() + (float) ring.yaw(pt), 0f, facing);
        Vec3 localUp = new Vec3(0, 1, 0);
        Object ship = level == null ? null : VsPhysics.shipAt(level, ring.getBlockPos());
        boolean client = level != null && level.isClientSide();
        Vec3 look = ship != null ? CannonScopeAim.toWorldDirectionPublic(ship, localLook) : localLook.normalize();
        Vec3 up = ship != null ? CannonScopeAim.toWorldDirectionPublic(ship, localUp) : localUp;
        Vec3 right = look.cross(up);
        right = right.lengthSqr() < 1e-8 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 pivotLocal = ring.pivotCentre().add(0, 0.5, 0);
        Vec3 origin = ship != null ? VsPhysics.pointToWorld(ship, pivotLocal, client) : pivotLocal;
        if (origin == null) origin = pivotLocal;
        if (side == 0 && fwd == 0) side = 1;
        Vec3 tip = origin.add(right.scale(Integer.signum(side))).add(look.scale(Integer.signum(fwd))).add(up.scale(.12));
        return new CannonScopeAimSample(tip, look, CannonScopeAim.yawFromLook(look),
                CannonScopeAim.pitchFromLook(look), ring.active());
    }

    static boolean steer(ServerPlayer player, ServerLevel level, TankCannonBlockEntity gun, double yaw, double pitch) {
        if (!Double.isFinite(yaw) || !Double.isFinite(pitch) || !gun.mayOperate(player)
                || !CannonScopeOccupancy.isOccupiedBy(level, gun.getBlockPos(), player.getUUID())) return false;
        TurretRingBlockEntity ring = TurretFrames.ringAt(level, gun.getBlockPos());
        double base = gun.facing().toYRot();
        if (ring == null) yaw = base;
        else if (!ring.command(TurretLease.HAND, yaw - base, TurretRingBlockEntity.SLEW_DEFAULT)) return false;
        CannonScopeGpsHold hold = CannonScopeGps.get(player.getUUID());
        double range = hold != null && gun.getBlockPos().equals(hold.mount) ? hold.tankRange : 0;
        Vec3 local = CannonScopeAim.lookFromMountAngles((float) yaw, (float) pitch, gun.facing());
        gun.setAimCommand(gun.worldAxis(local), range, true);
        return true;
    }

    static boolean steerRing(ServerPlayer player, ServerLevel level, TurretRingBlockEntity ring, double yaw, double pitch) {
        if (player == null || !Double.isFinite(yaw) || !Double.isFinite(pitch)
                || !CannonScopeOccupancy.isOccupiedBy(level, ring.getBlockPos(), player.getUUID())) return false;
        if (!ring.active() || ring.stowing()) return false;
        TankCannonBlockEntity gun = mainGunOn(ring);
        double base = gun != null ? gun.facing().toYRot() : ring.sightBaseYaw();
        if (!ring.command(TurretLease.HAND, yaw - base, TurretRingBlockEntity.SLEW_DEFAULT)) return false;
        if (gun != null && gun.mayOperate(player)) {
            CannonScopeGpsHold hold = CannonScopeGps.get(player.getUUID());
            double range = hold != null && ring.getBlockPos().equals(hold.mount) ? hold.tankRange : 0;
            Vec3 local = CannonScopeAim.lookFromMountAngles((float) yaw, (float) pitch, gun.facing());
            gun.setAimCommand(gun.worldAxis(local), range, true);
        }
        return true;
    }

    static boolean fireRing(ServerPlayer player, ServerLevel level, TurretRingBlockEntity ring) {
        if (player == null || !CannonScopeOccupancy.isOccupiedBy(level, ring.getBlockPos(), player.getUUID())) return false;
        TankCannonBlockEntity gun = mainGunOn(ring);
        if (gun != null && gun.mayOperate(player) && gun.requestFire(player.getUUID())) return true;
        return ring.fireMountedCannons();
    }
}
