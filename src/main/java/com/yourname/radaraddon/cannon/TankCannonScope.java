package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.tank.TankCannonBlockEntity;
import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.turret.TurretLease;
import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The existing modern sight has its own cursor, independent of bore superelevation. */
final class TankCannonScope {
    private TankCannonScope() {}

    static TankCannonBlockEntity gun(Level level, BlockPos mount) {
        return ExistingBlockEntities.get(level, mount) instanceof TankCannonBlockEntity gun ? gun : null;
    }

    static float[] angles(TankCannonBlockEntity gun, float pt) {
        TurretRingBlockEntity ring = TurretFrames.ringAt(gun.getLevel(), gun.getBlockPos());
        float yaw = gun.facing().toYRot() + (ring == null ? 0 : (float) ring.yaw(pt));
        return new float[]{yaw, gun.pitch(pt)};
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
}
