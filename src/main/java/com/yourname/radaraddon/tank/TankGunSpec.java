package com.yourname.radaraddon.tank;

/** One calibration for the server, the bore transform, the renderer and the recoil effect.
 * Lengths are in blocks, angles in degrees, times in ticks and the impulse in N·s. */
public record TankGunSpec(int caliber, double barrelLength, int reloadTicks, double minPitch, double maxPitch,
                          double recoilTravel, int returnTicks, double damageScale, double recoilImpulse,
                          double fireballDiameter, double spearLength, double dustWaveRadius,
                          double tracerWidth, double tracerLength) {
    private static final TankGunSpec LIGHT = new TankGunSpec(105, 60/16., 90, -10, 22, 4/16., 6, .82,
            7300, 3.8, 5.5, 8.5, .28, 11);
    private static final TankGunSpec LONG = new TankGunSpec(120, 84/16., 110, -10, 20, 5.2/16, 8, 1,
            10000, 5.2, 7.8, 12, .34, 14.5);
    private static final TankGunSpec AUTO = new TankGunSpec(125, 76/16., 130, -6, 15, 5.5/16, 9, 1.06,
            11400, 5.6, 8.4, 13.5, .36, 15.5);

    public static TankGunSpec of(int caliber) {
        return switch (caliber) {
            case 105 -> LIGHT;
            case 120 -> LONG;
            case 125 -> AUTO;
            default -> throw new IllegalArgumentException("Unsupported bore " + caliber);
        };
    }

    public double muzzleOffset() { return .5 + barrelLength; }

    public float recoil(float age) {
        if (age < 0 || age >= returnTicks) return 0;
        double remaining = 1 - age / returnTicks;
        return (float) (recoilTravel * remaining * remaining);
    }
}
