package com.yourname.radaraddon.crew;

/**
 * CREW-P1b 3.6 (user 11-17: refine the movements, Soviet crew drill): the carried (scripted) moves of a crew member getting in /
 * out, as key frames. {@link #frame} gives, at time fraction t of a move, how far along the horizontal path (0..1), the height
 * change from the start in cells (+ up), and the pose to show. Pure, top-level.
 * <ul>
 *   <li>{@link #CLIMB} onto the hull (k cells up). CREW-P1c (two stages, k &ge; 2): a foot up on the track / fender (1 cell up,
 *       12% nearer), hands up on the grab rails (k - 0.6, 15% nearer), pull up leaning in (full height, 45% nearer), a knee on
 *       the roof (cell centre), stand. k &lt; 2: hands up, pull up, knee, stand.</li>
 *   <li>{@link #HATCH_DOWN} (k cells): a hand up on the hatch (it opens at {@link #hatchOpenAt}), sit on the rim with the legs in
 *       (0.55 down), slide down holding on, reach up and pull the hatch shut (CREW-P1c).</li>
 *   <li>{@link #HATCH_UP} (k cells): a hand up pushing the hatch open ({@link #hatchOpenAt}), head and shoulders out (k - 1.0),
 *       sit on the rim (k - 0.45), a knee up, stand.</li>
 *   <li>{@link #JUMP_DOWN} (k cells): crouch at the edge, jump out, land crouching.</li>
 *   <li>{@link #SLIDE}: level, crouched (out of a seat under a 1-high roof, off a hatch left open).</li>
 * </ul>
 */
public final class CrewMoves {
    private CrewMoves() {}

    public static final int CLIMB = 0, HATCH_DOWN = 1, HATCH_UP = 2, JUMP_DOWN = 3, SLIDE = 4;
    /** Poses (synced to the client as one byte). */
    public static final byte P_NONE = 0, P_REACH = 1, P_PULL = 2, P_KNEEL = 3, P_RIM_SIT = 4, P_RIM_PUSH = 5, P_JUMP = 6,
            P_ATTENTION = 7, P_HATCH = 8, P_STEP = 9, P_SALUTE = 10;

    /** Ticks a move takes for k cells of height. */
    public static int ticks(int move, int k) {
        k = Math.max(1, Math.abs(k));
        switch (move) {
            case CLIMB: return (k >= 2 ? 12 : 8) + 5 * k;
            case HATCH_DOWN: return 14 + 5 * k;
            case HATCH_UP: return 12 + 5 * k;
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
            case CLIMB:
                if (k >= 2) return new double[][]{{0, 0, 0, P_STEP}, {0.25, 0.12, 1, P_STEP}, {0.42, 0.15, k - 0.6, P_REACH},
                        {0.7, 0.45, k, P_PULL}, {0.85, 0.7, k, P_KNEEL}, {1, 1, k, P_KNEEL}};
                return new double[][]{{0, 0, 0, P_REACH}, {0.35, 0.15, 0.5 * k, P_REACH}, {0.7, 0.35, k, P_PULL}, {0.85, 0.7, k, P_KNEEL}, {1, 1, k, P_KNEEL}};
            case HATCH_DOWN: return new double[][]{{0, 0, 0, P_HATCH}, {0.2, 0, 0, P_HATCH}, {0.45, 0, -0.55, P_RIM_SIT}, {0.82, 0, -k, P_REACH}, {1, 0, -k, P_HATCH}};
            case HATCH_UP: return new double[][]{{0, 0, 0, P_HATCH}, {0.12, 0, 0, P_HATCH}, {0.35, 0, k - 1.0, P_RIM_PUSH}, {0.65, 0, k - 0.45, P_RIM_SIT}, {0.85, 0, k, P_KNEEL}, {1, 0, k, P_KNEEL}};
            case JUMP_DOWN: return new double[][]{{0, 0, 0, P_KNEEL}, {0.25, 0.05, 0, P_KNEEL}, {0.45, 0.35, 0.3, P_JUMP}, {0.9, 0.95, -k, P_JUMP}, {1, 1, -k, P_KNEEL}};
            default: return new double[][]{{0, 0, 0, P_KNEEL}, {1, 1, 0, P_KNEEL}};
        }
    }

    /**
     * CREW-P1c: the time fraction at which a hatch move opens its hatch - 40% into the first "hand on the hatch" section, i.e.
     * once the hand is up (not a cell ahead); -1 for moves that open nothing themselves.
     */
    public static double hatchOpenAt(int move) {
        if (move != HATCH_DOWN && move != HATCH_UP) return -1;
        double[][] f = keys(move, 1);
        for (int i = 1; i < f.length; i++) if (f[i][3] == P_HATCH) return 0.4 * f[i][0];
        return 0;
    }
}
