package com.yourname.radaraddon.cannon;

/** All distances and the propagation delay use world blocks, never shipyard coordinates. */
public final class CannonSoundRules {
    public static final int PULSE_TICKS = 3;
    public static final int TIMEOUT = 10;
    public static final int MECHANICAL_RANGE = 40;
    public static final int CAB = 0, NEAR = 1, MID = 2, FAR = 3;
    private static final String[] ZONES = {"cab", "near", "mid", "far"};

    private CannonSoundRules() {}

    public static String bank(AircraftCannonProfile profile) {
        return switch (profile) {
            case HMG_127 -> "h127";
            case ROTARY_20 -> "r20";
            case HEAVY -> "r30";
            case TWIN -> "t30";
            default -> "s" + profile.caliberMm;
        };
    }

    public static String event(AircraftCannonProfile profile, int zone, String part) {
        return "cannon_mix." + bank(profile) + "." + ZONES[zone] + part;
    }

    public static int range(AircraftCannonProfile gun) { return gun.caliberMm >= 57 ? 640 : 540; }

    public static boolean cabin(long gunShip, long riderShip, boolean inside) {
        return inside && gunShip != 0 && gunShip == riderShip;
    }

    public static float gain(AircraftCannonProfile gun, boolean cabin, double distance) {
        if (!Double.isFinite(distance) || distance < 0) return 0;
        double base = switch (gun) {
            case HMG_127 -> .73;
            case SINGLE_20 -> .86;
            case SINGLE_40 -> .98;
            case SINGLE_57, SINGLE_75 -> 1;
            default -> .94;
        };
        return (float)(base * (cabin ? .78 : .89 / (1 + distance/116) * clamp((range(gun) - distance)/90)));
    }

    private static double clamp(double x) { return Math.max(0, Math.min(1, x)); }

    /** Equal power across the two overlap regions. A listener never hears all three beds. */
    public static float weight(int layer, boolean cabin, double d) {
        if (!Double.isFinite(d) || d < 0) return 0;
        if (cabin) return layer == CAB ? 1 : 0;
        double a = clamp((d - 30)/20), b = clamp((d - 130)/60);
        return (float)Math.sqrt(switch (layer) {
            case NEAR -> 1 - a;
            case MID -> a - b;
            case FAR -> b;
            default -> 0;
        });
    }

    /** Equal power split of the far bed into direct and diffuse recordings near 450 blocks. */
    public static double distant(double distance) { return clamp((distance-400)/100); }

    public static float groupGain(int voices) {
        return 1f / (float)Math.sqrt(Math.max(1, voices));
    }
}
