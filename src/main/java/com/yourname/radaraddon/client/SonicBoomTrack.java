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

    private final double[] t = new double[CAP], x = new double[CAP], y = new double[CAP], z = new double[CAP], v = new double[CAP];
    private int head, count;
    /** Emission time of the last boom this listener heard from this body. */
    double lastBoomEmit = Double.NEGATIVE_INFINITY;
    /** Body length in metres (blocks): bigger bodies make louder, longer N-waves. */
    public double length = 10;
    long seen;

    /** Appends a sample; speed comes from the previous sample (m/s). Samples must be in time order. */
    public void add(double time, double px, double py, double pz) {
        double speed = 0;
        if (count > 0) {
            int p = index(count - 1);
            double dt = time - t[p];
            if (dt <= 1e-4) return;
            double dx = px - x[p], dy = py - y[p], dz = pz - z[p];
            speed = Math.sqrt(dx * dx + dy * dy + dz * dz) / dt;
            if (count == 1) v[p] = speed;
        }
        int i = index(count);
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

    /** Latest speed, m/s. */
    public double speed() { return count == 0 ? 0 : v[index(count - 1)]; }

    private int index(int k) { return (head + k) % CAP; }

    /**
     * A shock that reaches listener (px, py, pz) in (from, to] (seconds, same clock as the samples), with c the speed of
     * sound. Returns {emitTime, arriveTime, mach, distance, ax, ay, az} for the emission point, or null. Marks it heard.
     */
    public double[] boom(double px, double py, double pz, double from, double to, double c) {
        if (count < 2 * WINDOW + 1) return null;
        double[] a = new double[count];
        for (int k = 0; k < count; k++) {
            int i = index(k);
            double dx = px - x[i], dy = py - y[i], dz = pz - z[i];
            a[k] = t[i] + Math.sqrt(dx * dx + dy * dy + dz * dz) / c;
        }
        double[] best = null;
        for (int k = WINDOW; k < count - WINDOW; k++) {
            int i = index(k);
            if (v[i] <= c || a[k] <= from - LATE_S || a[k] > to || t[i] <= lastBoomEmit + SAME_SHOCK_S) continue;
            boolean min = true, supersonic = true;
            for (int j = k - WINDOW; j <= k + WINDOW && min; j++) {
                if (j == k) continue;
                if (a[j] < a[k]) min = false;
                if (v[index(j)] <= c) supersonic = false;
            }
            if (!min || !supersonic) continue;
            double dx = px - x[i], dy = py - y[i], dz = pz - z[i];
            best = new double[]{t[i], a[k], v[i] / c, Math.sqrt(dx * dx + dy * dy + dz * dz), x[i], y[i], z[i]};
            break;
        }
        if (best != null) lastBoomEmit = best[0];
        return best;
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

    /** Gap between the two cracks of the N-wave (head and tail shock), ticks: grows with body length. */
    public static int crackGapTicks(double length) {
        return (int) Math.max(2, Math.min(6, Math.round(length / 8)));
    }

    /**
     * Transonic vapour cone strength 0..1: condensation in the low-pressure region shows only near Mach 1
     * (about 0.93-1.05), strongest just below it, thicker in humid air and thinner high up.
     */
    public static double vapour(double mach, double humidity, double heightAboveSea) {
        double band = 1 - Math.abs(mach - 0.99) / 0.06;
        if (band <= 0) return 0;
        double air = Math.exp(-Math.max(0, heightAboveSea) / 2000);
        return Math.max(0, Math.min(1, band * humidity * air));
    }
}
