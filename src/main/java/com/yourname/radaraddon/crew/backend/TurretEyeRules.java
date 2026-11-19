package com.yourname.radaraddon.crew.backend;

/**
 * User 11-18 (a crew sight on a turret looked into the scope block / the turret's own blocks): on a gun carried by a turret the
 * crew's eye is automatic - where the barrel leaves the turret. Walk the bore from the breech toward the muzzle; the barrel has
 * left the turret after its LAST point inside a turret cell (an air pocket around the breech inside a closed turret does not
 * count as outside); from there, the first point lifted {@link #LIFT} along the gun's up and {@link #AHEAD} along the bore whose
 * surroundings ({@link #CLEAR}) touch no turret cell is the eye. No exit within the gun's length + {@link #PAST_MUZZLE}: the
 * muzzle with the same offsets. Pure: one frame for every vector (the turret's block coordinates), the turret's cells behind
 * {@link Solid}. Top-level.
 */
public final class TurretEyeRules {
    private TurretEyeRules() {}

    /** Walk step along the bore (blocks). */
    public static final double STEP = 0.1;
    /** Above the bore axis (blocks): a one-block barrel's top + 0.25 - the turret's own sight height (TurretGunPort.SIGHT_UP). */
    public static final double LIFT = 0.75;
    /** Ahead of the exit along the bore (blocks), off the mantlet's face. */
    public static final double AHEAD = 0.3;
    /** Half size of the cube about the eye that must be free of turret cells (blocks; the camera's near plane and a margin). */
    public static final double CLEAR = 0.3;
    /** How far past the muzzle the walk may go (blocks). */
    public static final double PAST_MUZZLE = 2.0;

    /** A turret cell at this point (the turret's block coordinates). */
    @FunctionalInterface
    public interface Solid {
        boolean at(double x, double y, double z);
    }

    /**
     * The eye: {@code start} the breech (the gun's anchor centre), {@code bore} and {@code up} unit vectors of the gun now,
     * {@code length} the gun's length forward of the start (blocks). Never null for finite input.
     */
    public static double[] eye(double[] start, double[] bore, double[] up, double length, Solid solid) {
        double len = Double.isFinite(length) ? Math.max(0, length) : 0;
        double max = len + PAST_MUZZLE;
        int n = (int) Math.ceil(max / STEP);
        int from = 0;
        for (int i = n; i >= 0; i--) {                        // the barrel's last point inside the turret
            double t = Math.min(max, i * STEP);
            if (solid.at(start[0] + bore[0] * t, start[1] + bore[1] * t, start[2] + bore[2] * t)) {
                from = i + 1;
                break;
            }
        }
        for (int i = from; i <= n; i++) {
            double[] e = offset(start, bore, up, Math.min(max, i * STEP));
            if (clear(e, solid)) return e;
        }
        return offset(start, bore, up, len);                  // never clear: at the muzzle
    }

    /**
     * User 11-19 ("炮镜和炮不像是同轴的; 为什么非得在炮管上方，而不是炮镜的实际位置然后再伸长"): a scope's eye - from the scope
     * itself ({@code start}) pushed forward along {@code dir} (the bore, unit) only as far as needed: past the LAST turret cell
     * on that line within {@code max} blocks (the scope's own cell, a front plate; an air pocket inside a closed turret is
     * not outside), then the first point whose surroundings ({@link #CLEAR}) are free. The lateral / vertical offset of the
     * scope from the bore is kept. Null when no such point within {@code max} (the caller falls back).
     */
    public static double[] ahead(double[] start, double[] dir, double max, Solid solid) {
        double m = Double.isFinite(max) ? Math.max(0, max) : 0;
        int n = (int) Math.ceil(m / STEP);
        int from = 0;
        for (int i = n; i >= 0; i--) {
            double t = Math.min(m, i * STEP);
            if (solid.at(start[0] + dir[0] * t, start[1] + dir[1] * t, start[2] + dir[2] * t)) {
                from = i + 1;
                break;
            }
        }
        for (int i = from; i <= n; i++) {
            double t = Math.min(m, i * STEP);
            double[] e = {start[0] + dir[0] * t, start[1] + dir[1] * t, start[2] + dir[2] * t};
            if (clear(e, solid)) return e;
        }
        return null;
    }

    /** The bore point at {@code t}, {@link #AHEAD} on and {@link #LIFT} up. */
    public static double[] offset(double[] start, double[] bore, double[] up, double t) {
        double a = t + AHEAD;
        return new double[]{start[0] + bore[0] * a + up[0] * LIFT, start[1] + bore[1] * a + up[1] * LIFT, start[2] + bore[2] * a + up[2] * LIFT};
    }

    /** No turret cell within {@link #CLEAR} of {@code p} (its centre and the cube's eight corners). */
    public static boolean clear(double[] p, Solid solid) {
        if (solid.at(p[0], p[1], p[2])) return false;
        for (int c = 0; c < 8; c++) {
            double x = p[0] + ((c & 1) == 0 ? -CLEAR : CLEAR), y = p[1] + ((c & 2) == 0 ? -CLEAR : CLEAR), z = p[2] + ((c & 4) == 0 ? -CLEAR : CLEAR);
            if (solid.at(x, y, z)) return false;
        }
        return true;
    }
}
