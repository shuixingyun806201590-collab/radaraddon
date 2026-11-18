package com.yourname.radaraddon.client.vehcam;

/**
 * CAM-1 (card 3): the numbers of the ground-vehicle camera, pure (no Minecraft types) so they are tested offline
 * ({@code tools/ai/test_vehicle_cam.py}).
 * <ul>
 * <li>War Thunder style third person: how far behind / above the vehicle's centre the camera sits, from the hull's voxel box.</li>
 * <li>The look pitch range of that camera.</li>
 * <li>Exponential smoothing (vertical: the hull's bounce must not reach the camera).</li>
 * <li>CAM-1b (user 11-18): horizontally a Holt (position + velocity) tracker - VS draws a moving hull unevenly (0.13-0.18 m RMS
 * at 10 m/s, container 11-18) and a camera glued to it shook the whole picture; the tracker filters that with no lag at a
 * steady speed. Occlusion pulls in at once and lets out slowly; the hull box's centre and size are eased.</li>
 * <li>The synthetic road shake of the first person view (user 11-17: the old 7.5 Hz / 1.2 deg wobble made players sick).</li>
 * </ul>
 * Top-level.
 */
public final class VehicleCamRules {
    private VehicleCamRules() {}

    public static final double MIN_DISTANCE = 5, MAX_DISTANCE = 48;
    public static final double PITCH_MIN = -55, PITCH_MAX = 35;
    /** Vertical smoothing time constant of the pivot (s). */
    public static final double TAU_VERTICAL = 0.18;
    /** Road shake: largest amplitude (deg) and its frequency (Hz). */
    public static final double BUMP_MAX_DEG = 0.25, BUMP_HZ = 2.6;
    /** Gear-shift kick and hit pulse are kept, at half their old size. */
    public static final double KICK_SCALE = 0.5, HIT_SCALE = 0.5;
    /** Pulled in this far in front of whatever blocks the line from the pivot to the camera. */
    public static final double CLIP_MARGIN = 0.3;
    /** CAM-1b: horizontal pivot tracker time constants (s): position, velocity (card 3, chosen on the recorded hull tracks). */
    public static final double TAU_POS = 0.15, TAU_VEL = 0.15;
    /** CAM-1b: after being pulled in, the camera holds this long (s) before it eases back out with TAU_CLIP_OUT (s). */
    public static final double CLIP_HOLD = 1.2, TAU_CLIP_OUT = 0.8;
    /** CAM-1b: the hull box's centre and the rule distance are eased with this time constant (s). */
    public static final double TAU_BOUNDS = 0.5;
    /** CAM-1b: four more occlusion rays this far up / down / left / right of the centre one (blocks). */
    public static final double RAY_SPREAD = 0.2;
    /** CAM-1b: nearest the camera is pulled to the pivot (blocks). */
    public static final double CLIP_MIN = 0.5;

    /** Camera distance from the pivot for a hull of lx * ly * lz blocks (voxel box). */
    public static double distance(double lx, double ly, double lz) {
        double l = Math.max(Math.max(lx, lz), 0), h = Math.max(ly, 0);
        return clamp(0.9 * l + 0.5 * h + 2.5, MIN_DISTANCE, MAX_DISTANCE);
    }

    /** How far above the hull's centre the camera orbits (blocks). */
    public static double pivotLift(double ly) {
        return 0.55 * Math.max(ly, 0) + 0.6;
    }

    /** Look pitch clamped to the orbit's range (deg, Minecraft sign: positive = looking down). */
    public static double pitch(double p) {
        if (!Double.isFinite(p)) return 0;
        return clamp(p, PITCH_MIN, PITCH_MAX);
    }

    /** One exponential smoothing step from {@code prev} towards {@code target} over {@code dt} seconds (no overshoot). */
    public static double smooth(double prev, double target, double dt, double tau) {
        if (!Double.isFinite(prev)) return target;
        if (!(dt > 0) || !(tau > 0)) return target;
        double a = 1 - Math.exp(-dt / tau);
        return prev + (target - prev) * a;
    }

    /** A smoothed value that fell this far behind (a teleport, a fall) jumps to the target instead of sliding. */
    public static final double SNAP = 6;

    public static double follow(double prev, double target, double dt, double tau) {
        if (!Double.isFinite(prev) || Math.abs(target - prev) > SNAP) return target;
        return smooth(prev, target, dt, tau);
    }

    /**
     * CAM-1b: one Holt (double exponential) step on one axis: {level, trend (per s)} after measuring {@code meas}, {@code dt}
     * seconds after the last step. A steady ramp is followed with no lag; jitter faster than ~1 / tauPos is filtered. Starts
     * (or restarts, past {@link #SNAP}: a teleport, another vehicle) at the measurement with no trend; dt 0: unchanged.
     */
    public static double[] holt(double level, double trend, double meas, double dt, double tauPos, double tauVel) {
        if (!Double.isFinite(meas)) return new double[]{level, trend};
        if (!Double.isFinite(level) || !Double.isFinite(trend) || Math.abs(meas - level) > SNAP) return new double[]{meas, 0};
        if (!(dt > 0) || !(tauPos > 0) || !(tauVel > 0)) return new double[]{level, trend};
        double a = 1 - Math.exp(-dt / tauPos), b = 1 - Math.exp(-dt / tauVel);
        double pred = level + trend * dt;
        double next = pred + a * (meas - pred);
        double tr = trend + b * ((next - level) / dt - trend);
        return new double[]{next, Double.isFinite(tr) ? tr : 0};
    }

    /**
     * CAM-1b: the camera's distance from the pivot this frame, {distance, hold left (s)}: {@code allowed} (the rule distance or
     * less, what the occlusion rays leave) nearer than now -> there at once (never behind a block), hold restarted; farther ->
     * stays for the hold, then eases out (never past {@code allowed}).
     */
    public static double[] clip(double cur, double hold, double allowed, double dt) {
        double left = Double.isFinite(hold) ? Math.max(0, hold) : 0;
        if (!Double.isFinite(allowed)) return new double[]{cur, left};
        if (!Double.isFinite(cur)) return new double[]{allowed, 0};                      // first frame: where it may be
        if (allowed < cur) return new double[]{allowed, CLIP_HOLD};                       // nearer: at once, hold restarts
        if (allowed == cur) return new double[]{cur, left};
        if (left > 0) return new double[]{cur, Math.max(0, left - Math.max(0, dt))};     // farther: wait out the hold
        return new double[]{Math.min(allowed, smooth(cur, allowed, dt, TAU_CLIP_OUT)), 0};
    }

    /** Road-shake amplitude (deg) for the tracks' roughness and engine load. */
    public static double roadBump(double rough, double engine) {
        double r = Double.isFinite(rough) ? Math.max(rough, 0) : 0, e = Double.isFinite(engine) ? Math.max(engine, 0) : 0;
        return Math.min(BUMP_MAX_DEG, r * 0.12 + 0.01 * e);
    }

    /** Road-shake angle offsets (pitch, yaw, roll in deg) at time {@code t} seconds for amplitude {@code bump}. */
    public static double[] roadShake(double bump, double t) {
        double w = 2 * Math.PI * BUMP_HZ;
        return new double[]{bump * Math.sin(w * t), 0.5 * bump * Math.sin(w * 0.83 * t + 1.1), 0.6 * bump * Math.sin(w * 0.71 * t + 2.3)};
    }

    static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }
}
