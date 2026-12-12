package com.yourname.radaraddon.client;

/**
 * Recent flight path of one supersonic-capable body and where its Mach cone meets a listener. Pure maths (no game
 * types); top-level class (client tick path).
 *
 * A sonic boom is not an event at the moment a body passes Mach 1: while supersonic it drags a shock cone, and a
 * listener hears it once, when the cone sweeps over them. Disturbances emitted at time te from A(te) reach the listener
 * P at a(te) = te + |P - A(te)| / c. Where a(te) has a minimum, sound from neighbouring emission times piles up and
 * arrives together: that is the shock (there the body's speed toward P equals c, i.e. P lies on the Mach cone). Only
 * minima inside a supersonic stretch count; a subsonic body has no minimum (its sound arrives in order).
 *
 * Craft audio follows a confirmed vapour draw. Path-based shocks are independent for other sources.
 * "Supersonic" at a sample is the
 * path speed over the WINDOW samples either side: client positions of fast bodies arrive with packet jitter (a missed update
 * reads as a stop, the next as double speed), and one slow sample used to void the whole stretch.
 */
public final class SonicBoomTrack {
    /** 20 s of samples at 20 Hz: listeners up to ~6.8 km from the path still get their boom. */
    static final int CAP = 400;
    /** A minimum must be the lowest arrival time over this many samples either side (position noise makes tiny dips). */
    static final int WINDOW = 3;
    /** One boom per pass: emission times closer than this to the last one heard are the same shock. */
    static final double SAME_SHOCK_S = 1.5;
    /** A minimum is only confirmed WINDOW samples later; a listener right on the path has already been reached by
     *  then. Arrivals up to this much before the check still play (late by at most that). */
    static final double LATE_S = 0.25;
    /** speed() is the median of this many step speeds (0.25 s at 20 Hz). */
    static final int SPEED_SAMPLES = 5;
    /** Vapour-onset booms of one body: at most one per this many seconds (the cloud flickers at the edge of its band). */
    static final double BARRIER_GAP_S = 6;
    /** A vapour-onset boom is heard after distance / c, at most this late (it belongs with the cloud the player sees). */
    static final double MAX_BARRIER_DELAY_S = 3;
    /** Cone booms of the same body arriving within this long after a vapour-onset boom are the same pass. */
    static final double QUIET_S = 20;
    /** Mach used for the loudness of a vapour-onset boom (the cloud shows just below Mach 1, where the rule gives zero). */
    public static final double BARRIER_MACH = 1.2;

    private final double[] t = new double[CAP], x = new double[CAP], y = new double[CAP], z = new double[CAP], v = new double[CAP];
    private int head, count;
    // Present only for VS ships. Keep the speed at emission even after the ship slows down.
    private double[] measured;
    private double[] arrivals;
    private final double[] speedWindow = new double[SPEED_SAMPLES];
    /** Emission time of the last boom this listener heard from this body. */
    double lastBoomEmit = Double.NEGATIVE_INFINITY;
    /** Body length in metres (blocks): bigger bodies make louder, longer N-waves. */
    public double length = 10;
    long seen;
    /** Cone booms arriving before this (seconds) are skipped: a vapour-onset boom of the same pass was just heard. */
    double quietUntil = Double.NEGATIVE_INFINITY;
    private boolean cloud, passPlayed;
    private int slowTicks;
    private double previousTick = Double.NEGATIVE_INFINITY;
    private double lastBarrier = Double.NEGATIVE_INFINITY;

    /** Appends a sample; speed comes from the previous sample (m/s). Samples must be in time order. */
    public void add(double time, double px, double py, double pz) {
        add(time, px, py, pz, Double.NaN);
    }

    /** VS velocity is in blocks per second and remains valid between position snapshots. */
    public void add(double time, double px, double py, double pz, double physicsSpeed) {
        double speed = 0;
        if (count > 0) {
            int p = index(count - 1);
            double dt = time - t[p];
            if (dt <= 1e-4) return;
            double dx = px - x[p], dy = py - y[p], dz = pz - z[p];
            speed = Math.sqrt(dx * dx + dy * dy + dz * dz) / dt;
            if (count == 1 && (measured == null || !Double.isFinite(measured[p]))) v[p] = speed;
        }
        int i = index(count);
        if (Double.isFinite(physicsSpeed)) {
            if (measured == null) {
                measured = new double[CAP];
                java.util.Arrays.fill(measured, Double.NaN);
            }
            speed = physicsSpeed;
        }
        if (measured != null) measured[i] = physicsSpeed;
        if (count == CAP) head = (head + 1) % CAP; else count++;
        t[i] = time; x[i] = px; y[i] = py; z[i] = pz; v[i] = speed;
    }

    public int size() { return count; }

    /** Any sample faster than c in the buffer (only then can a shock still be on its way to someone). */
    public boolean supersonicWithin(double c) {
        for (int k = 0; k < count; k++) if (v[index(k)] > c) return true;
        return false;
    }

    /** Position of the sample before the latest into out[0..2]; false with fewer than two samples. */
    public boolean previous(double[] out) {
        if (count < 2) return false;
        int i = index(count - 2);
        out[0] = x[i]; out[1] = y[i]; out[2] = z[i];
        return true;
    }

