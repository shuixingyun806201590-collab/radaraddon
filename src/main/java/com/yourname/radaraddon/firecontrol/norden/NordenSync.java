package com.yourname.radaraddon.firecontrol.norden;

/**
 * Norden "synchronous" solution (NB-1): ground speed and drift from the line of sight held on a fixed ground point. With the
 * height h of the sight over the target plane and the stabilised (world-frame) line of sight u, the target lies
 * d = h * (u.x, u.z) / -u.y away horizontally; the target does not move, so the aircraft's ground velocity is -dd/dt
 * (the classic V = h * dθ/dt / sin²θ along the depression angle θ, plus the azimuth rate across). d is fitted by least squares over
 * the last {@link #WINDOW} samples, so the operator's small trims average out; a trim held as a rate becomes the new rate, as the
 * Norden's rate knob. Climb rate comes from h the same way. Units: blocks, ticks. Pure maths; top-level class.
 */
public final class NordenSync {
    /** Samples fitted (ticks); 30 = 1.5 s. */
    public static final int WINDOW = 30;
    /** Samples needed before a rate is reported. */
    public static final int MIN_SAMPLES = 10;
    /** Lines of sight shallower than this (sin of depression) are not used: d blows up near the horizon. */
    public static final double MIN_DEPRESSION_SIN = 0.03;

    private final double[] t = new double[WINDOW], dx = new double[WINDOW], dz = new double[WINDOW], h = new double[WINDOW];
    private int n, head;
    private double vx, vz, vy, residual;
    private boolean solved;

    public void reset() { n = 0; head = 0; solved = false; vx = vz = vy = residual = 0; }

    /** Adds a sample: time (ticks), sight height over the target plane (blocks), stabilised LOS (unit, world). False if unusable. */
    public boolean add(double time, double height, double lx, double ly, double lz) {
        if (!(height > 0) || -ly < MIN_DEPRESSION_SIN || !Double.isFinite(lx + ly + lz + time)) return false;
        double k = height / -ly;
        t[head] = time; dx[head] = lx * k; dz[head] = lz * k; h[head] = height;
        head = (head + 1) % WINDOW;
        if (n < WINDOW) n++;
        fit();
        return true;
    }

    /** Target offset from the sight (horizontal, blocks) for a LOS; NaN when the LOS is not below the horizon. */
    public static double offsetX(double height, double lx, double ly) { return -ly < MIN_DEPRESSION_SIN ? Double.NaN : lx * height / -ly; }
    public static double offsetZ(double height, double lz, double ly) { return -ly < MIN_DEPRESSION_SIN ? Double.NaN : lz * height / -ly; }

    private void fit() {
        solved = false;
        if (n < MIN_SAMPLES) return;
        double mt = 0, mx = 0, mz = 0, mh = 0;
        for (int i = 0; i < n; i++) { mt += t[i]; mx += dx[i]; mz += dz[i]; mh += h[i]; }
        mt /= n; mx /= n; mz /= n; mh /= n;
        double stt = 0, stx = 0, stz = 0, sth = 0;
        for (int i = 0; i < n; i++) {
            double a = t[i] - mt;
            stt += a * a; stx += a * (dx[i] - mx); stz += a * (dz[i] - mz); sth += a * (h[i] - mh);
        }
        if (stt < 1e-9) return;
        double sx = stx / stt, sz = stz / stt;
        vx = -sx; vz = -sz; vy = sth / stt;
        double r = 0;
        for (int i = 0; i < n; i++) {
            double a = t[i] - mt, ex = dx[i] - (mx + sx * a), ez = dz[i] - (mz + sz * a);
            r += ex * ex + ez * ez;
        }
        residual = Math.sqrt(r / n);
        solved = true;
    }

    public boolean solved() { return solved; }
    public int samples() { return n; }
    /** Aircraft ground velocity (blocks/tick, world). */
    public double groundVx() { return vx; }
    public double groundVz() { return vz; }
    /** Climb rate of the sight over the target plane (blocks/tick). */
    public double climb() { return vy; }
    /** RMS scatter of the tracked ground offset about the fitted line (blocks): how steadily the cross was held. */
    public double residual() { return residual; }
    public double groundSpeed() { return Math.hypot(vx, vz); }

    /** Ground track yaw in Minecraft degrees (0 = +z south, 90 = -x west). */
    public static double trackYawDeg(double vx, double vz) { return Math.toDegrees(Math.atan2(-vx, vz)); }

    /** Drift angle: track minus heading (degrees, -180..180, + = track right of the nose). */
    public static double driftDeg(double vx, double vz, double headingYawDeg) {
        double a = trackYawDeg(vx, vz) - headingYawDeg;
        a %= 360;
        if (a > 180) a -= 360;
        if (a < -180) a += 360;
        return a;
    }
}
