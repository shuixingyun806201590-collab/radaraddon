package com.yourname.radaraddon.crew;

/**
 * CREW-P2 (card 3.1): the driving rules, pure (no Minecraft, no track classes; offline-tested by tools/ai/test_crew_rules.py).
 * <ul>
 *   <li>{@link #next}: keys (forward / strafe / jump as the vanilla rider-input packet gives them) → a ramped intent - throttle
 *       up in {@link #THROTTLE_UP_S}, back to zero in {@link #THROTTLE_DOWN_S}, steering in {@link #STEER_S};</li>
 *   <li>{@link #controlRank} / {@link #pick}: one input per vehicle - the player in the driver's seat, then commander, gunner,
 *       anybody else; equal ranks: who sat down first;</li>
 *   <li>{@link #decide}: an AI core on the vehicle wins (one driver per ship, GV-12), no driver → nothing driven;</li>
 *   <li>{@link #tracks} / {@link #car}: intent + the vehicle model's limits → target ground speeds per side (and steer).</li>
 * </ul>
 * Top-level.
 */
public final class CrewDriveRules {
    private CrewDriveRules() {}

    /** Seconds from 0 to full throttle, from full back to 0, and for the steering to swing full over. */
    public static final double THROTTLE_UP_S = 0.8, THROTTLE_DOWN_S = 0.4, STEER_S = 0.3;
    /** Below this target speed (m/s) a tracked vehicle turns on the spot instead of curving. */
    public static final double PIVOT_BELOW = 0.4;
    /**
     * Turning on the move, the mean target speed leads the actual speed by at most this (m/s): both tracks commanded above what
     * the hull does both pull flat out and the hull does not turn (GV bench crew_tank: 0.02° in 4 s of W+D at full throttle).
     */
    public static final double TURN_LEAD = 0.25;
    /** Throttle released and still rolling faster than {@link #COAST_FROM} m/s: this much brake (tracks do not slow by themselves:
     *  GV bench 11.3 m/s after 4 s off the throttle). */
    public static final double COAST_BRAKE = 0.3, COAST_FROM = 0.5;

    public static final int DRIVE = 0, NO_DRIVER = 1, AI_CORE = 2;

    /** Move {@code cur} toward {@code target} at most {@code dt} / {@code upS} away from zero, {@code dt} / {@code downS} toward it. */
    public static double ramp(double cur, double target, double dt, double upS, double downS) {
        if (!Double.isFinite(cur)) cur = 0;
        if (!Double.isFinite(target)) target = 0;
        boolean away = Math.abs(target) > Math.abs(cur) && (cur == 0 || Math.signum(target) == Math.signum(cur));
        double step = dt / (away ? upS : downS);
        if (Math.abs(target - cur) <= step) return target;
        return cur + Math.signum(target - cur) * step;
    }

    /** One rider-input tick: {@code zza} forward (+ W), {@code xxa} strafe (+ A = left), {@code jumping} = brake. */
    public static CrewDriveIntent next(CrewDriveIntent cur, float zza, float xxa, boolean jumping, double dt) {
        if (cur == null) cur = CrewDriveIntent.ZERO;
        double tThrottle = Math.signum(zza), tSteer = -Math.signum(xxa);
        return new CrewDriveIntent(ramp(cur.throttle(), tThrottle, dt, THROTTLE_UP_S, THROTTLE_DOWN_S),
                ramp(cur.steerRight(), tSteer, dt, STEER_S, STEER_S), jumping ? 1 : 0);
    }

    /** Whose keys drive: by the seat role of the player (CrewSeatAssign.ROLE_*: 0 driver, 1 gunner, 2 commander). */
    public static int controlRank(int role) {
        return role == CrewSeatAssign.ROLE_DRIVER ? 0 : role == CrewSeatAssign.ROLE_COMMANDER ? 1 : role == CrewSeatAssign.ROLE_GUNNER ? 2 : 3;
    }

    /** Index of the controlling player among candidates (lowest rank, then earliest seated); -1 if none. */
    public static int pick(int[] ranks, long[] seatedSince) {
        int best = -1;
        for (int i = 0; i < ranks.length; i++) {
            if (best < 0 || ranks[i] < ranks[best] || ranks[i] == ranks[best] && seatedSince[i] < seatedSince[best]) best = i;
        }
        return best;
    }

    public static int decide(boolean aiCore, boolean driverPresent) {
        if (aiCore) return AI_CORE;
        return driverPresent ? DRIVE : NO_DRIVER;
    }

    /** Target speed m/s for a throttle: forward up to {@code vFwd}, reverse up to {@code vRev} (both positive limits). */
    public static double speed(double throttle, double vFwd, double vRev) {
        return throttle >= 0 ? throttle * vFwd : throttle * vRev;
    }

    /**
     * Tracks: {left, right, brake} target ground speeds. {@code side} = the side-speed difference for full steering at this
     * speed (the model's turn rate × half the track), {@code vFwd} caps every side. Below {@link #PIVOT_BELOW} m/s: on the
     * spot (one side forward, the other back). Steer right → the left track faster.
     */
    public static double[] tracks(CrewDriveIntent in, double vFwd, double vRev, double side, double vNow) {
        double v = speed(in.throttle(), vFwd, vRev);
        double d = in.steerRight() * Math.max(0, side);
        if (Math.abs(v) < PIVOT_BELOW) v = 0;
        if (!Double.isFinite(vNow)) vNow = 0;
        if (d != 0 && v * vNow > 0) {
            double lead = Math.min(TURN_LEAD, Math.abs(d) * 0.5);
            v = Math.copySign(Math.min(Math.abs(v), Math.abs(vNow) + lead), v);
            d = Math.copySign(Math.min(Math.abs(d), Math.abs(v)), d);
        }
        double l = clamp(v + d, vFwd), r = clamp(v - d, vFwd);
        return new double[]{l, r, Math.max(in.brake(), coast(in, vNow))};
    }

    /** Off the throttle and still rolling: a light brake (engine braking). */
    public static double coast(CrewDriveIntent in, double vNow) {
        return Math.abs(in.throttle()) < 0.05 && Double.isFinite(vNow) && Math.abs(vNow) > COAST_FROM ? COAST_BRAKE : 0;
    }

    /**
     * Car tyres: {left, right, steer, brake}. Electronic differential: yaw rate = v·tan(steer·steerMax) / wheelbase, the outer
     * side faster by yaw rate × track / 2 (a locked differential nearly triples the turning circle, GV-10).
     */
    public static double[] car(CrewDriveIntent in, double vFwd, double vRev, double wheelbase, double track, double steerMax) {
        double v = speed(in.throttle(), vFwd, vRev);
        double yaw = wheelbase > 0 ? v * Math.tan(in.steerRight() * steerMax) / wheelbase : 0;
        double half = yaw * Math.max(0, track) / 2;
        return new double[]{clamp(v + half, vFwd), clamp(v - half, vFwd), in.steerRight(), in.brake()};
    }

    static double clamp(double v, double lim) {
        lim = Math.abs(lim);
        return Math.max(-lim, Math.min(lim, v));
    }
}
