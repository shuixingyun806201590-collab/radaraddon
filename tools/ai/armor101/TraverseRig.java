package com.yourname.radaraddon.ai.ground.gun;

import java.util.function.BiConsumer;

public final class TraverseRig {
    private static final double CBC = .0375;

    public static int turn(double dps, double start, double target, BiConsumer<Integer, Double> observer) {
        GroundMountServo servo = new GroundMountServo();
        servo.command(target, 0);
        double yaw = start, initial = Math.abs(GroundGunFrame.wrap(target - start));
        for (int tick = 1; tick <= 500; tick++) {
            double old = Math.abs(GroundGunFrame.wrap(target - yaw));
            double raw = servo.step(yaw, 0, 0, false)[0];
            double out = servo.traverse(tick, raw, yaw, dps);
            assert Math.abs(out) * CBC * 20 <= dps + 1e-8;
            assert out == servo.traverse(tick, raw, yaw, dps);
            if (tick == 1) assert Math.abs(out) * CBC * 20 < dps / 4;
            yaw = GroundGunFrame.wrap(yaw - out * CBC);
            double error = Math.abs(GroundGunFrame.wrap(target - yaw));
            assert error <= old + 1e-8 : yaw;
            if (tick == 10 && initial > 90) assert initial - error < dps / 2;
            observer.accept(tick, error);
            if (error <= .05) return tick;
        }
        throw new AssertionError("failed to settle");
    }

    public static void transitions(double dps) {
        GroundMountServo servo = new GroundMountServo();
        servo.command(90, 20);
        double raw = servo.step(0, 0, 90, false)[0];
        assert raw == -190; // preserve unbounded player control
        double first = servo.traverse(0, raw, 0, dps);
        for (int i = 1; i <= 25; i++) {
            double out = servo.traverse(i, raw, 0, dps);
            assert out < 0 && Math.abs(out) * .75 <= dps + 1e-8;
            if (i == 25) assert Math.abs(out * .75 + dps) < 1e-8;
        }
        servo.command(-90, 0);
        boolean stopped = false, reversed = false;
        for (int i = 26; i <= 60; i++) {
            double v = servo.traverse(i, 100, 0, dps);
            if (v == 0) stopped = true;
            if (v > 0) { assert stopped; reversed = true; }
        }
        assert reversed;
        servo.stopTraverse();
        assert servo.traverse(61, 100, 0, dps) == -first;
        assert servo.traverse(62, 100, 0, dps) > -first;
        assert servo.traverse(90, 100, 0, dps) == -first;
        assert servo.traverse(91, Double.NaN, 0, dps) == 0;
        for (int i = 92; i <= 120; i++) {
            servo.command(i % 2 == 0 ? 179.9 : -179.9, 0);
            assert servo.traverse(i, servo.step(0,0,0,false)[0], 0, dps) < 0;
        }
        servo.command(Double.NaN, Double.NaN);
        assert servo.traverse(121, 100, 0, dps) == 0;
    }
}
