package com.yourname.radaraddon.cannon;

/** Payload factors shared by all aircraft cannon calibres. Codes are stable on disk. */
public enum CannonAmmo {
    HEI(1, "HE-I", 1, 1, 1, 1),
    API(2, "AP-I", 22.0 / 14, .6 / 2.2, 1.6, .4),
    APDS(3, "APDS", 24.0 / 14, .12 / 2.2, 2.2, .1);

    public final byte code;
    public final String label;
    final double damage, radius, penetration, splash;
    CannonAmmo(int code, String label, double damage, double radius, double penetration, double splash) {
        this.code = (byte)code;
        this.label = label;
        this.damage = damage;
        this.radius = radius;
        this.penetration = penetration;
        this.splash = splash;
    }

    public static CannonAmmo decode(int code) {
        return switch (code) {
            case 2 -> API;
            case 3 -> APDS;
            default -> HEI;
        };
    }
}
