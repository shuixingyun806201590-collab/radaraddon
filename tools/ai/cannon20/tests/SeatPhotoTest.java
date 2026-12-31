package com.yourname.radaraddon.testflight.craft.client;

/** Exercise the real T-key gesture with a monotonic clock, without starting Minecraft. */
public final class SeatPhotoTest {
    public static void run() {
        if (FlightPhotoMotion.HOLD != 1_500_000_000L) throw new AssertionError("T threshold");
        double prior = 0;
        for (int ms = 0; ms <= 260; ms++) {
            double u = FlightPhotoMotion.sideBlend(ms * .001);
            double reverse = FlightPhotoMotion.sideBlend((260 - ms) * .001);
            if (u < prior || u > 1 || Math.abs(u + reverse - 1) > 1e-12)
                throw new AssertionError("asymmetric camera slide at " + ms);
            prior = u;
        }
        if (FlightPhotoMotion.sideBlend(-1) != 0 || FlightPhotoMotion.sideBlend(.13) != .5
                || FlightPhotoMotion.sideBlend(.26) != 1 || FlightPhotoMotion.sideBlend(1) != 1)
            throw new AssertionError("camera slide endpoints");
        for (boolean cinematic : new boolean[]{false, true}) {
            var lens = new FlightPhotoMotion(cinematic);
            long now = 2_000_000_000L;
            if (lens.input(true, true, now) || lens.selected) throw new AssertionError("T press");
            if (lens.input(false, false, now + FlightPhotoMotion.HOLD - 1) || !lens.selected)
                throw new AssertionError("short T must enter front view without entering the pod");
            now += 2_000_000_000L;
            if (lens.input(true, true, now) || lens.input(false, false, now + 1) || lens.selected)
                throw new AssertionError("second short T must return");
            now += 2_000_000_000L;
            lens.input(true, false, now);
            if (!lens.selected || lens.input(true, true, now + 1)
                    || !lens.input(false, true, now + 1 + FlightPhotoMotion.HOLD) || lens.selected)
                throw new AssertionError("long T from front view must enter the pod at exactly 1.5s");
            if (lens.input(false, true, now + 2_000_000_000L)
                    || lens.input(false, false, now + 2_100_000_000L) || lens.selected)
                throw new AssertionError("no repeated pod action or switch on release");
            now += 3_000_000_000L;
            lens.input(true, true, now);
            lens.suspendInput();
            if (lens.input(false, false, now + FlightPhotoMotion.HOLD) || lens.selected)
                throw new AssertionError("menu interrupted hold");
        }
        System.out.println("FlightPhotoMotion PASS 260ms symmetric side slide, <1500ms front/return=false, >=1500ms pod=true once, GUI interrupted=false");
    }
}
