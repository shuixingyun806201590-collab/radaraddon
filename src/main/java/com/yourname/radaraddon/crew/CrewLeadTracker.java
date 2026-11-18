package com.yourname.radaraddon.crew;

/**
 * SCOPE-M1 (card 3.3, review H4): the M1 sight's tracking memory - the last {@link #WINDOW} ticks of the world line of sight and
 * of the hull's own world velocity at the sight point. At a good lase the target's world velocity across the line of sight is
 * estimated as {@code (least-squares rate of the sight direction) × range + the hull's own velocity across the line of sight}:
 * the tracking rate measures the target relative to the hull, and the solver takes the gun's own velocity separately
 * ({@code GroundGunnery.solve}: gunVel = pointVelocity), so the hull's own part is added back (else counted twice). The window
 * (1 s) is GHPC's Leopard 2 value (M1's is not published; M60A3 1.5 s) - card 3.3. Fewer than {@link #MIN_SAMPLES} samples,
 * or a gap in the ticks: no lead (never extrapolated). Pure (no Minecraft). Top-level.
 */
public final class CrewLeadTracker {
    /** Ticks kept (1 s). */
    public static final int WINDOW = 20;
    /** Fewest samples a rate is fitted from. */
    public static final int MIN_SAMPLES = 8;

    private final long[] tick = new long[WINDOW];
    private final double[][] dir = new double[WINDOW][3];
    private final double[][] own = new double[WINDOW][3];
    private int n, head;

    /** One tick: the unit world line of sight and the hull's world velocity at the sight point (m/s; null = still). */
    public void add(long now, double[] sightDir, double[] ownVelMps) {
        if (sightDir == null) return;
        if (n > 0 && now <= tick[(head + WINDOW - 1) % WINDOW]) return;              // one sample a tick, in order
        if (n > 0 && now - tick[(head + WINDOW - 1) % WINDOW] > 2) clear();         // a gap: start over
        tick[head] = now;
        dir[head] = sightDir.clone();
        own[head] = ownVelMps == null ? new double[3] : ownVelMps.clone();
        head = (head + 1) % WINDOW;
        if (n < WINDOW) n++;
    }

    public void clear() {
        n = 0;
        head = 0;
    }

    public int samples() {
        return n;
    }

    /**
     * The estimated target world velocity across the current line of sight (m/s) for a lase at {@code rangeM}; a zero vector
     * when there are too few samples or the range is not positive.
     */
    public double[] leadVelocity(double rangeM) {
        if (n < MIN_SAMPLES || !(rangeM > 0)) return new double[3];
        int start = (head + WINDOW - n) % WINDOW;
        long t0 = tick[start];
        double st = 0, stt = 0;
        double[] sd = new double[3], std = new double[3];
        for (int k = 0; k < n; k++) {
            int i = (start + k) % WINDOW;
            double t = (tick[i] - t0) / 20.0;
            st += t;
            stt += t * t;
            for (int c = 0; c < 3; c++) {
                sd[c] += dir[i][c];
                std[c] += t * dir[i][c];
            }
        }
        double den = n * stt - st * st;
        if (Math.abs(den) < 1e-12) return new double[3];
        double[] rate = new double[3];
        for (int c = 0; c < 3; c++) rate[c] = (n * std[c] - st * sd[c]) / den;          // d(dir)/dt, 1/s
        int lastI = (head + WINDOW - 1) % WINDOW;
        double[] d = dir[lastI], o = own[lastI];
        double[] v = new double[3];
        for (int c = 0; c < 3; c++) v[c] = rate[c] * rangeM + o[c];
        // only the part across the line of sight (the range rate is not measured)
        double along = v[0] * d[0] + v[1] * d[1] + v[2] * d[2];
        for (int c = 0; c < 3; c++) v[c] -= along * d[c];
        return v;
    }
}
