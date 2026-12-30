package com.yourname.radaraddon.cannon;

/** Calibre-independent payloads. Explicit codes are also used in the saved belt. */
public enum CannonAmmo {
    HEI(1, "HE-I", 1, 1, .8, 1, 1),
    API(2, "AP-I", 1.25, .25, 1.8, .4, 1),
    APDS(3, "APDS", 1.55, 0, 2.6, 0, 1.25),
    APHE(4, "APHE", 1.35, 1.8/3.2, 2, 1.25, 1),
    VT(5, "VT", .95, 1, .8, .95, 1);

    public final byte code;
    public final String label;
    final double damage, radius, penetration, splash, speed;
    CannonAmmo(int code, String label, double damage, double radius, double penetration, double splash, double speed) {
        this.code = (byte)code;
        this.label = label;
        this.damage = damage;
        this.radius = radius;
        this.penetration = penetration;
        this.splash = splash;
        this.speed = speed;
    }

    boolean piercing() { return this==API || this==APHE || this==APDS; }

    double ironLayers(double piercing, double sabot) {
        return switch (this) {
            case API, APHE -> piercing;
            case APDS -> sabot;
            case HEI -> piercing*.50;
            case VT -> piercing*.475;
        };
    }

    public static CannonAmmo decode(int code) {
        return switch (code) {
            case 2 -> API;
            case 3 -> APDS;
            case 4 -> APHE;
            case 5 -> VT;
            default -> HEI;
        };
    }
}
