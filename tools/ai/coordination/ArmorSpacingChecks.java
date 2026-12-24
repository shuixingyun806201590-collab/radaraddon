package com.yourname.radaraddon.campaign;

/** Standalone, no game or mod classes required. */
public final class ArmorSpacingChecks {
    private static int count;
    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        count++;
    }

    public static void main(String[] args) {
        check(ArmorSpacing.gap(false) == 50 && ArmorSpacing.gap(true) == 5, "clearance");
        check(!ArmorSpacing.covered(0), "plain");
        for (int i = 0; i < 8; i++) {
            int a = 1 << i;
            check(!ArmorSpacing.covered(a), "pillar");
            check(!ArmorSpacing.covered(a | 1 << ((i + 1) & 7)), "one wall");
            check(ArmorSpacing.covered(a | 1 << ((i + 2) & 7)), "corner");
            check(ArmorSpacing.covered(a | 1 << ((i + 4) & 7)), "street");
            check(ArmorSpacing.covered(a | 1 << ((i + 3) & 7) | 1 << ((i + 6) & 7)), "dense");
        }
        check(ArmorSpacing.extent(1, 0, -3, 6, -4, 4) == 6, "offset origin");
        check(ArmorSpacing.extent(-1, 0, -3, 6, -4, 4) == 3, "rear");
        check(Math.abs(ArmorSpacing.extent(.6, .8, -3, 7, -5, 6) - 9) < 1e-8, "oblique");
        check(ArmorSpacing.brake(5, 4, 7.79) > ArmorSpacing.brake(5, 0, 7.79), "closing opponent");
        check(ArmorSpacing.brake(5, 0, 2) > ArmorSpacing.brake(5, 0, 7.79), "weak brakes");
        check(ArmorSpacing.hold(4, 1.5, true) && !ArmorSpacing.hold(4, 1.5, false), "hysteresis");
        check(!ArmorSpacing.hold(8, 1.5, true), "resume");
        check(ArmorSpacing.step(42) == 36 && ArmorSpacing.step(-8) == 0, "bounded steps");
        for (boolean urban : new boolean[]{true, false}) {
            for (double hulls : new double[]{8, 28, 52}) {
                double minimum = ArmorSpacing.gap(urban) + hulls;
                for (double initialSpeed : new double[]{1, 3, 5, 10, 14}) {
                    // Two equal vehicles. Delay both brakes by 3 ticks after the decision.
                    double distance = 300, speed = initialSpeed;
                    int stop = -1;
                    for (int t = 0; t < 4000 && speed > 0; ++t) {
                        double remaining = distance - minimum;
                        if (stop < 0 && ArmorSpacing.hold(remaining, ArmorSpacing.brake(speed, speed, 7.79), false))
                            stop = t + 3;
                        if (stop >= 0 && t >= stop) speed = Math.max(0, speed - 5.0 / 20);
                        distance -= 2 * speed / 20;
                    }
                    check(speed == 0 && stop > 0, "approached and stopped");
                    check(distance >= minimum, "did not cross edge clearance");
                }
            }
        }
        System.out.println("ArmorSpacingChecks " + count + " passed");
    }
}
