package com.yourname.radaraddon.cannon;

/** Weapon base values. Four shared payloads and a calibre-gated proximity round. */
public enum AircraftCannonProfile {
    // id, calibre, capacity, interval, volley, speed, damage, cold/hot spread, barrel half-length, shift range, spin-up, warning/limit, cooldown
    SINGLE_20("aircraft_cannon_20mm", 20, 250, 2, 1, 36.0, 14, .35, .75, 18, 24, 0, 0, 0, 0),
    SINGLE_30("aircraft_cannon_30mm", 30, 150, 3, 1, 32.0, 28, .45, .95, 20, 28, 0, 0, 0, 0),
    ROTARY_20("aircraft_cannon_rotary_20mm", 20, 500, 1, 2, 42.0, 14, .85, 1.65, 18, 24, 5, 0, 0, 0),
    HEAVY("heavy_rotary_cannon_30mm", 30, 800, 1, 3, 36.0, 24, .95, 1.75, 22, 36, 6, 120, 180, 80),
    TWIN("twin_autocannon_30mm", 30, 250, 1, 2, 34.0, 26, .65, 1.25, 20, 28, 0, 60, 90, 60),
    SINGLE_40("aircraft_cannon_40mm", 40, 80, 7, 1, 7.2, 46, .35, .85, 23, 36, 0, 0, 0, 0),
    SINGLE_57("aircraft_cannon_57mm", 57, 60, 10, 1, 7.8, 68, .20, .50, 40, 44, 0, 0, 0, 0),
    SINGLE_75("aircraft_cannon_75mm", 75, 36, 27, 1, 8.2, 96, .18, .45, 37, 44, 0, 0, 0, 0),
    HMG_127("aircraft_hmg_127mm", 12, 400, 1, 1, 38.0, 9, .55, 1.15, 12.5, 20, 0, 0, 0, 0),
    BELLY_30("belly_turret_cannon_30mm", 30, 1200, 2, 1, 30.0, 26, .45, .90, 33.8, 28, 0, 0, 0, 0);

    public final String id;
    public final double halfLength;
    public final int caliberMm, capacity, interval, volley, range, spinUp, warning, threshold, cooldown;
    private final double baseSpeed, power, cold, hot;

    AircraftCannonProfile(String id, int caliberMm, int capacity, int interval, int volley, double speed, double damage,
                          double cold, double hot, double halfLength, int range, int spinUp, int warning, int threshold, int cooldown) {
        this.id = id;
        this.caliberMm = caliberMm;
        this.capacity = capacity;
        this.interval = interval;
        this.volley = volley;
        this.halfLength = halfLength;
        this.range = range;
        this.spinUp = spinUp;
        this.warning = warning;
        this.threshold = threshold;
        this.cooldown = cooldown;
        baseSpeed = speed;
        power = damage;
        this.cold = cold;
        this.hot = hot;
    }

    public double airframeDamage(CannonAmmo ammo) {
        double base = switch (this) {
            case HMG_127 -> .010;
            case SINGLE_20, ROTARY_20 -> .030;
            case SINGLE_30, HEAVY, TWIN, BELLY_30 -> .065;
            case SINGLE_40 -> .18;
            case SINGLE_57 -> .35;
            case SINGLE_75 -> .60;
        };
        return base * switch (ammo) {
            case HEI, APHE, VT -> 1.20;
            case API, APDS -> .95;
        };
    }

