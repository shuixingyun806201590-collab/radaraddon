package com.yourname.radaraddon.world;

import java.util.UUID;

/** One writer (client render thread). No client classes or packets on the server. */
public final class FlightFramePressure {
    private static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("radaraddon.flightPressure", "true"));
    private static volatile UUID owner;
    private static volatile long last;
    private static volatile int tier;
    private static long goodSince, average;
    private static int slow, severe, bursts;

    private FlightFramePressure() {}

    public static void reset() {
        tier = slow = severe = bursts = 0;
        last = goodSince = 0;
        average = 16_000_000L;
        owner = null;
    }

    public static void frame(UUID player, long now) {
        bursts = 0;
        long dt = now - last;
        if (!ENABLED || player == null) { reset(); return; }
        if (!player.equals(owner) || dt <= 0 || dt > 2_000_000_000L) {
            reset();
            owner = player;
            last = now;
            return;
        }
        last = now;
        average += (dt - average) / 8;
        slow = Math.min(8, Math.max(0, slow + (dt > 36_000_000L ? 1 : -1)));
        severe = Math.min(8, Math.max(0, severe + (dt > 45_000_000L ? 1 : -1)));
        int demand = severe >= 4 || dt >= 120_000_000L ? 2 : slow >= 3 || average >= 41_000_000L ? 1 : 0;
        if (demand > tier) tier = demand;
        if (tier == 0 || demand >= tier || average > (tier == 2 ? 39_000_000L : 35_000_000L)) goodSince = now;
        else if (now - goodSince >= 1_500_000_000L) {
            tier--;
            goodSince = now;
        }
    }

    public static int local() { return tier; }

    public static int recent(long now) {
        return now - last > 2_000_000_000L ? 0 : tier;
    }

    public static int forFlight(UUID player, long now, double agl, double vy) {
        return forFlight(player, now, agl, vy, false);
    }

    static int forFlight(UUID player, long now, double agl, double vy, boolean streaming) {
        if (!(agl >= 48) || (vy < -0.5 && agl < 256) || !player.equals(owner)) return 0;
        return streaming ? 2 : recent(now);
    }

    public static int radius(int configured, boolean high, int pressure) {
        if (pressure == 0) return configured;
        return Math.min(configured, (high ? 5 : 6) - pressure);
    }

    public static int batch(int requested, int pressure) {
        return pressure == 0 ? requested : Math.min(requested, pressure == 1 ? 4 : 3);
    }

    // Vanilla expands each destroy event into up to 64 individually textured fragments per cube.
    public static boolean skipDebris() {
        return tier == 2 || (tier == 1 && ++bursts > 2);
    }
}
