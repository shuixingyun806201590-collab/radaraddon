package com.yourname.radaraddon.cannon;

/**
 * World-space dimensions. Widths and case diameters are full spans, not vertex offsets.
 * The light gun retains its existing integer profile key for 12.7 mm. These are visual
 * values only: neither projectile speed nor the damage envelopes are changed here.
 */
public record CannonVisuals(AircraftCannonProfile reference, int cadence,
        double tracerWidth, double tracerLength, double muzzleFlashLen, int gunGasCount,
        double shockRingMaxR, double casingScale, double smokeWidth, double smokeAlpha, double smokeLife,
        double flashTicks, double vent, double smokeRadius, double smokeTicks, double impactScale) {
    //                             cadence  width   length flash gas  ring   case   trail (W/A/ticks)   flash vent gas (R/ticks) impact
    private static final CannonVisuals LIGHT = new CannonVisuals(
            AircraftCannonProfile.HMG_127,  4, .038, 2.0,  .55,  3,    0,  .55,  .011, .055,  3,  2.0,     0, .163,  8,  .36);
    private static final CannonVisuals C20 = new CannonVisuals(
            AircraftCannonProfile.SINGLE_20,3, .062, 3.0,  .95,  6,  .35,  .75,  .034, .10,  14,  2.1,     0, .34,  14,  .55);
    private static final CannonVisuals C30 = new CannonVisuals(
            AircraftCannonProfile.SINGLE_30,2, .105, 4.6, 1.55, 10,  .90, 1.00,  .075, .18,  30,  2.25,    0, .645, 21,  .76);
    private static final CannonVisuals C40 = new CannonVisuals(
            AircraftCannonProfile.SINGLE_40,1, .145, 6.0, 2.10, 14, 1.45, 1.25,  .160, .27,  44,  2.5,   .89, .89,  26, 1.00);
    private static final CannonVisuals C57 = new CannonVisuals(
            AircraftCannonProfile.SINGLE_57,1, .195, 7.6, 2.85, 18, 2.10, 1.55,  .270, .35,  60,  2.75, 1.43, 1.19, 32, 1.21);
    private static final CannonVisuals C75 = new CannonVisuals(
            AircraftCannonProfile.SINGLE_75,1, .260, 9.5, 3.60, 24, 2.90, 1.90,  .460, .45,  80,  3.0,  2.06,1.57, 39, 1.46);

    public static CannonVisuals of(AircraftCannonProfile gun) {
        return switch (gun) {
            case HMG_127 -> LIGHT;
            case SINGLE_20, ROTARY_20 -> C20;
            case SINGLE_30, TWIN, HEAVY, BELLY_30 -> C30;
            case SINGLE_40 -> C40;
            case SINGLE_57 -> C57;
            case SINGLE_75 -> C75;
        };
    }

    public boolean tracer(int sequence) {
        return sequence % cadence == 0;
    }

    public int mm() { return reference.caliberMm; }
    public double coreWidth() { return .42 * tracerWidth; }
    public double haloWidth() { return tracerWidth; }
    public double length(double speed) { return tracerLength; }
    public double flash() { return muzzleFlashLen; }
    public double shockRadius() { return shockRingMaxR; }
    public double caseLength() { return .245 * casingScale; }
    public double caseDiameter() { return .060 * casingScale; }

    public int coreColor(CannonAmmo ammo) { return 0xfffce8; }

    public int haloColor(CannonAmmo ammo) {
        return switch (ammo) {
            case HEI -> 0xff632a;
            case API -> 0xffb440;
            case APHE -> 0x7096ff;
            case APDS -> 0xcadfff;
            case VT -> 0xb6ffef;
        };
    }

    // The outer radii alone have a 7/4.8 ratio. Allow a wider, optically thin
    // soot fringe on the two larger airbursts without expanding their hit radius.
    public double vtCloud() {
        double fringe = switch (mm()) { case 40 -> 1; case 57 -> 1.12; case 75 -> 1.24; default -> 0; };
        return reference().radius(CannonAmmo.VT) * fringe;
    }

    public double burstFlash(CannonAmmo ammo) {
        if (ammo == CannonAmmo.API || ammo == CannonAmmo.APDS) return 0;
        var gun = reference();
        double full = gun.fullRadius(ammo);
        if (full == 0) full = gun.radius(ammo) * .55;
        return full * (ammo == CannonAmmo.VT ? .27 : .47 * impactScale);
    }

    public double burstSmoke(CannonAmmo ammo) {
        if (ammo == CannonAmmo.API || ammo == CannonAmmo.APDS) return 0;
        return ammo == CannonAmmo.VT ? .5 * vtCloud() : reference().radius(ammo) * .53 * impactScale;
    }

    public double fragmentSpeed(CannonAmmo ammo) {
        if (ammo == CannonAmmo.API || ammo == CannonAmmo.APDS) return 0;
        return reference().radius(ammo) * (ammo == CannonAmmo.VT ? .205 : .23 * impactScale);
    }
}
