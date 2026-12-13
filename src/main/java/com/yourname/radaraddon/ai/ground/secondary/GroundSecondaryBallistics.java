package com.yourname.radaraddon.ai.ground.secondary;

import com.yourname.radaraddon.rcws.GunPodBallistics;
import com.yourname.radaraddon.rcws.RcwsBallistics;
import com.yourname.radaraddon.rcws.RcwsBallistics.Vec3d;

/** Uses the existing native AP-autocannon motion model with the HMG's own speed, never the gun pod's 10 blocks/tick. */
public final class GroundSecondaryBallistics {
    private GroundSecondaryBallistics() {}

    public static GroundSecondarySolution hmg(Vec3d from, Vec3d target, Vec3d targetPerTick,
            Vec3d ownPerTick, double speed, int life) {
        if (!finite(from) || !finite(target) || !finite(targetPerTick) || !finite(ownPerTick)
                || !Double.isFinite(speed) || speed <= 0 || life < 1 || life > 400) return null;
        double lo = .001;
        for (double hi = 1; hi <= life; hi++) {
            if (excess(from, target, targetPerTick, ownPerTick, speed, hi) > 0) { lo = hi; continue; }
            double end = hi;
            for (int i = 0; i < 32; i++) {
                double mid = (lo + end) * .5;
                if (excess(from, target, targetPerTick, ownPerTick, speed, mid) > 0) lo = mid;
                else end = mid;
            }
            Vec3d direction = required(from, target, targetPerTick, end).subtract(ownPerTick).normalize();
            return finite(direction) && direction.lengthSqr() > .99 ? new GroundSecondarySolution(direction, end) : null;
        }
        return null;
    }

    public static GroundSecondarySolution rcws(Vec3d from, Vec3d target, Vec3d targetMps) {
        if (!finite(from) || !finite(target) || !finite(targetMps)) return null;
        var s = RcwsBallistics.lead(from, target, targetMps, Vec3d.ZERO, RcwsBallistics.MG);
        return !s.hit() ? null : new GroundSecondarySolution(s.aimPoint().subtract(from).normalize(), s.timeSec() * 20);
    }

    private static double excess(Vec3d from, Vec3d target, Vec3d velocity, Vec3d own, double speed, double ticks) {
        return required(from, target, velocity, ticks).subtract(own).length() - speed;
    }

    private static Vec3d required(Vec3d from, Vec3d target, Vec3d velocity, double ticks) {
        Vec3d fall = GunPodBallistics.position(Vec3d.ZERO, Vec3d.ZERO, ticks);
        double scale = GunPodBallistics.position(Vec3d.ZERO, new Vec3d(1, 0, 0), ticks).x();
        return target.add(velocity.scale(ticks)).subtract(from).subtract(fall).scale(1.0 / scale);
    }

    public static boolean finite(Vec3d v) {
        return v != null && Double.isFinite(v.x()) && Double.isFinite(v.y()) && Double.isFinite(v.z());
    }
}
