package com.yourname.radaraddon.campaign.soldier;

/**
 * PL-016 S8 (D7 "与守城坦克协同，不挡路"): a soldier steps out of a campaign tank's way - when it stands within {@link #NEAR} of
 * the tank, or in the lane the tank drives along (ahead up to {@link #AHEAD}, half-width {@link #LANE}). The step goes sideways
 * off the lane, to the side the soldier already leans to. Pure Java, top-level.
 */
public final class SoldierYield {
    public static final double NEAR = 4.5, AHEAD = 20, LANE = 3.5, MOVING = 0.03, ASIDE = 6.5;

    private SoldierYield() {}

    /** Staggered horizontal separation. Wall/door or cover pressure contracts the preferred gap. */
    static double spacing(boolean cover, int openSides) {
        return (cover?1.0:1.2)+(cover?.25:.45)*Math.max(0,Math.min(4,openSides));
    }
    static double push(double distance,double preferred) {
        return Math.max(0,Math.min(.115,(preferred-distance)*.065));
    }

    /** Should a soldier at (x, z) clear the way of a tank at (tx, tz) moving (vx, vz) blocks a tick. */
    public static boolean inWay(double x, double z, double tx, double tz, double vx, double vz) {
        double dx = x - tx, dz = z - tz;
        if (dx * dx + dz * dz < NEAR * NEAR) return true;
        double v = Math.hypot(vx, vz);
        if (v < MOVING) return false;
        double ux = vx / v, uz = vz / v, along = dx * ux + dz * uz;
        if (along < 0 || along > AHEAD) return false;
        return Math.abs(dx * -uz + dz * ux) < LANE;
    }

    /** The vehicle brakes only for the forward corridor. The larger inWay area gives pedestrians time to leave. */
    public static boolean blocksDrive(double x, double y, double z, double ux, double uz, double distance) {
        double along = x * ux + z * uz;
        return Math.abs(y) <= 3 && along >= 0 && along <= Math.min(11.7, distance + 2.7)
                && Math.abs(z * ux - x * uz) <= 2.7;
    }

    /** Where to step: ASIDE off the tank's lane, on the soldier's side of it ({x, z}). A standing tank: straight away from it. */
    public static double[] aside(double x, double z, double tx, double tz, double vx, double vz) {
        double dx = x - tx, dz = z - tz, v = Math.hypot(vx, vz);
        if (v < MOVING) {
            double d = Math.max(1e-6, Math.hypot(dx, dz));
            return new double[]{tx + dx / d * (NEAR + ASIDE), tz + dz / d * (NEAR + ASIDE)};
        }
        double ux = vx / v, uz = vz / v, side = dx * -uz + dz * ux;
        double s = side >= 0 ? 1 : -1, along = dx * ux + dz * uz;
        double off = LANE + ASIDE;
        return new double[]{tx + ux * along + -uz * s * off, tz + uz * along + ux * s * off};
    }
}
