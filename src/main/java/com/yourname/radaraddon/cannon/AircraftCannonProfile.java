package com.yourname.radaraddon.cannon;

/** Per-weapon game balance. Ammunition has no calibre or damage base of its own. */
public enum AircraftCannonProfile {
    SINGLE_20("aircraft_cannon_20mm", 20, 2, 1.0),
    SINGLE_30("aircraft_cannon_30mm", 30, 2, 1.2),
    ROTARY_20("aircraft_cannon_rotary_20mm", 20, 1, 1.0);

    public final String id;
    public final int interval;
    public final double scale;
    private final double power;
    AircraftCannonProfile(String id, int calibre, int interval, double scale) {
        this.id = id;
        this.interval = interval;
        this.scale = scale;
        power = calibre / 20d;
    }

    public double penetration(CannonAmmo ammo) { return Math.sqrt(power) * ammo.penetration; }
    public float direct(CannonAmmo ammo, boolean armored) {
        return (float)(14 * power * ammo.damage * (armored ? penetration(ammo) : 1));
    }
    public double radius(CannonAmmo ammo) { return 2.2 * Math.sqrt(power) * ammo.radius; }
    public float splash(CannonAmmo ammo, double distance) {
        double radius = radius(ammo);
        return distance > radius ? 0 : (float)(power * ammo.splash * (10 - 2 * distance / radius));
    }
}
