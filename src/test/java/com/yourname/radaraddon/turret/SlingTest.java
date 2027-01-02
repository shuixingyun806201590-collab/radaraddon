package com.yourname.radaraddon.turret;

import org.junit.Test;
import static org.junit.Assert.*;

public class SlingTest {
    @Test public void upwardTensionAndActualLiftBothPreventDocking() {
        assertTrue(TurretSoftLift.ascending(true,0,0));
        assertTrue(TurretSoftLift.ascending(false,.021,0));
        assertTrue(TurretSoftLift.ascending(false,0,.021));
        assertFalse(TurretSoftLift.ascending(false,-.5,-.5));
    }
}
