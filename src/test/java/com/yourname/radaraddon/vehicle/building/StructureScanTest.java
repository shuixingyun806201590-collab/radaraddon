package com.yourname.radaraddon.vehicle.building;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import org.junit.Test;
import static com.yourname.radaraddon.vehicle.building.StructureScan.*;
import static org.junit.Assert.*;

public class StructureScanTest {
    private final Map<Long,Integer> world=new HashMap<>();
    private int reads;

    private int cell(int x,int y,int z) {
        reads++;
        return world.getOrDefault(key(x,y,z),AIR);
    }

    private StructureScan run(int x,int y,int z,int budget) {
        var scan=new StructureScan(x,y,z);
        int initial=reads;
        assertFalse(scan.step(this::cell,0));
        assertEquals(initial,reads);
        for (;;) {
            int before=reads;
            boolean done=scan.step(this::cell,budget);
            assertEquals(reads-before,scan.used());
            assertTrue(scan.used()<=budget);
            assertTrue(reads-initial<=32768);
            if (done) return scan;
            assertTrue(scan.used()>0 && scan.clusters().isEmpty());
        }
    }

    @Test public void intactWallSupportsUpperFloorAndRoofUntilFootIsLost() {
        world.put(key(0,0,0),SOLID);
        for (int y=1;y<=6;y++) world.put(key(0,y,0),WALL);
        for (int y:new int[]{3,6})
            for (int x=-1;x<=1;x++)
                for (int z=-1;z<=1;z++) world.putIfAbsent(key(x,y,z),PART);
        assertTrue(run(0,2,0,3).clusters().isEmpty());
        assertTrue(run(1,6,1,4).clusters().isEmpty());
        // A long 5-block cantilever beyond SUPPORT_RADIUS must detach even when the pillar stands.
        for (int x=2;x<=5;x++) world.put(key(x,6,0),PART);
        assertFalse(run(5,6,0,4).clusters().isEmpty());
        for (int x=2;x<=5;x++) world.remove(key(x,6,0));
        world.remove(key(0,1,0));
        var fallen=run(0,2,0,3);
        assertEquals(1,fallen.clusters().size());
        var fragment=fallen.clusters().get(0);
        assertEquals(21,fragment.size());
        assertEquals(.5,fragment.cx(),1e-7);
        assertEquals(.5,fragment.cz(),1e-7);
        assertEquals(21*3,fragment.relative(-1,2,-1).length);
        assertEquals(0,fallen.continuation().length);
        assertArrayEquals(fragment.blocks(),run(0,2,0,2048).clusters().get(0).blocks());
    }

    @Test public void lateralAnchorsBraceNearbyCellsAndOnlyAnIntactBaseSupportsAHighWall() {
        for (int y=1;y<=22;y++) world.put(key(0,y,0),WALL);
        world.put(key(1,1,0),SOLID);
        assertTrue(run(0,1+SUPPORT_RADIUS,0,4).clusters().isEmpty());
        var upper=run(0,22,0,4).clusters().get(0);
        assertEquals(22-1-SUPPORT_RADIUS,upper.size());
        for (long p:upper.blocks()) assertTrue(y(p)>1+SUPPORT_RADIUS);
        world.put(key(0,0,0),SOLID);
        assertTrue(run(0,22,0,4).clusters().isEmpty());
        world.remove(key(0,8,0));
        assertEquals(14,run(0,22,0,4).clusters().get(0).size());
    }

    @Test public void adjacentUnknownBoundaryStopsWithoutPartialOutput() {
        for (int i=0;i<14;i++) world.put(key(i,4,0),PART);
        world.put(key(14,4,0),UNKNOWN);
        var stopped=run(0,4,0,1);
        assertTrue(stopped.clusters().isEmpty());
        assertEquals(0,stopped.continuation().length);
    }

    @Test public void solidAnchorsAndExcludedNeighborsAreNeverRemoved() {
        for (int x=0;x<20;x++) world.put(key(x,0,0),PART);
        world.put(key(0,-1,0),SOLID);
        world.put(key(19,0,1),EXCLUDED);
        world.put(key(19,0,-1),EXCLUDED);
        assertTrue(run(SUPPORT_RADIUS,0,0,8).clusters().isEmpty());
        assertTrue(run(19,0,1,8).clusters().isEmpty());
        assertTrue(run(0,-1,0,8).clusters().isEmpty());
        var fragment=run(19,0,0,8).clusters().get(0);
        assertEquals(19-SUPPORT_RADIUS,fragment.size());
        for (long p:fragment.blocks()) {
            assertEquals(PART,(int)world.get(p));
            assertTrue(x(p)>SUPPORT_RADIUS);
        }
    }

    @Test public void smallLooseCellsRemainAvailableForOrdinaryBreakage() {
        for (int i=0;i<5;i++) world.put(key(-9,-62+i,4),PART);
        var part=run(-9,-62,4,2).clusters().get(0);
        assertEquals(MIN_BLOCKS-1,part.size());
        for (long p:part.blocks()) {
            assertEquals(-9,x(p)); assertEquals(4,z(p));
            assertTrue(y(p)>=-62 && y(p)<-57);
        }
    }

    @Test public void detachedSlabIsConsumedInDisjointConnectedWaves() {
        for (int x=-13;x<13;x++) for (int z=-9;z<12;z++) world.put(key(x,80,z),PART);
        var pending=new ArrayDeque<Long>();
        pending.add(key(0,80,0));
        var taken=new HashSet<Long>();
        int waves=0;
        while (!pending.isEmpty()) {
            long seed=pending.remove();
            if (!world.containsKey(seed)) continue;
            var scan=run(x(seed),y(seed),z(seed),64);
            assertEquals(1,scan.clusters().size());
            var piece=scan.clusters().get(0);
            assertTrue(piece.size()>0 && piece.size()<=MAX_BLOCKS);
            var connected=new HashSet<Long>();
            for (long p:piece.blocks()) {
                assertTrue(p==seed || connected.contains(key(x(p)+1,y(p),z(p))) || connected.contains(key(x(p)-1,y(p),z(p)))
                        || connected.contains(key(x(p),y(p),z(p)+1)) || connected.contains(key(x(p),y(p),z(p)-1)));
                connected.add(p);
                assertTrue(taken.add(p));
                assertEquals(PART,(int)world.remove(p));
            }
            for (long p:scan.continuation()) {
                assertTrue(world.containsKey(p));
                pending.add(p);
            }
            waves++;
        }
        assertTrue(waves>=4);
        assertTrue(world.isEmpty());
        assertEquals(26*21,taken.size());
    }
}
