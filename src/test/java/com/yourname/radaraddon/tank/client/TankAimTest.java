package com.yourname.radaraddon.tank.client;

import org.junit.Test;
import static org.junit.Assert.*;

public class TankAimTest {
    @Test public void independentSearchAndDesignation() {
        TankAim aim = new TankAim();
        aim.reset(179, -6);
        aim.freeLook(true);
        aim.turn(40, 20);
        assertEquals(179, aim.yaw(), 0);
        assertEquals(-175, aim.viewYaw(), 1e-4);
        aim.freeLook(false);
        assertEquals(179, aim.viewYaw(), 0);
        aim.toggleScope();
        aim.togglePanorama();
        aim.turn(-100, 80);
        assertEquals(179, aim.yaw(), 0);
        assertEquals(-6, aim.pitch(), 0);
        aim.designate();
        assertEquals(171.5, aim.yaw(), 1e-4);
        assertEquals(0, aim.pitch(), 1e-4);
        aim.turn(90, 10);
        assertEquals(171.5, aim.yaw(), 1e-4);
        aim.togglePanorama();
        assertTrue(aim.scoped());
        assertFalse(aim.panoramic());
        assertEquals(171.5, aim.viewYaw(), 1e-4);
    }

    @Test public void thermalAndMagnificationAreScoped() {
        TankAim aim = new TankAim();
        aim.reset(0, 0);
        aim.cycleChannel();
        assertEquals(TankAim.DAY, aim.channel());
        aim.toggleScope();
        for (int scale : new int[]{2, 6, 12, 2}) {
            aim.advance(1);
            assertEquals(scale, aim.zoomLabel());
            assertEquals(scale, Math.tan(Math.toRadians(35))/Math.tan(Math.toRadians(aim.fieldOfView(70) / 2)), .0001);
            aim.cycleZoom();
        }
        aim.wheel(-1);
        assertEquals(2, aim.zoomLabel());
        aim.cycleChannel();
        assertEquals(TankAim.WHOT, aim.channel());
        aim.cycleChannel();
        assertEquals(TankAim.BHOT, aim.channel());
        aim.toggleScope();
        assertEquals(TankAim.DAY, aim.channel());
        assertEquals(1, aim.zoom(), 0);
    }

    @Test public void handlesCaliberAndRealBoreError() {
        for (int mm : new int[]{105,120,125}) {
            for (int slot = 1; slot <= 4; slot++) assertEquals(mm == 125 || slot < 4, TankAim.accepts(mm, slot));
        }
        assertFalse(TankAim.accepts(0, 1));
        assertTrue(TankAim.ready(Math.cos(Math.toRadians(.59)), 1, 1, false, false));
        assertFalse(TankAim.ready(Math.cos(Math.toRadians(.61)), 1, 1, false, false));
        assertFalse(TankAim.ready(1, 0, 1, false, false));
        assertFalse(TankAim.ready(1, 1, .9, false, false));
        assertFalse(TankAim.ready(1, 1, 1, true, false));
        assertFalse(TankAim.ready(1, 1, 1, false, true));
    }
}
