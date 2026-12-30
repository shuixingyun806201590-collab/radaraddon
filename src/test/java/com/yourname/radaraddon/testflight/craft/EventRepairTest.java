package com.yourname.radaraddon.testflight.craft;

import org.junit.Test;
import static org.junit.Assert.*;

public class EventRepairTest {
    @Test public void serviceResetsBothActualAndSimulatedLoss() {
        var d=new DistressWindow();
        d.sample(10,1000);
        d.damage(11,.56);
        assertTrue(d.sample(11,400));
        d.clear();
        assertFalse(d.recent(11));
        d.damage(12,.01);
        assertFalse(d.sample(12,400));
        d.damage(13,.55);
        assertTrue(d.sample(13,400));
    }
}
