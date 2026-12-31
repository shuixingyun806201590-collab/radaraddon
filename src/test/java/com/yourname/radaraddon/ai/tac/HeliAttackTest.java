package com.yourname.radaraddon.ai.tac;

import org.junit.Test;
import static org.junit.Assert.*;

public class HeliAttackTest {
    private static HeliPicture contact() {
        HeliPicture p = new HeliPicture();
        p.pos = new TacV(0,60,0);
        p.hasTarget = p.landTarget = p.los = true;
        p.tpos = new TacV(0,1,150);
        return p;
    }

    @Test public void walkClosesAfterFiftyTicks() {
        var p = contact();
        var first = HeliPlanner.sweep(p.pos,p.tpos,0);
        assertEquals(2.5, first.z - p.tpos.z, 1e-8);
        assertEquals(3.5, Math.abs(HeliPlanner.sweep(p.pos,p.tpos,.625).x), 1e-8);
        assertEquals(0, first.sub(HeliPlanner.sweep(p.pos,p.tpos,2.5)).len(), 1e-8);
    }

    @Test public void noExternalStoresStillFliesAttackCycle() {
        var p = contact();
        var m = new HeliMemory();
        p.pitch = Math.atan2(-59,150);
        var hover = HeliPlanner.plan(p,m);
        assertEquals(HeliMode.HOVER, hover.mode);
        assertTrue(hover.vel.flat().len() >= 7.9);
        assertTrue(hover.fireGun);
        p.t = 7.1;
        assertEquals(HeliMode.RUN, HeliPlanner.plan(p,m).mode);
        p.pos = new TacV(0,40,80);
        p.t = 9;
        assertEquals(HeliMode.BREAK, HeliPlanner.plan(p,m).mode);
        p.pos = new TacV(450,100,100);
        p.t = 18;
        assertEquals(HeliMode.TRANSIT, HeliPlanner.plan(p,m).mode);
        assertEquals(1, m.passes);
        assertEquals(Math.PI/2, Math.abs(HeliPlanner.wrap(m.runBearing - m.standBearing)), 1e-8);
    }

    @Test public void flightContinuesAcrossMultiplePasses() {
        var p = contact();
        var m = new HeliMemory();
        var body = new HeliBody(p.pos,TacV.ZERO,0,0);
        int firing = 0;
        for (int tick = 0; tick < 3200; tick++) {
            p.t = tick / 20.0;
            p.pos = body.pos;
            p.vel = body.vel;
            p.agl = p.aglAhead = body.pos.y;
            p.pitch = body.pitch;
            p.yaw = body.yaw;
            var c = HeliPlanner.plan(p,m);
            if (c.fireGun) firing++;
            if (c.mode == HeliMode.BREAK) assertFalse(c.fireGun);
            body.step(c.vel,c.yaw,c.pitch);
            assertTrue(body.pos.finite() && body.pos.y > 12);
        }
        assertTrue(m.passes >= 3 && firing > 500);
    }

    @Test public void blockedSightOrbitsAndClimbs() {
        var p = contact();
        var m = new HeliMemory();
        p.los = false;
        HeliPlanner.plan(p,m);
        p.t = 3.6;
        var c = HeliPlanner.plan(p,m);
        assertTrue(Math.abs(c.vel.x) > 35 && c.vel.y > 0);
        assertFalse(c.fireGun);
        p.los = true;
        HeliPlanner.plan(p,m);
        assertTrue(Double.isNaN(m.blockedSince));
    }
}