    /**
     * Recent speed, m/s: the median of the last SPEED_SAMPLES step speeds. A missed position update reads as one stop and one
     * double step; the median rides through it, so the vapour cloud does not flicker.
     */
    public double speed() {
        int n = Math.min(count, SPEED_SAMPLES);
        if (n == 0) return 0;
        int newest = index(count - 1);
        if (measured != null && Double.isFinite(measured[newest])) return measured[newest];
        double[] w = speedWindow;
        for (int k = 0; k < n; k++) w[k] = v[index(count - 1 - k)];
        java.util.Arrays.sort(w, 0, n);
        return n % 2 == 1 ? w[n / 2] : (w[n / 2 - 1] + w[n / 2]) / 2;
    }

    private int index(int k) { return (head + k) % CAP; }

    /**
     * A shock that reaches listener (px, py, pz) in (from, to] (seconds, same clock as the samples), with c the speed of
     * sound. Returns {emitTime, arriveTime, mach, distance, ax, ay, az} for the emission point, or null. Marks it heard.
     */
    public double[] boom(double px, double py, double pz, double from, double to, double c) {
        if (count < 2 * WINDOW + 1) return null;
        if (arrivals == null) arrivals = new double[CAP];
        double[] a = arrivals;
        for (int k = 0; k < count; k++) {
            int i = index(k);
            double dx = px - x[i], dy = py - y[i], dz = pz - z[i];
            a[k] = t[i] + Math.sqrt(dx * dx + dy * dy + dz * dz) / c;
        }
        double[] best = null;
        for (int k = WINDOW; k < count - WINDOW; k++) {
            int i = index(k);
            if (a[k] <= from - LATE_S || a[k] > to || a[k] < quietUntil || t[i] <= lastBoomEmit + SAME_SHOCK_S) continue;
            double speed = measured != null && Double.isFinite(measured[i]) ? measured[i] : pathSpeed(k);
            if (!(speed > c)) continue;
            boolean min = true;
            for (int j = k - WINDOW; j <= k + WINDOW && min; j++) if (j != k && a[j] < a[k]) min = false;
            if (!min) continue;
            double dx = px - x[i], dy = py - y[i], dz = pz - z[i];
            best = new double[]{t[i], a[k], speed / c, Math.sqrt(dx * dx + dy * dy + dz * dz), x[i], y[i], z[i]};
            break;
        }
        if (best != null) lastBoomEmit = best[0];
        return best;
    }

    /** Speed over the WINDOW samples either side of sample k (straight-line path / time), m/s. */
    private double pathSpeed(int k) {
        int lo = index(k - WINDOW), hi = index(k + WINDOW);
        double dt = t[hi] - t[lo];
        if (!(dt > 1e-4)) return 0;
        double dx = x[hi] - x[lo], dy = y[hi] - y[lo], dz = z[hi] - z[lo];
        return Math.sqrt(dx * dx + dy * dy + dz * dz) / dt;
    }

    /** One audible onset per craft pass. Missing frames and cloud flicker never rearm the pass. */
    public boolean barrier(double now, boolean showing, double mach) {
        if (now - previousTick > 0.075) slowTicks = 0;
        previousTick = now;
        if (!showing && mach >= 0 && mach < 0.97) {
            if (slowTicks < 20) slowTicks++;
            if (slowTicks == 20) passPlayed = false;
        } else slowTicks = 0;
        boolean onset = showing && !cloud && !passPlayed && now - lastBarrier >= BARRIER_GAP_S;
        cloud = showing;
        if (onset) {
            lastBarrier = now;
            passPlayed = true;
        }
        return onset;
    }

    /** When a vapour-onset boom from {@code distance} away is heard, seconds after the onset. */
    public static double barrierDelay(double distance, double c) {
        return Math.max(0, Math.min(MAX_BARRIER_DELAY_S, distance / c));
    }

    /**
     * Relative loudness of the boom (1 ~ a 15 m fighter at Mach 1.4 passing 100 m away). Peak overpressure of an N-wave
     * scales as (M^2 - 1)^(1/8) * L^(3/4) * r^(-3/4) (Whitham / Carlson far-field rule).
     */
    public static double loudness(double mach, double length, double distance) {
        if (mach <= 1) return 0;
        double ref = Math.pow(1.4 * 1.4 - 1, 0.125) * Math.pow(15, 0.75) * Math.pow(100, -0.75);
        return Math.pow(mach * mach - 1, 0.125) * Math.pow(Math.max(1, length), 0.75) * Math.pow(Math.max(5, distance), -0.75) / ref;
    }

    /**
     * Vapour cone strength 0..1, only once the body is at or past the game-scale Mach 1 (user 10-30: boom and cloud from 100 m/s):
     * Mach 1.00-1.06, strongest at 1.03, thicker in humid air and thinner high up.
     */
    public static double vapour(double mach, double humidity, double heightAboveSea) {
        double band = 1 - Math.abs(mach - 1.03) / 0.03;
        if (band <= 0) return 0;
        double air = Math.exp(-Math.max(0, heightAboveSea) / 2000);
        return Math.max(0, Math.min(1, band * humidity * air));
    }
}
