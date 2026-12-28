package com.yourname.radaraddon.munition;

import com.yourname.radaraddon.BreadMissileVsSafety;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/** Client endpoint update for missiles. An absolute packet is also used for normal fast travel. */
public final class MissilePacketPose {
    private MissilePacketPose() {}

    static boolean reset(boolean absolute, double distanceSq, double speedSq, double projection) {
        if (distanceSq > 128 * 128) return true;
        if (!absolute || distanceSq < 1e-6) return false;
        // Velocity packets can be clamped. Allow collinear flight beyond the relative packet range.
        return speedSq < 1e-6 || projection <= 0 || projection*projection < .5*distanceSq*speedSq;
    }

    public static void apply(Entity e, double x, double y, double z, float yaw, float pitch, boolean absolute) {
        double dx=x-e.getX(), dy=y-e.getY(), dz=z-e.getZ();
        var v=e.getDeltaMovement();
        boolean jump=reset(absolute, dx*dx+dy*dy+dz*dz, v.lengthSqr(), dx*v.x+dy*v.y+dz*v.z);
        e.setPos(x,y,z);
        e.setYRot(e.getYRot()+Mth.wrapDegrees(yaw-e.getYRot()));
        e.setXRot(e.getXRot()+Mth.wrapDegrees(pitch-e.getXRot()));
        if (jump) BreadMissileVsSafety.snapOldTransform(e);
    }
}
