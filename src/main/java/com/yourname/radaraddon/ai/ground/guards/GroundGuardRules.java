package com.yourname.radaraddon.ai.ground.guards;

/** N90M/Z90M combat profile. Ticks are server game ticks, so save/load cannot turn a cooldown into wall-clock time. */
public final class GroundGuardRules {
    public static final int MACHINE_GUN_RELOAD = 160;
    public static final int CANNON_RELOAD = 110;
    public static final int SCAN_INTERVAL = 4, DEVICE_SCAN_INTERVAL = 20, WARMUP_TICKS = 20;
    public static final double RANGE = 250.0;
    private GroundGuardRules() {}

    public static boolean hasAps(String model){return "n90m".equals(model) || "z90m".equals(model);}
    public static boolean cannon(String model){return "n90m".equals(model) || "n54".equals(model) || "n1000".equals(model);}
    public static boolean supports(String model) { return cannon(model) || "z90m".equals(model); }

    /** An expired or missing cooldown is ready; a clock rollback requires a fresh full cycle. */
    public static boolean ready(long now, long started, long until, boolean present) {
        return !present || now >= started && until >= started && now >= until;
    }
}
