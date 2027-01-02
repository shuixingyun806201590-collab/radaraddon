package com.yourname.radaraddon.vehicle.wheel;

import org.junit.After;
import org.junit.Test;
import static org.junit.Assert.*;

/** Each string is one row moving into the obstacle, with X across the hull. */
public class GiantBreachTest implements TrackCrushWorld {
    private static final long SHIP = 703076;
    private static final WheelVec FORWARD = new WheelVec(0,0,1);
    private final TrackCrushQueue queue = TrackCrushQueue.forShip(SHIP);
    private String[] rows;
    private String above = "";

    @After public void release() { TrackCrushQueue.forget(SHIP); }

    private char cell(int x, int y, int z) {
        if (x == 0 && z == 0 && y > 0 && y <= above.length()) return above.charAt(y - 1);
        return y == 0 && z >= 0 && z < rows.length && x >= 0 && x < rows[z].length() ? rows[z].charAt(x) : '.';
    }
    @Override public boolean loaded(int x,int y,int z) { return cell(x,y,z) != '?'; }
    @Override public boolean solid(int x,int y,int z) { return loaded(x,y,z) && cell(x,y,z) != '.'; }
    @Override public double top(int x,int y,int z) { return !solid(x,y,z) ? 0 : cell(x,y,z) == 's' ? .5 : 1; }
    @Override public TrackCrushBlock block(int x,int y,int z,int depth) {
        char m = cell(x,y,z);
        boolean light = m == 's' || m == 'a';
        return new TrackCrushBlock(loaded(x,y,z),m=='v',m=='.',m=='w',m=='c',solid(x,y,z),
                m=='h' ? 5 : m=='u' ? -1 : 1.5,light ? 1 : depth,m=='t',m=='p',m=='l',light);
    }

    private WheelBodyState pose(double speed) {
        return new WheelBodyState(WheelVec.ZERO, WheelVec.ZERO, WheelFrame.IDENTITY,
                FORWARD.mul(speed), WheelVec.ZERO, 200000);
    }

    private TrackCrushPlan hit(double speed, boolean giant, boolean pushing, String... map) {
        rows = map;
        var shape = TrackHullShape.of(new int[]{0,0,-1, 1,0,-1, 2,0,-1},0,1,new int[]{0,0,-1,2,0,-1},1);
        var body = pose(speed);
        var face = TrackHullFace.sample(shape, body, this, 100, giant, pushing);
        int n = TrackCrushScan.offerHull(SHIP,body,face,.01,100,giant);
        if (speed >= .08 && giant || speed >= .05 && giant && pushing || speed > .5) assertTrue(n>0);
        return TrackCrushPlan.plan(this,queue,100,queue.drain(),100,1,shape,body);
    }

    @Test public void creepingTrackAndSideScrapeClearOnlyLightFittings() {
        rows = new String[]{"s","a"};
        var body = pose(.1);
        var contact = new WheelContact(true,0,new WheelVec(0,0,-1),new WheelVec(.5,.3,.01));
        var spec = new WheelSpec(1,WheelVec.ZERO,FORWARD,WheelKind.TRACK_GIANT,null,WheelCommand.FREE,1,0);
        assertEquals(1,TrackCrushScan.offer(SHIP,body,new WheelSpec[]{spec},new WheelContact[]{contact},.01,100));
        var plan = TrackCrushPlan.plan(this,queue,100,queue.drain(),100,1,null,body);
        assertEquals(1,plan.breaks.size());
        assertTrue(plan.giantBreak(plan.breaks.get(0)));
        assertTrue(plan.impulse[5] > .099);
        var side = new WheelBodyState(WheelVec.ZERO, WheelVec.ZERO, WheelFrame.IDENTITY, new WheelVec(.1,0,2), WheelVec.ZERO, 200000);
        var scrape = TrackCrush.candidate(side, new WheelVec(.01,.5,1.5),new WheelVec(-1,0,0),0,.01,101,true);
        assertTrue(queue.offer(scrape));
        assertEquals(1,TrackCrushPlan.plan(this,queue,101,queue.drain(),101,1,null,side).breaks.size());
    }

    @Test public void throttleAllowsLowSpeedBreachOnFragileAndMasonry() {
        assertTrue(hit(.1,false,true,"sa").breaks.isEmpty());
        assertTrue(hit(.05,true,false,"sa").breaks.isEmpty());
        assertTrue(hit(.019,true,true,"sa").breaks.isEmpty());
        var plan = hit(.05,true,true,"sa#");
        assertEquals(3,plan.breaks.size());
    }

    @Test public void giantTankBitesThroughThickWellAndTerrainBackedFoundation() {
        // 4-block-deep stone brick well at low speed (0.1 m/s) bites layers instead of stalling.
        var well = hit(.1,true,true,"###","###","###","###");
        assertTrue(well.breaks.size() >= 3);
        queue.prune(200);
        // Stone brick wall backed directly by a 2-layer dirt/grass hill still breaks the front stone brick without touching terrain.
        var backed = hit(.1,true,true,"###","ttt","ttt");
        assertEquals(3,backed.breaks.size());
        for (int[] p : backed.breaks) assertEquals(0, p[2]);
    }

    @Test public void blockedColumnDoesNotVetoNeighboursOrAllowBoost() {
        for (char m : "cvwpuh".toCharArray()) {
            queue.prune(200);
            var plan = hit(.1,true,false,"s"+m+"a");
            assertEquals(2,plan.breaks.size());
            assertTrue(plan.held);
            assertNull(plan.impulse);
            for (int[] p : plan.breaks) assertNotEquals(1,p[0]);
        }
    }

    @Test public void floorBackedMasonryOnlyLosesTheFrontLayerAndTerrainStays() {
        var plan = hit(.1,true,false,"#tt","#tt","#t","#t","#t","#t","#t");
        assertEquals(1,plan.breaks.size());
        assertEquals(0,plan.breaks.get(0)[0]);
        assertEquals(0,plan.breaks.get(0)[2]);
        assertTrue(plan.held);
        queue.prune(200);
        assertTrue(hit(20,true,false,"t","t").breaks.isEmpty());
        queue.prune(200);
        assertTrue(hit(20,true,false,"#","#","#","#","#","#","?").breaks.isEmpty());
    }

    @Test public void onlyContinuousLogsCanFallBeyondTheContactHeight() {
        above = "#########";
        var wall = hit(3,true,false,"#");
        assertEquals(1,wall.breaks.size());
        assertEquals(0,wall.breaks.get(0)[1]);
        queue.prune(200);
        above = "ll#ll";
        var tree = hit(3,true,false,"l");
        assertEquals(3,tree.breaks.size());
        for (int[] p : tree.breaks) assertTrue(p[1] >= 0 && p[1] <= 2);
    }

    @Test public void ordinaryTracksStillRequireTheWholeSection() {
        assertTrue(hit(3,false,false,"#c#").breaks.isEmpty());
        queue.prune(200);
        var plan = hit(3,false,false,"###");
        assertEquals(3,plan.breaks.size());
        for (int[] p : plan.breaks) assertFalse(plan.giantBreak(p));
    }
}
