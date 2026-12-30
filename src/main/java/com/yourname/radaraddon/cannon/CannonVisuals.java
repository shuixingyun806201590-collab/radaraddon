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
            AircraftCannonProfile.HMG_127,  1, .038, 6.0,  .55,  3,    0,  .55,  .011, .045,  3,  2.0,     0, .163,  8,  .36);
    private static final CannonVisuals C20 = new CannonVisuals(
            AircraftCannonProfile.SINGLE_20,1, .062, 9.0,  .95,  6,  .35,  .75,  .045, .095,  7,  2.1,     0, .34,  14,  .55);
    private static final CannonVisuals C30 = new CannonVisuals(
            AircraftCannonProfile.SINGLE_30,1, .105,12.0, 1.55, 10,  .90, 1.00,  .080, .125,  9,  2.25,    0, .645, 21,  .76);
    private static final CannonVisuals C40 = new CannonVisuals(
            AircraftCannonProfile.SINGLE_40,1, .145,15.5, 2.10, 14, 1.45, 1.25,  .160, .27,  44,  2.5,   .89, .89,  26, 1.00);
    private static final CannonVisuals C57 = new CannonVisuals(
            AircraftCannonProfile.SINGLE_57,1, .195,20.0, 2.85, 18, 2.10, 1.55,  .270, .35,  60,  2.75, 1.43, 1.19, 32, 1.21);
    private static final CannonVisuals C75 = new CannonVisuals(
            AircraftCannonProfile.SINGLE_75,1, .260,25.0, 3.60, 24, 2.90, 1.90,  .460, .45,  80,  3.0,  2.06,1.57, 39, 1.46);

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
    public double coreWidth() { return tracerWidth / 3.2; }
    public double haloWidth() { return tracerWidth; }
    public double length(double speed) {
        return tracerLength * Math.max(.91,Math.min(1.13,Math.sqrt(Math.max(0,speed)/8)));
    }
    public double revealedLength(double speed, double traveled) {
        if (traveled<=0) return 0;
        double t=Math.min(1,traveled/10);
        return Math.min(traveled,length(speed)*t*t*(3-2*t));
    }
    /** Project a compact optical bloom. Cap angular size at wide FOVs and low resolutions. */
    public double haloWidth(double distance,double radiansPerPixel) {
        double t=Math.max(0,Math.min(1,(distance-4)/38));
        double angular=Math.min(.010, radiansPerPixel*(4.8+tracerWidth*7));
        double bloom=distance*angular*t*t*(3-2*t);
        return Math.sqrt(tracerWidth*tracerWidth + bloom*bloom);
    }
    public double flash() { return muzzleFlashLen; }
    public double shockRadius() { return shockRingMaxR; }
    public double caseLength() { return .245 * casingScale; }
    public double caseDiameter() { return .060 * casingScale; }

    public int coreColor(CannonAmmo ammo) { return 0xfffdf2; }

    public int haloColor(CannonAmmo ammo) {
        return switch (ammo) {
            case HEI -> 0xff701a;
            case API -> 0xffa024;
            case APHE -> 0xff8420;
            case APDS -> 0xffbb54;
            case VT -> 0xffad39;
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
        if (ammo == CannonAmmo.HEI) return BlastProfile.of(mm()).radius;
        var gun = reference();
        double full = gun.fullRadius(ammo);
        if (full == 0) full = gun.radius(ammo) * .55;
        return full * (ammo == CannonAmmo.VT ? .27 : .47 * impactScale);
    }

    public double burstSmoke(CannonAmmo ammo) {
        if (ammo == CannonAmmo.API || ammo == CannonAmmo.APDS) return 0;
        if (ammo == CannonAmmo.HEI) return .5 * BlastProfile.of(mm()).smokeDiameter;
        return ammo == CannonAmmo.VT ? .5 * vtCloud() : reference().radius(ammo) * .53 * impactScale;
    }

    public double fragmentSpeed(CannonAmmo ammo) {
        if (ammo == CannonAmmo.API || ammo == CannonAmmo.APDS) return 0;
        if (ammo == CannonAmmo.HEI) return BlastProfile.of(mm()).speed;
        return reference().radius(ammo) * (ammo == CannonAmmo.VT ? .205 : .23 * impactScale);
    }
}
