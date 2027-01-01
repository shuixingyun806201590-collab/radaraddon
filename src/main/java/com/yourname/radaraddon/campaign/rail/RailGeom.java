package com.yourname.radaraddon.campaign.rail;

/**
 * RAIL-1 (user 11-03 "路你再补一个路 是铁路 ... 铁轨是机械动力的附属mod的气鸣铁道的轨道"): the geometry of Create's train track as
 * a railway builder uses it (see the tech card TK-011, read from Create 0.5.1.j). Headings are the eight compass directions; a run of
 * straight track is one block per block (XO, ZO, or a diagonal PD / ND block on every block of the diagonal); a bend is one 45 degree
 * Bezier curve between two track blocks marked {@code turn=true}; a change of level on a straight is a flat-ended Bezier on the same
 * line. Blocks between the two ends of a curve are left alone (Create lays its invisible fake track there itself).
 * <p>
 * Top-level class (project rule: data types the server tick path uses are top-level).
 */
public final class RailGeom {
    private RailGeom() {}

    /** Heading steps: 0 E, 1 SE, 2 S, 3 SW, 4 W, 5 NW, 6 N, 7 NE (x east, z south). */
    public static final int[] DX = {1, 1, 0, -1, -1, -1, 0, 1}, DZ = {0, 1, 1, 1, 0, -1, -1, -1};

    public static boolean diagonal(int h) {
        return (h & 1) == 1;
    }

    /** RAIL-2: the heading (0..7) of a direction (dx, dz), each -1, 0 or 1 (not both 0). */
    public static int heading(int dx, int dz) {
        for (int h = 0; h < 8; h++) if (DX[h] == Integer.signum(dx) && DZ[h] == Integer.signum(dz)) return h;
        throw new IllegalArgumentException("no heading " + dx + "," + dz);
    }

    /** Create's TrackShape name (lower case, as in the block state) for a straight block along heading h. */
    public static String shape(int h) {
        h &= 7;
        if (h == 0 || h == 4) return "xo";
        if (h == 2 || h == 6) return "zo";
        return h == 1 || h == 5 ? "pd" : "nd";
    }

    /** Distance travelled per block along heading h. */
    public static double stepLength(int h) {
        return diagonal(h) ? Math.sqrt(2) : 1;
    }

    /**
     * The canonical bend, heading E into SE: its first end A at block (0, 0) (the last block of the east run), the other end B at
     * {@link #BEND_B} (the first block of the south-east run). The curve starts on A's east face, (0.5, 0) from A's middle, and meets
     * B at its north-west corner; the two tangents meet {@code BEND_D} past A's face and {@code BEND_T}·sqrt 2 before B's corner, so
     * the arms are nearly equal and every point lands on Create's block grid (TrackPlacement's own 45 degree bends are the same
     * shape, scaled down). Radius about 18.
     */
    public static final double BEND_T = 5.5, BEND_D = 7.5;
    public static final int[] BEND_B = {(int) Math.round(1 + BEND_D + BEND_T), (int) Math.round(0.5 + BEND_T)};   // (14, 6): B's corner

    /** A bend: its far end block, heading after it, and the Bezier's data (world coordinates, y at the track's level). */
    public static final class Bend {
        public final int bx, bz, hOut;
        /** Curve start points (x, z) and unit axes (pointing from each end into the curve). */
        public final double s1x, s1z, s2x, s2z, a1x, a1z, a2x, a2z;

        Bend(int bx, int bz, int hOut, double s1x, double s1z, double s2x, double s2z, double a1x, double a1z, double a2x, double a2z) {
            this.bx = bx; this.bz = bz; this.hOut = hOut;
            this.s1x = s1x; this.s1z = s1z; this.s2x = s2x; this.s2z = s2z; this.a1x = a1x; this.a1z = a1z; this.a2x = a2x; this.a2z = a2z;
        }
    }

    /** Applies element (rot, flip) of the square's symmetry group to a vector: flip z first, then rotate by rot quarter turns clockwise. */
    private static double[] map(double x, double z, int rot, boolean flip) {
        if (flip) z = -z;
        for (int k = 0; k < (rot & 3); k++) { double t = x; x = -z; z = t; }   // (1,0) -> (0,1): east to south
        return new double[]{x, z};
    }

