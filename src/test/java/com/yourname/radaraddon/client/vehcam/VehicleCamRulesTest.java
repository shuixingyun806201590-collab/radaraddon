package com.yourname.radaraddon.client.vehcam;

import org.junit.Test;

import static com.yourname.radaraddon.client.vehcam.VehicleCamRules.*;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class VehicleCamRulesTest {
    private static final double EPS = 1e-12;

    @Test public void giantCabAndChaseShakeDropByAtLeastSeventyPercent() {
        assertTrue(roadLimit(true, false) <= .78 * .30);
        assertTrue(roadLimit(true, true) <= .40 * .30);
        checkDrive(true, false, .20);
        checkDrive(true, true, .10);
    }

    @Test public void ordinaryTracksKeepTheirCabAndChaseResponse() {
        checkDrive(false, false, .30);
        checkDrive(false, true, .10);
    }

    private static void checkDrive(boolean giant, boolean chase, double limit) {
        assertEquals(limit, roadLimit(giant, chase), EPS);
        assertEquals(0, driveBump(giant, chase, 0, 0, 0), EPS);
        assertEquals(.04 * limit, driveBump(giant, chase, 0, 0, 1), EPS);
        assertEquals(.24 * limit, driveBump(giant, chase, 0, .5, 0), EPS);
        assertEquals(.56 * limit, driveBump(giant, chase, 4, .5, .5), EPS);
        assertEquals(.60 * limit, driveBump(giant, chase, 8, 0, 0), EPS);
        assertEquals(.60 * limit, driveBump(giant, chase, 20, 0, 0), EPS);
        assertEquals(limit, driveBump(giant, chase, 20, 8, 1), EPS);
        assertEquals(0, driveBump(giant, chase, -1, -1, -1), EPS);
        assertEquals(0, driveBump(giant, chase, Double.NaN, Double.NaN, Double.NaN), EPS);
    }

    @Test public void passByKeepsSpeedRampAndSmoothDistanceFalloff() {
        checkPassBy(true, 36, .90, 4);
        checkPassBy(false, 14, .18, 7);
    }

    private static void checkPassBy(boolean giant, double radius, double peak, double ramp) {
        double full = .4 + ramp;
        assertEquals(0, groundBump(giant, .4, 0), EPS);
        assertEquals(peak * .25, groundBump(giant, .4 + .25 * ramp, 0), EPS);
        assertEquals(peak, groundBump(giant, full, 0), EPS);
        assertEquals(peak, groundBump(giant, 20, 0), EPS);
        assertEquals(peak * .84375, groundBump(giant, full, radius * .25), EPS);
        assertEquals(peak * .25, groundBump(giant, .4 + .5 * ramp, radius * .5), EPS);
        assertEquals(peak * .15625, groundBump(giant, full, radius * .75), EPS);
        assertEquals(0, groundBump(giant, full, radius), EPS);
        assertEquals(0, groundBump(giant, full, radius + 1), EPS);
        assertEquals(0, groundBump(giant, full, Double.NaN), EPS);
    }

    @Test public void standingOnGiantTracksQuartersOnlyTheSupportingVehiclesPulse() {
        for (boolean chase : new boolean[]{false, true}) {
            double own = giantBump(.90, chase, 17, 17);
            assertEquals(chase ? .10 : .20, own, EPS);
            assertEquals(.08, giantBump(.32, chase, 17, 17), EPS);
            assertEquals(.90, giantBump(.90, chase, 17, 0), EPS);
            assertEquals(.90, giantBump(.90, chase, 0, 0), EPS);
            assertEquals(.90, giantBump(.90, chase, -1, -1), EPS);
            double passing = giantBump(groundBump(true, 8, 18), chase, 23, 17);
            assertEquals(.45, passing, EPS);
            assertEquals(chase ? .55 : .65, own + passing, EPS);
        }
    }
}
