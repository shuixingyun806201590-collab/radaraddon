package com.yourname.radaraddon.ai.ground.guards;

import com.yourname.radaraddon.ai.ground.GroundDriveIntent;
import com.yourname.radaraddon.ai.ground.GroundState;
import java.util.function.BooleanSupplier;

/** One stance per lock. Do not let the driver's ordinary stuck recovery back out of cover. */
final class GroundGuardPivot {
    private static final double ANGLE = Math.toRadians(30);
    private long last = Long.MIN_VALUE, probeAt, progressAt, blockedUntil;
    private double offset, initialYaw, x, z;
    private boolean turning;

    void clear() {
        last = Long.MIN_VALUE;
        blockedUntil = probeAt = 0;
        turning = false;
    }

    GroundDriveIntent hold(long now, GroundState h, double bearing, BooleanSupplier space) {
        if (last != now-1) {
            double error = GroundState.wrap(bearing-h.yaw());
            offset = Math.abs(error)<Math.toRadians(19) ? 0 : -Math.copySign(ANGLE,error);
            turning = false;
            probeAt = now;
        }
        last = now;
        double heading = GroundState.wrap(bearing+offset);
        double error = GroundState.wrap(heading-h.yaw());
        if (now<blockedUntil || !Double.isFinite(bearing) || Math.abs(h.roll())>.26 || Math.abs(h.pitch())>.3
                || Math.hypot(h.speed(),h.lateral())>.65 || Math.abs(error)<Math.toRadians(turning ? 1.8 : 4.5)) {
            turning = false;
            return GroundDriveIntent.STOP;
        }
        if (!turning || now>=probeAt || h.distTo(x,z)>.25) {
            if (!space.getAsBoolean()) return blocked(now);
            probeAt = now+10;
            x=h.x();
            z=h.z();
        }
        if (!turning || Math.abs(GroundState.wrap(h.yaw()-initialYaw))>Math.toRadians(1.5)) {
            initialYaw=h.yaw();
            progressAt=now;
        } else if (now-progressAt>=15) return blocked(now);
        turning = true;
        return GroundDriveIntent.heading(heading,0);
    }

    private GroundDriveIntent blocked(long now) {
        blockedUntil=now+60;
        turning=false;
        return GroundDriveIntent.STOP;
    }
}
