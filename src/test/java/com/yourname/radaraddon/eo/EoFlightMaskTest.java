package com.yourname.radaraddon.eo;

import com.yourname.radaraddon.sensor.AirframeGraph;
import org.junit.Test;

import static org.junit.Assert.*;

public class EoFlightMaskTest {
    @Test public void onlyNearAttachmentsOnSameAssemblyAreTransparent() {
        AirframeGraph ships = new AirframeGraph();
        ships.link(7, 8);
        ships.link(8, 9);
        long[] members = ships.members(7);
        assertTrue(OpticalVisibilityRules.ignoreMount(AirframeGraph.contains(members, 9), true, 9));
        assertFalse(OpticalVisibilityRules.ignoreMount(AirframeGraph.contains(members, 10), true, 9));
        assertFalse(OpticalVisibilityRules.ignoreMount(true, false, 4));
        assertFalse(OpticalVisibilityRules.ignoreMount(true, true, 145));
        assertEquals(OpticalVisibility.BLOCKED, OpticalVisibilityRules.surface(7,7,true,OpticalVisibility.CLEAR));
        assertEquals(OpticalVisibility.BLOCKED, OpticalVisibilityRules.surface(0,7,true,OpticalVisibility.BLOCKED));
    }
}