    private static int mapHeading(int h, int rot, boolean flip) {
        if (flip) h = (8 - h) & 7;
        return (h + 2 * rot) & 7;
    }

    /**
     * The bend from the track block (ax, az) (the last block heading {@code hIn}) turning one step ({@code turn} +1 clockwise, -1
     * counter-clockwise) to heading hIn + turn. Cardinal into diagonal is the canonical bend mapped by a rotation (and a reflection
     * for a left turn); diagonal into cardinal is a canonical bend run backwards.
     */
    public static Bend bend(int ax, int az, int hIn, int turn) {
        int hOut = (hIn + turn) & 7;
        // canonical forward: in 0, out 1, A at the origin; backward: in 5, out 4, starting at B
        for (int rot = 0; rot < 4; rot++)
            for (int f = 0; f < 2; f++) {
                boolean flip = f == 1;
                if (!diagonal(hIn) && mapHeading(0, rot, flip) == hIn && mapHeading(1, rot, flip) == hOut) {
                    double[] b = map(BEND_B[0], BEND_B[1], rot, flip);
                    double[] s1 = map(0.5, 0, rot, flip), s2 = map(BEND_B[0] - 0.5, BEND_B[1] - 0.5, rot, flip);
                    double[] a1 = map(1, 0, rot, flip), a2 = map(-Math.sqrt(0.5), -Math.sqrt(0.5), rot, flip);
                    return new Bend(ax + (int) Math.round(b[0]), az + (int) Math.round(b[1]), hOut,
                            ax + 0.5 + s1[0], az + 0.5 + s1[1], ax + 0.5 + s2[0], az + 0.5 + s2[1], a1[0], a1[1], a2[0], a2[1]);
                }
                if (diagonal(hIn) && mapHeading(5, rot, flip) == hIn && mapHeading(4, rot, flip) == hOut) {
                    // we stand on B (canonical B at the origin); A lies at -BEND_B
                    double[] b = map(-BEND_B[0], -BEND_B[1], rot, flip);
                    double[] s1 = map(-0.5, -0.5, rot, flip), s2 = map(-BEND_B[0] + 0.5, -BEND_B[1], rot, flip);
                    double[] a1 = map(-Math.sqrt(0.5), -Math.sqrt(0.5), rot, flip), a2 = map(1, 0, rot, flip);
                    return new Bend(ax + (int) Math.round(b[0]), az + (int) Math.round(b[1]), hOut,
                            ax + 0.5 + s1[0], az + 0.5 + s1[1], ax + 0.5 + s2[0], az + 0.5 + s2[1], a1[0], a1[1], a2[0], a2[1]);
                }
            }
        throw new IllegalArgumentException("no bend from " + hIn + " turning " + turn);
    }

    /**
     * CITY-28: an S-curve (Create's own, TrackPlacement's parallel ends) from the straight block (ax, az) heading h (a compass
     * heading) to the block {@code len} on and {@code off} across (to the right of h), heading h again: level, its two ends'
     * faces joined by a Bezier with both axes along h. Create takes it from a player when len is at least twice off.
     */
    public static Bend shift(int ax, int az, int h, int len, int off) {
        if (diagonal(h)) throw new IllegalArgumentException("an S-curve on a compass heading only, not " + h);
        int dx = DX[h], dz = DZ[h], bx = ax + dx * len - dz * off, bz = az + dz * len + dx * off;
        return new Bend(bx, bz, h, ax + 0.5 + dx * 0.5, az + 0.5 + dz * 0.5, bx + 0.5 - dx * 0.5, bz + 0.5 - dz * 0.5, dx, dz, -dx, -dz);
    }

    /** Connect two surveyed track blocks. The second port always faces into the curve. */
    public static Bend link(int ax, int az, int from, int bx, int bz, int to) {
        int dx = bx - ax, dz = bz - az;
        if (from == to && !diagonal(from))
            return shift(ax, az, from, dx * DX[from] + dz * DZ[from], dz * DX[from] - dx * DZ[from]);
        int turn = ((to - from + 4) & 7) - 4;
        if (Math.abs(turn) == 1) {
            Bend regular = bend(ax, az, from, turn);
            if (regular.bx == bx && regular.bz == bz) return regular;
        }
        return new Bend(bx, bz, to, ax + .5 + .5 * DX[from], az + .5 + .5 * DZ[from],
                bx + .5 - .5 * DX[to], bz + .5 - .5 * DZ[to], DX[from] / stepLength(from),
                DZ[from] / stepLength(from), -DX[to] / stepLength(to), -DZ[to] / stepLength(to));
    }