    public boolean accepts(CannonAmmo ammo) { return ammo != null && (ammo != CannonAmmo.VT || caliberMm >= 40); }
    public double proximityRadius() {
        return switch (caliberMm) {
            case 40 -> 3.5;
            case 57 -> 4.5;
            case 75 -> 5.5;
            default -> 0;
        };
    }
    public boolean large() { return caliberMm >= 30; }
    public boolean rapid() { return interval == 1; }
    public boolean thermal() { return threshold > 0; }
    // Barrel travel in pixels, return time in ticks, capped ship recoil and additional muzzle effects.
    record Recoil(double travel, int ticks, double impulse, int blast) {}
    private static final Recoil FIXED = new Recoil(0, 0, 0, 0);
    private static final Recoil CRADLE = new Recoil(2.2, 2, 9, 0);
    private static final Recoil SLIDE40 = new Recoil(2.25, 4, 32, 0);
    private static final Recoil SLIDE57 = new Recoil(2.65, 5, 42, 1);
    private static final Recoil SLIDE75 = new Recoil(3, 6, 52, 2);
    Recoil recoil() {
        return switch (this) {
            case BELLY_30 -> CRADLE;
            case SINGLE_40 -> SLIDE40;
            case SINGLE_57 -> SLIDE57;
            case SINGLE_75 -> SLIDE75;
            default -> FIXED;
        };
    }
    public boolean sliding() { return recoil() != FIXED; }
    public int rpm() { return this == SINGLE_40 ? 180 : this == SINGLE_75 ? 45 : 1200 * volley / interval; }
    public int lifetime() {
        if (rapid()) return 40;
        return this == SINGLE_20 || this == SINGLE_30 ? 45 : 60;
    }
    public double speed(CannonAmmo ammo) { return baseSpeed * ammo.speed; }
    public double spread(int burst) { return cold + (hot - cold) * Math.min(20, Math.max(0, burst)) / 20; }
    public double penetration(CannonAmmo ammo) { return ammo.penetration; }

    // Apply the adjustment to a single unarmoured dose, before the material ceiling.
    public double blockDamage(CannonAmmo ammo,double ironHealth) {
        if (!(ironHealth>0) || !Double.isFinite(ironHealth)) return 0;
        double dose=switch (this) {
            case SINGLE_75 -> ammo.ironLayers(1.05,2.00)*ironHealth;
            case SINGLE_57 -> ammo.ironLayers(.36,1.50)*ironHealth;
            case SINGLE_40 -> ammo.ironLayers(.22,1.30)*ironHealth;
            case HEAVY, ROTARY_20 -> limited(ammo,ironHealth,1.20,caliberMm==30 ? .17 : .13);
            case SINGLE_30, BELLY_30, TWIN, SINGLE_20 -> limited(ammo,ironHealth,1.40,caliberMm==30 ? .20 : .16);
            case HMG_127 -> (ammo.piercing() ? direct(ammo,false) : direct(ammo,true))*.70;
        };
        return Math.max(1,Math.round(Math.nextUp(dose)));
    }

    private double limited(CannonAmmo ammo,double ironHealth,double gain,double ceiling) {
        if (!ammo.piercing()) return Math.min(direct(ammo,true),ironHealth*ammo.ironLayers(ceiling,0));
        double limit=ammo==CannonAmmo.APDS ? Math.floor(.65*ironHealth) : ceiling*ironHealth;
        return Math.min(direct(ammo,false)*gain,limit);
    }

    public float direct(CannonAmmo ammo, boolean armored) {
        return (float)(power * ammo.damage * (armored ? penetration(ammo) : 1));
    }
    public double radius(CannonAmmo ammo) {
        if (ammo == CannonAmmo.VT) return switch (caliberMm) {
            case 40 -> 4.8; case 57 -> 6; case 75 -> 7; default -> 0;
        };
        if (this == BELLY_30 && ammo == CannonAmmo.HEI) return 2.8;
        return ammo == CannonAmmo.APHE ? (large() ? 1.8 : 1.2) : (large() ? 3.2 : 2.2) * ammo.radius;
    }
    public double fullRadius(CannonAmmo ammo) {
        if (ammo == CannonAmmo.VT) return switch (caliberMm) {
            case 40 -> 3.2; case 57 -> 4; case 75 -> 4.6; default -> 0;
        };
        return sliding() && this != BELLY_30 ? switch (ammo) {
            case HEI -> 2.2;
            case APHE -> 1.2;
            default -> 0;
        } : 0;
    }

    public float splash(CannonAmmo ammo, double distance) {
        double radius = radius(ammo);
        if (radius <= 0 || distance > radius) return 0;
        double core = fullRadius(ammo);
        double edge = Math.max(0, (distance - core) / (radius - core));
        return (float)(power / 14 * ammo.splash * (10 - 2 * edge));
    }
}
