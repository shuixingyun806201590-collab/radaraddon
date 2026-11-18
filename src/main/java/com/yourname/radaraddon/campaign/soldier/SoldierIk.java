package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-ANIM (card 4.4): two-bone leg IK in the leg's plane (the model faces -Z; a leg hangs down -y from the hip). The foot
 * target is given as (forward, down) from the hip (forward = toward -z). Returns the hip's and the knee's X rotations (degrees,
 * SamNode's Rx: positive swings the foot forward): the knee bends with the shin going back (knee points forward, never
 * backwards). Out of reach: the leg straight toward the target. Pure Java, top-level.
 */
public final class SoldierIk {
    private SoldierIk() {}

    /** {hipX, kneeX}: kneeX <= 0. */
    public static double[] twoBone(double thigh, double shin, double forward, double down) {
        double d = Math.hypot(forward, down);
        double phi = Math.atan2(forward, down);   // from straight down toward forward
        double reach = thigh + shin;
        if (d >= reach - 1e-9 || d < 1e-9) return new double[]{Math.toDegrees(phi), 0};
        d = Math.max(d, Math.abs(thigh - shin) + 1e-9);
        double alpha = Math.acos(clamp((thigh * thigh + d * d - shin * shin) / (2 * thigh * d)));
        double inner = Math.acos(clamp((thigh * thigh + shin * shin - d * d) / (2 * thigh * shin)));
        return new double[]{Math.toDegrees(phi + alpha), -Math.toDegrees(Math.PI - inner)};
    }

    /** The foot's (forward, down) from the hip for these angles (the forward kinematics twoBone inverts). */
    public static double[] foot(double thigh, double shin, double hipX, double kneeX) {
        double a = Math.toRadians(hipX), b = Math.toRadians(hipX + kneeX);
        return new double[]{thigh * Math.sin(a) + shin * Math.sin(b), thigh * Math.cos(a) + shin * Math.cos(b)};
    }

    private static double clamp(double c) {
        return Math.max(-1, Math.min(1, c));
    }
}
