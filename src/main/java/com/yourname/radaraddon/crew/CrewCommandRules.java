package com.yourname.radaraddon.crew;

import java.util.ArrayDeque;

/**
 * CREW-UI1 (card 3): the crew command rules, pure (offline-tested by tools/ai/test_crew_rules.py): command codes (the network
 * byte of {@code CrewOrderPacket}), what the server accepts (distance, finite, rate), where a group stands around one point,
 * and how a held crew member walks back to his point. Top-level.
 */
public final class CrewCommandRules {
    private CrewCommandRules() {}

    /** Commands (packet byte; never renumber - append only). */
    public static final byte OP_FOLLOW = 1, OP_HOLD = 2, OP_POINT = 3, OP_OFF = 4, OP_DISMISS = 5;
    /** What a crew member is doing for the wheel's centre (synced byte). */
    public static final byte ORDER_FOLLOW = 0, ORDER_HOLD = 1, ORDER_GOTO = 2;

    /** A pointed position this far from the player at most (m); a single target crew member this far at most. */
    public static final double POINT_MAX = 96, TARGET_MAX = 64;
    /** At most this many commands per player per second. */
    public static final int RATE_PER_S = 5;
    /** Around a pointed position: the first man on it, the others on a ring this wide. */
    public static final double SPREAD_RING = 1.2;
    /** A held crew member walks back past this distance (m), runs past {@link #HOLD_RUN}, stops within {@link #HOLD_STOP}. */
    public static final double HOLD_LEAVE = 1.5, HOLD_RUN = 4.0, HOLD_STOP = 0.8;

    public static boolean validOp(byte op) {
        return op >= OP_FOLLOW && op <= OP_DISMISS;
    }

    /** A pointed block centre is usable: finite and within {@link #POINT_MAX} of the player. */
    public static boolean pointOk(double px, double py, double pz, double x, double y, double z) {
        if (!Double.isFinite(px) || !Double.isFinite(py) || !Double.isFinite(pz) || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return false;
        double dx = x - px, dy = y - py, dz = z - pz;
        return dx * dx + dy * dy + dz * dz <= POINT_MAX * POINT_MAX;
    }

    public static boolean targetOk(double dist) {
        return Double.isFinite(dist) && dist <= TARGET_MAX;
    }

    /** Rate limit: {@code recent} holds the ticks of the accepted commands; true (and records {@code now}) if one more fits. */
    public static boolean allow(ArrayDeque<Long> recent, long now) {
        while (!recent.isEmpty() && now - recent.peekFirst() >= 20) recent.pollFirst();
        if (recent.size() >= RATE_PER_S) return false;
        recent.addLast(now);
        return true;
    }

    /** Where man {@code k} of {@code n} stands around a pointed position: {dx, dz} (m). */
    public static double[] spread(int k, int n) {
        if (k <= 0 || n <= 1) return new double[]{0, 0};
        double a = 2 * Math.PI * (k - 1) / (n - 1);
        return new double[]{SPREAD_RING * Math.cos(a), SPREAD_RING * Math.sin(a)};
    }

    /** Walking speed factor back to the held point at distance {@code d}; 0 = stay. {@code moving}: already on the way. */
    public static double holdSpeed(double d, boolean moving) {
        if (!Double.isFinite(d)) return 0;
        if (d <= HOLD_STOP || !moving && d <= HOLD_LEAVE) return 0;
        return d > HOLD_RUN ? CrewRules.RUN_SPEED : 1.0;
    }
}
