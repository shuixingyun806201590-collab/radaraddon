package com.yourname.radaraddon.vs2;

import org.junit.Test;
import static org.junit.Assert.*;

public class BlastImpulseTest {
    @Test public void combinedDirectAndSplashAreCappedByResultantAtEveryStepSize() {
        for (double dt : new double[]{1.0/480, 1.0/60, 1.0/20, .2}) {
            for (double kg : new double[]{1, 250, 1500, 25000, 950000}) {
                double magnitude = Math.hypot(360000, 360000);
                double scale = RadarShipForceInducer.blastScale(magnitude, kg, dt);
                assertEquals(Math.min(8, magnitude * .1 / kg), magnitude * scale * dt / kg, 1e-10);
            }
        }
    }

    @Test public void missingMassOrInvalidStepCannotCauseAnUnboundedKick() {
        for (double invalid : new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertEquals(0, RadarShipForceInducer.blastScale(300, invalid, .05), 0);
            assertEquals(0, RadarShipForceInducer.blastScale(300, 100, invalid), 0);
            assertEquals(0, RadarShipForceInducer.blastScale(invalid, 100, .05), 0);
        }
    }
}
