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
            P_ATTENTION = 7, P_HATCH = 8, P_STEP = 9, P_SALUTE = 10,
            /** P1c (user 11-17 "too few key frames, stiff"): one hand up first, crouched, hanging by the hands, standing up, landing. */
            P_REACH_R = 11, P_CROUCH = 12, P_HANG = 13, P_RISE = 14, P_LAND = 15;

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

    /**
     * {horizontal fraction 0..1, height change in cells (+ up), pose}. k = cells of height (positive). P1c: the body follows a
     * smooth curve through the key frames (Catmull-Rom: no stop at each key, which made the moves look jerky); a section whose
     * two keys hold the same value stays exactly there (no drift while the hand opens a hatch).
     */
    public static double[] frame(int move, double t, int k) {
        t = t < 0 ? 0 : (t > 1 ? 1 : t);
        double[][] f = keys(move, Math.max(0, k));
        for (int i = 1; i < f.length; i++) {
            if (t <= f[i][0] || i == f.length - 1) {
                double[] a = f[i - 1], b = f[i];
                double[] p0 = i >= 2 ? f[i - 2] : a, p3 = i + 1 < f.length ? f[i + 1] : b;
                double u = b[0] > a[0] ? (t - a[0]) / (b[0] - a[0]) : 1;
                u = u < 0 ? 0 : (u > 1 ? 1 : u);
                return new double[]{curve(p0[1], a[1], b[1], p3[1], u), curve(p0[2], a[2], b[2], p3[2], u), b[3]};
            }
        }
        return new double[]{1, 0, P_NONE};
    }

    /** Catmull-Rom between p1 and p2; a hold (p1 == p2) stays put. */
    static double curve(double p0, double p1, double p2, double p3, double u) {
        if (p1 == p2) return p1;
        return 0.5 * (2 * p1 + (p2 - p0) * u + (2 * p0 - 5 * p1 + 4 * p2 - p3) * u * u + (3 * p1 - p0 - 3 * p2 + p3) * u * u * u);
    }

    static double[][] keys(int move, int k) {
        switch (move) {
            case CLIMB:
                // foot up on the track, stand on it, right hand up, both hands, pull, knee over the edge, kneel, stand up
                if (k >= 2) return new double[][]{{0, 0, 0, P_STEP}, {0.12, 0.05, 0.4, P_STEP}, {0.25, 0.12, 1, P_STEP},
                        {0.33, 0.13, 1.25, P_REACH_R}, {0.42, 0.15, k - 0.6, P_REACH}, {0.56, 0.28, k - 0.2, P_PULL},
                        {0.7, 0.45, k, P_PULL}, {0.78, 0.58, k, P_KNEEL}, {0.85, 0.7, k, P_KNEEL}, {1, 1, k, P_RISE}};
                return new double[][]{{0, 0, 0, P_REACH_R}, {0.15, 0.05, 0.15 * k, P_REACH}, {0.35, 0.15, 0.5 * k, P_REACH},
                        {0.7, 0.35, k, P_PULL}, {0.85, 0.7, k, P_KNEEL}, {1, 1, k, P_RISE}};
            // hand up on the hatch, crouch at the rim, sit legs in, lower by the hands, hang, land crouched, reach up to shut it
            case HATCH_DOWN: return new double[][]{{0, 0, 0, P_HATCH}, {0.2, 0, 0, P_HATCH}, {0.3, 0, -0.1, P_CROUCH},
                    {0.45, 0, -0.55, P_RIM_SIT}, {0.58, 0, -0.95, P_HANG}, {0.72, 0, -Math.max(1.0, k - 0.3), P_HANG},
                    {0.82, 0, -k, P_LAND}, {0.9, 0, -k, P_CROUCH}, {1, 0, -k, P_HATCH}};
            // push the hatch open, up by the hands, elbows on the rim, sit on it, knee up, stand
            case HATCH_UP: return new double[][]{{0, 0, 0, P_HATCH}, {0.12, 0, 0, P_HATCH}, {0.23, 0, (k - 1.0) * 0.45, P_HANG},
                    {0.35, 0, k - 1.0, P_RIM_PUSH}, {0.5, 0, k - 0.7, P_RIM_PUSH}, {0.65, 0, k - 0.45, P_RIM_SIT},
                    {0.76, 0, k - 0.15, P_KNEEL}, {0.85, 0, k, P_KNEEL}, {1, 0, k, P_RISE}};
            // crouch at the edge, spring, up and out, fall, land deep, come up
            case JUMP_DOWN: return new double[][]{{0, 0, 0, P_CROUCH}, {0.25, 0.05, 0, P_CROUCH}, {0.35, 0.15, 0.2, P_JUMP},
                    {0.45, 0.35, 0.3, P_JUMP}, {0.65, 0.65, -0.35 * k, P_JUMP}, {0.9, 0.95, -k, P_LAND}, {1, 1, -k, P_KNEEL}};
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
