package com.yourname.radaraddon.ai.ground.guards;

/** N90M/Z90M combat profile. Ticks are server game ticks, so save/load cannot turn a cooldown into wall-clock time. */
public final class GroundGuardRules {
    public static final int MACHINE_GUN_RELOAD = 160;
    public static final int CANNON_RELOAD = 110;
    public static final int SCAN_INTERVAL = 4, DEVICE_SCAN_INTERVAL = 20, WARMUP_TICKS = 20;
    public static final double RANGE = 250.0;
    static final int CREST_TICKS = 16, CREST_TRIES = 3, REVERSE_TICKS = 50, RETURN_TICKS = 20;
    static final double MIN_MOBILE_HP = .45, BOUND_DISTANCE = 40, GROUP_RADIUS = 96;
    private GroundGuardRules() {}

    // Connected non-CBC shell cells from the shipped glue groups. Keep the design size after damage.
    // T72 (19 cells) is the 24 deg/s reference. Check the counts when changing any blueprint.
    private static final int N54_DPS = shellSpeed(41), N90M_DPS = shellSpeed(61), N1000_DPS = shellSpeed(437);
    private static int shellSpeed(int cells) {
        return (int) Math.round(24 * Math.sqrt(Math.sqrt(19.0 / cells)));
    }
    static int yawDps(String model) {
        if ("n1000".equals(model)) return N1000_DPS;
        if ("n90m".equals(model)) return N90M_DPS;
        if ("n54".equals(model)) return N54_DPS;
        if ("z90m".equals(model)) return 36; // compact station without a glued housing
        return 24;
    }

    public static boolean hasAps(String model){return "n90m".equals(model) || "z90m".equals(model);}
    public static boolean cannon(String model){return "n90m".equals(model) || "n54".equals(model) || "n1000".equals(model);}
    public static boolean supports(String model) { return cannon(model) || "z90m".equals(model); }

    /** An expired or missing cooldown is ready; a clock rollback requires a fresh full cycle. */
    public static boolean ready(long now, long started, long until, boolean present) {
        return !present || now >= started && until >= started && now >= until;
    }
}