    // ---- Create's Bezier (BezierConnection.resolve / determineHandles, VecHelper.bezier)

    /**
     * Handle length of a curve from start s1 (axis a1) to s2 (axis a2), as BezierConnection.determineHandles: a turn by angle
     * {@code ang} gets radius·4/3·tan(ang/4) (radius: distance from s2 to where the two perpendiculars meet); a straight curve (a
     * slope) a third of the distance between the ends.
     */
    public static double handle(double s1x, double s1y, double s1z, double s2x, double s2y, double s2z, double a1x, double a1z, double a2x, double a2z) {
        double ang = Math.abs(Math.atan2(-a2x, -a2z) - Math.atan2(a1x, a1z));
        ang = (ang + 2 * Math.PI) % (2 * Math.PI);
        if (2 * Math.PI - ang < ang) ang = 2 * Math.PI - ang;
        if (Math.abs(ang) < 1e-6) {
            // Parallel axes have a separate handle rule for wide shifts in BezierConnection.
            double dx = s2x - s1x, dz = s2z - s1z;
            double run = Math.abs(dx * a1x + dz * a1z), off = Math.abs(dz * a1x - dx * a1z);
            double longer = Math.max(run, off), shorter = Math.min(run, off);
            if (shorter > 1.2 && longer > shorter && longer < 3 * shorter) return longer - shorter;
            return Math.sqrt((s2x - s1x) * (s2x - s1x) + (s2y - s1y) * (s2y - s1y) + (s2z - s1z) * (s2z - s1z)) / 3;
        }
        // perpendiculars (axis x up): cross(a, up) = (-a.z, 0, a.x)
        double c1x = -a1z, c1z = a1x, c2x = -a2z, c2z = a2x;
        // s1 + c1 t = s2 + c2 u
        double det = c1x * (-c2z) - c1z * (-c2x);
        if (Math.abs(det) < 1e-9) return Math.hypot(s2x - s1x, s2z - s1z) / 3;
        double rx = s2x - s1x, rz = s2z - s1z;
        double u = (c1x * rz - c1z * rx) / det;
        double r = Math.abs(u);
        double n = 2 * Math.PI / ang;
        double h = r * 4.0 / 3.0 * Math.tan(Math.PI / (2 * n));
        return Math.abs(h) < 1e-9 ? 1 : h;
    }

    /** A point of the cubic from p1 (control q1) to p2 (control q2) at t. */
    public static double cubic(double p1, double q1, double q2, double p2, double t) {
        double m = 1 - t;
        return m * m * m * p1 + 3 * m * m * t * q1 + 3 * m * t * t * q2 + t * t * t * p2;
    }

    /**
     * Points along a curve every ~{@code step} blocks of its length: {x, y, z} triples (y at the track block's level, fractional on a
     * slope). Ends included.
     */
    public static double[][] sample(double s1x, double s1y, double s1z, double s2x, double s2y, double s2z, double a1x, double a1z, double a2x, double a2z, double step) {
        double h = handle(s1x, s1y, s1z, s2x, s2y, s2z, a1x, a1z, a2x, a2z);
        double q1x = s1x + a1x * h, q1z = s1z + a1z * h, q2x = s2x + a2x * h, q2z = s2z + a2z * h;
        double len = 0, px = s1x, py = s1y, pz = s1z;
        for (int i = 1; i <= 16; i++) {
            double t = i / 16.0, x = cubic(s1x, q1x, q2x, s2x, t), y = cubic(s1y, s1y, s2y, s2y, t), z = cubic(s1z, q1z, q2z, s2z, t);
            len += Math.sqrt((x - px) * (x - px) + (y - py) * (y - py) + (z - pz) * (z - pz));
            px = x; py = y; pz = z;
        }
        int n = Math.max(2, (int) Math.ceil(len / step));
        double[][] out = new double[n + 1][];
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n;
            out[i] = new double[]{cubic(s1x, q1x, q2x, s2x, t), cubic(s1y, s1y, s2y, s2y, t), cubic(s1z, q1z, q2z, s2z, t)};
        }
        return out;
    }
}
