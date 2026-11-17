package com.yourname.radaraddon.crew;

/**
 * CREW-P1b 3.6 (user 11-17: refine the movements, Soviet crew drill): the carried (scripted) moves of a crew member getting in /
 * out, as key frames. {@link #frame} gives, at time fraction t of a move, how far along the horizontal path (0..1), the height
 * change from the start in cells (+ up), and the pose to show. Pure, top-level.
 * <ul>
 *   <li>{@link #CLIMB} onto the hull (k cells up): hands up on the grab rails (half way up, 15% nearer), pull up (full height,
 *       35% nearer), a knee on the roof (cell centre), stand.</li>
 *   <li>{@link #HATCH_DOWN} (k cells): hand on the hatch, sit on the rim with the legs in (0.55 down), slide down holding on.</li>
 *   <li>{@link #HATCH_UP} (k cells): push up, head and shoulders out (k - 1.0), sit on the rim (k - 0.45), a knee up, stand.</li>
 *   <li>{@link #JUMP_DOWN} (k cells): crouch at the edge, jump out, land crouching.</li>
 *   <li>{@link #SLIDE}: level, crouched (out of a seat under a 1-high roof, off a hatch left open).</li>
 * </ul>
 */
public final class CrewMoves {
    private CrewMoves() {}

    public static final int CLIMB = 0, HATCH_DOWN = 1, HATCH_UP = 2, JUMP_DOWN = 3, SLIDE = 4;
    /** Poses (synced to the client as one byte). */
    public static final byte P_NONE = 0, P_REACH = 1, P_PULL = 2, P_KNEEL = 3, P_RIM_SIT = 4, P_RIM_PUSH = 5, P_JUMP = 6,
            P_ATTENTION = 7, P_HATCH = 8;

    /** Ticks a move takes for k cells of height. */
    public static int ticks(int move, int k) {
        k = Math.max(1, Math.abs(k));
        switch (move) {
            case CLIMB: return 8 + 5 * k;
            case HATCH_DOWN: case HATCH_UP: return 10 + 5 * k;
            case JUMP_DOWN: return 8 + 3 * k;
            default: return 10;
        }
    }

    /** {horizontal fraction 0..1, height change in cells (+ up), pose}. k = cells of height (positive). */
    public static double[] frame(int move, double t, int k) {
        t = t < 0 ? 0 : (t > 1 ? 1 : t);
        double[][] f = keys(move, Math.max(0, k));
        for (int i = 1; i < f.length; i++) {
            if (t <= f[i][0] || i == f.length - 1) {
                double[] a = f[i - 1], b = f[i];
                double u = b[0] > a[0] ? (t - a[0]) / (b[0] - a[0]) : 1;
                u = u < 0 ? 0 : (u > 1 ? 1 : u);
                return new double[]{a[1] + (b[1] - a[1]) * u, a[2] + (b[2] - a[2]) * u, b[3]};
            }
        }
        return new double[]{1, 0, P_NONE};
    }

    static double[][] keys(int move, int k) {
        switch (move) {
            case CLIMB: return new double[][]{{0, 0, 0, P_REACH}, {0.35, 0.15, 0.5 * k, P_REACH}, {0.7, 0.35, k, P_PULL}, {0.85, 0.7, k, P_KNEEL}, {1, 1, k, P_KNEEL}};
            case HATCH_DOWN: return new double[][]{{0, 0, 0, P_HATCH}, {0.2, 0, 0, P_HATCH}, {0.45, 0, -0.55, P_RIM_SIT}, {1, 0, -k, P_REACH}};
            case HATCH_UP: return new double[][]{{0, 0, 0, P_HATCH}, {0.35, 0, k - 1.0, P_RIM_PUSH}, {0.65, 0, k - 0.45, P_RIM_SIT}, {0.85, 0, k, P_KNEEL}, {1, 0, k, P_KNEEL}};
            case JUMP_DOWN: return new double[][]{{0, 0, 0, P_KNEEL}, {0.25, 0.05, 0, P_KNEEL}, {0.45, 0.35, 0.3, P_JUMP}, {0.9, 0.95, -k, P_JUMP}, {1, 1, -k, P_KNEEL}};
            default: return new double[][]{{0, 0, 0, P_KNEEL}, {1, 1, 0, P_KNEEL}};
        }
    }
}
