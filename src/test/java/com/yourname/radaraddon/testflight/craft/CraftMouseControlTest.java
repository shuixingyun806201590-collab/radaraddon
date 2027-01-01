package com.yourname.radaraddon.testflight.craft;

import org.junit.Test;

import static java.lang.Math.*;
import static org.junit.Assert.*;

public class CraftMouseControlTest {
    private static CraftAxes yaw(double a) {
        return CraftAttitude.rates(sin(a), 0, cos(a), 0, 1, 0);
    }

    private static CraftAxes pitch(double a) {
        return CraftAttitude.rates(0, -sin(a), cos(a), 0, 1, 0);
    }

    @Test public void fineAimUsesRudderWithoutBankOrPull() {
        for (int sign : new int[]{-1, 1}) {
            for (int degrees = 3; degrees <= 12; degrees++) {
                double a = sign * toRadians(degrees);
                CraftAxes turn = yaw(a);
                assertEquals(0, turn.roll(), 1e-9);
                assertEquals(0, turn.pitch(), 1e-9);
                assertTrue(sign * turn.yaw() >= min(.49, 3.5 * abs(a)));
                assertTrue(sign * pitch(a).pitch() >= 3.8 * abs(a));
                CraftAxes bank = CraftAttitude.rates(0, 0, 1, sin(a), cos(a), 0);
                assertTrue(-sign * bank.roll() >= 3.4 * abs(a));
            }
            assertTrue(sign * yaw(sign * toRadians(15)).yaw() > .48);
            assertTrue(abs(yaw(sign * toRadians(12.01)).roll()) < .0001);
            CraftAxes wide = yaw(sign * toRadians(65));
            assertTrue(-sign * wide.roll() > 2);
            assertTrue(abs(wide.yaw()) < .03);
            double bank = -sign * toRadians(72);
            CraftAxes established = CraftAttitude.rates(sign * cos(bank), -sign * sin(bank), 0,
                    sin(bank), cos(bank), 0);
            assertTrue(established.pitch() < -1);
        }
    }

    @Test public void slewUsesShortArcAndBoundsBothAxesTogether() {
        CraftAim aim = new CraftAim(), target = new CraftAim();
        aim.set(177, 10);
        target.set(-159, -8);
        aim.follow(target);
        assertEquals(6.4, IEEEremainder(aim.yaw() - 177, 360), 1e-9);
        assertEquals(5.2, aim.pitch(), 1e-9);
        for (int i = 0; i < 12; i++) aim.follow(target);
        assertEquals(target.yaw(), aim.yaw(), 1e-9);
        assertEquals(target.pitch(), aim.pitch(), 1e-9);
    }

    @Test public void keyOverrideAndPilotLoadRemainPerAxis() {
        CraftAxes input = new CraftAxes(.5, .4, .3);
        double pilot = FlightLaw.pilotAuthority(1);
        CraftAxes axes = CraftAttitude.commanded(input, 4 | 32, 1, .6, .68, pilot);
        assertEquals(-1.5 * .6 * .45, axes.pitch(), 1e-9);
        assertEquals(2.35 * .68 * .45, axes.roll(), 1e-9);
        assertEquals(.3 * .68, axes.yaw(), 1e-9);
        assertEquals(-.5, CraftAttitude.commanded(input, 512, 1, 1, 1, pilot).yaw(), 0);
        assertEquals(.22, FlightLaw.highSpeedAuthority(300, true, true), 1e-9);
        assertEquals(.28, FlightLaw.highSpeedAuthority(300, false, true), 1e-9);
    }

    @Test public void fastFlightSettlesWithoutHunting() {
        for (double speed : new double[]{175, 220, 280, 400})
            for (double arm : new double[]{0, 3})
                for (boolean rudder : new boolean[]{false, true})
                    for (int angle : new int[]{-12, -6, -3, 3, 6, 12})
                        converge(speed, arm, rudder, angle);
    }

    @Test public void rudderBrakesDuringOvershootOrReversalWithoutLearningTrim() {
        CraftRateServo servo = new CraftRateServo();
        for (int sign : new int[]{-1, 1}) {
            double measured = .36 * sign;
            double overrun = servo.maneuver(.25 * sign, measured, .22, 1, .5, 80, 0, 15, true);
            double reversal = servo.maneuver(-.25 * sign, measured, .22, 1, .5, 80, 0, 15, true);
            double key = servo.maneuver(-.25 * sign, measured, .22, 1, .42, 80, 0, 15, false);
            assertTrue(overrun * sign < -.04);
            assertTrue(reversal * sign < key * sign);
            assertEquals(-.61 * .22, key * sign, 1e-9);
            assertEquals(0, servo.trim(), 0);
        }
    }

    // 20 Hz fixture with quadratic control authority and implicit angular drag.
    private static void converge(double speed, double arm, boolean rudder, int degrees) {
        CraftRateServo servo = new CraftRateServo();
        double pressure = speed * speed / 6400;
        double surface = rudder ? 15 : 12;
        double drag = 1 + 16 * pressure * arm / (speed * toRadians(surface));
        double p = FlightLaw.highSpeedAuthority(speed, true);
        double s = FlightLaw.highSpeedAuthority(speed, false);
        double step = rudder ? .19 : .24;
        double error = toRadians(degrees), rate = 0, output = 0;
        for (int tick = 1; tick <= 80; tick++) {
            CraftAxes aim = rudder ? yaw(error) : pitch(error);
            CraftAxes demand = CraftAttitude.commanded(aim, 0, 1, p, s, 1);
            double target = rudder ? demand.yaw() : demand.pitch();
            double control = servo.maneuver(target, rate, rudder ? .22 : .20,
                    CraftRateServo.feedbackScale(speed), rudder ? .5 * s : .9 * p, speed, arm, surface, true);
            output = FlightLaw.approach(output, control, step, step);
            double assist = FlightLaw.assistRate(target, rate, rudder ? .35 : .75, true) * .75 * (rudder ? s : p);
            rate = (rate + .05 * (16 * pressure * output + assist)) / (1 + .05 * drag);
            error -= .05 * rate;
            assertTrue(toDegrees(error) * signum(degrees) > -.15);
            if (tick >= 20) assertTrue(abs(toDegrees(error)) < 2.2);
            if (tick >= 40) assertTrue(abs(toDegrees(error)) < .5);
            if (tick >= 60) assertTrue(abs(toDegrees(rate)) < .25);
        }
    }
}
