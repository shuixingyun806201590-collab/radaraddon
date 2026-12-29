package com.yourname.radaraddon.testflight.craft.client;

import com.yourname.radaraddon.testflight.craft.CraftAim;

/** Run with -ea together with FlightPhotoCheck, the production gimbal and CraftAim. */
public final class FlightPhotoGimbalCheck {
    static void near(double actual, double expected, double tolerance) {
        if (!(Math.abs(actual - expected) <= tolerance)) throw new AssertionError(actual + " != " + expected);
    }

    public static void main(String[] args) {
        var lens = new FlightPhotoMotion();
        long start = 9_000_000_000L;
        var retained = new FlightPhotoMotion();
        retained.input(true,false,start);
        retained.scroll(8,start+500_000_000L);
        for (int i=1;i<=30;i++) retained.zoom(start+500_000_000L+i*100_000_000L);
        retained.input(true,false,start+4_000_000_000L);
        retained.input(true,false,start+5_000_000_000L,true);
        near(retained.zoom(start+6_000_000_000L),10,1e-8);
        var legacy = new FlightPhotoMotion(false);
        assert !legacy.input(true, false, start);
        near(legacy.blend(start + 210_000_000L), .5, 1e-12);
        assert !lens.input(true, false, start);
        assert lens.blend(start + 210_000_000L) > .85;
        assert !lens.input(true, true, start + 300_000_000L);
        lens.suspendInput();
        assert lens.selected && lens.hold(start + 2_000_000_000L) == 0;
        assert !lens.input(true, true, start + 2_000_000_000L);
        assert !lens.input(false, false, start + 2_100_000_000L) && lens.selected;
        assert !lens.input(true, false, start + 2_200_000_000L) && !lens.selected;
        double lastArm = 0;
        for (int ms = 0; ms <= 620; ms++) {
            double arm = FlightPhotoMotion.armBlend(ms * .001);
            assert arm >= lastArm && arm <= 1;
            near(arm + FlightPhotoMotion.armBlend(.62 - ms * .001), 1, 1e-12);
            lastArm = arm;
        }
        near(lastArm, 1, 1e-12);
        for (int fps : new int[]{30, 60, 144}) {
            double dt = 1.0 / fps;
            double previous = Double.POSITIVE_INFINITY;
            for (double zoom : new double[]{3.90, 3.95, 4.00}) {
                var probe = new FlightPhotoGimbal();
                var eye = new CraftAim();
                probe.begin(eye);
                probe.mouse(.01, 0, zoom, 0, start);
                near(probe.inputYaw() * zoom, .01, 1e-10);
                probe.mouse(30, 0, zoom, 0, start + 1);
                probe.update(eye, dt, false, 0, 0);
                double rate = eye.yaw() / dt;
                assert rate > 0 && rate <= 180 / zoom + 1e-8;
                assert !Double.isFinite(previous) || (rate < previous && rate > .98 * previous);
                previous = rate;
            }
            var view = new CraftAim();
            var gimbal = new FlightPhotoGimbal();
            gimbal.begin(view);
            assert !gimbal.mouse(.001, 0, 4, 0, start);
            near(gimbal.inputYaw(), .00025, 1e-12);
            near(view.yaw(), 0, 1e-12);
            gimbal.reframe(-27, 5, start + 1);
            near(gimbal.inputYaw(), .00025, 1e-12);
            assert gimbal.slewing(start + 1) && !gimbal.slewing(start + 150_000_000L);
            for (int i = 0; i < fps; i++) gimbal.update(view, dt, false, 0, 0);
            near(view.yaw(), .00025 * (1 - Math.exp(-1 / .09)), 1e-10);
            gimbal.reframe(-27, 5, start + 1_000_000_000L);
            gimbal.update(view, dt, false, 0, 0);
            near(gimbal.inputYaw(), -27, 1e-12);
            near(gimbal.inputPitch(), 5, 1e-12);
            assert view.yaw() < 0 && view.yaw() > -27;
            view.set(179, 35);
            gimbal.begin(view);
            float roll = 0;
            for (int i = 0; i < fps; i++) {
                gimbal.update(view, dt, true, -179, 55);
                assert Math.abs(view.yaw()) >= 179;
                roll = gimbal.bank(-.5, 1, dt);
            }
            near(view.yaw(), -179 - 2 * Math.exp(-1 / .06), 1e-9);
            near(view.pitch(), 55 - 20 * Math.exp(-1 / .06), 1e-9);
            near(roll, 3.6 * (1 - Math.exp(-1 / .16)), 1e-6);
            assert !gimbal.mouse(1, 0, 1, 0, start);
            assert gimbal.inputYaw() > view.yaw();
            assert !gimbal.mouse(2, 0, 1, 0, start + 200_000_000L);
            assert gimbal.mouse(.6, 0, 1, 0, start + 201_000_000L);
            assert !gimbal.mouse(.3, 0, 1, 0, start + 202_000_000L);
            gimbal.update(view, dt, false, 0, 0);
            assert view.yaw() > -179;
            gimbal.update(view, dt, true, -100, 0);
            double last = view.yaw();
            gimbal.update(view, dt, false, 0, 0);
            near(view.yaw(), last, 1e-10);
            assert gimbal.bank(-1, 1, dt) <= 6;
            assert gimbal.bank(1, 0, dt) == 0;
            gimbal.reset(view);
            assert !gimbal.slewing(start + 202_000_001L);
        }
        System.out.println("PASS 30/60/144 Hz camera, boom easing, immediate cursor, continuous zoom slew, roll, micro-slew, wrap, release, loss and menu hold");
    }
}
