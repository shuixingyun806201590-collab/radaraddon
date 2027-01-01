package com.yourname.radaraddon.vehicle.building;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;
import static com.yourname.radaraddon.vehicle.building.StructureScan.*;
import static org.junit.Assert.*;

public class StructureScheduleTest implements StructureSite {
    private final Set<Long> blocks=new HashSet<>();
    private final List<Integer> batches=new ArrayList<>();
    private final StructureSchedule jobs=new StructureSchedule();
    private int reads;

    @Override public int cell(int x,int y,int z) {
        reads++;
        return blocks.contains(key(x,y,z))?WALL:AIR;
    }

    @Override public boolean detach(StructureCluster cut,long impact) {
        for (long p:cut.blocks()) assertTrue(blocks.remove(p));
        batches.add(cut.size());
        return true;
    }

    private void plate(int ox,int width,int length) {
        for (int x=0;x<width;x++) for (int z=0;z<length;z++) blocks.add(key(ox+x,1,z));
        jobs.breach(this,key(ox,0,0),0);
    }

    @Test public void noDoubleSpendWhenSeveralDimensionsShareTick() {
        var second=new StructureScheduleTest();
        plate(0,12,12);
        second.plate(0,12,12);
        jobs.breach(second,key(0,0,0),0);
        jobs.tick(5,0);
        jobs.tick(5,0);
        assertEquals(1,batches.size()+second.batches.size());
        jobs.tick(6,1);
        assertEquals(2,batches.size()+second.batches.size());
        assertTrue(blocks.isEmpty() && second.blocks.isEmpty());
    }

    @Test public void independentClusterAndActiveCapsDeferWholeJobs() {
        for (int i=0;i<6;i++) plate(i*30,3,2);
        jobs.tick(5,24);
        assertEquals(0,reads);
        jobs.tick(6,23);
        assertEquals(1,batches.size());
        jobs.tick(7,0);
        assertEquals(4,batches.size());
        jobs.tick(8,0);
        assertEquals(6,batches.size());
    }

    @Test public void breachDelayAndSecondarySlices() {
        plate(0,18,12);
        jobs.breach(this,key(0,0,0),0);
        assertEquals(5,jobs.size());
        jobs.tick(1,0);
        assertTrue(batches.isEmpty());
        jobs.tick(2,0);
        assertEquals(1,batches.size());
        for (int i=3;i<=5;i++) jobs.tick(i,1);
        assertEquals(1,batches.size());
        for (int i=6;i<=30;i++) jobs.tick(i,1);
        assertTrue(batches.size()>1);
        assertTrue(blocks.isEmpty());
        assertEquals(0,jobs.size());
    }

    @Test public void boundedSearchAndWorldCleanup() {
        for (int i=0;i<1000;i++) jobs.breach(this,key(i*8,0,0),5);
        assertEquals(StructureSchedule.MAX_PENDING,jobs.size());
        jobs.tick(30,0);
        assertTrue(reads>0 && reads<=StructureSchedule.READS_PER_TICK);
        jobs.unload(this);
        assertEquals(0,jobs.size());
        plate(0,8,8);
        jobs.clear();
        jobs.tick(50,0);
        assertTrue(batches.isEmpty());
    }

    @Test public void largeVolumeResumesWithoutBurstOrPartialCommit() {
        for (int x=-15;x<=15;x++) for (int y=1;y<=22;y++) for (int z=-15;z<=15;z++)
            blocks.add(key(x,y,z));
        jobs.breach(this,key(0,0,0),0);
        int count=0;
        for (int i=2;i<14;i++) {
            reads=0;
            jobs.tick(i,0);
            assertTrue(reads<=StructureSchedule.READS_PER_TICK);
            if (reads>0) count++;
        }
        assertTrue(count>1);
        for (int n:batches) assertTrue(n<=MAX_BLOCKS);
    }
}
