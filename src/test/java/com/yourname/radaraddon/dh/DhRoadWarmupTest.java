package com.yourname.radaraddon.dh;

import com.yourname.radaraddon.dhground.DhGroundObjectPrepareBackend;
import com.yourname.radaraddon.dhground.DhGroundObjectPrepareQueue;
import com.yourname.radaraddon.worldgen.continent.RoadWarmupFixture;
import net.minecraft.nbt.CompoundTag;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.Assert.*;

public class DhRoadWarmupTest {
    private static final UUID HOLDER = new UUID(42,9);

    @Test public void bridgeAndHighwayLeadTheLocalBandThenAllRoadsReachTheViewLimit() {
        var roads=RoadWarmupFixture.network();
        var watch=new DhPoiWatch(null,null,1536,0);
        watch.x=watch.z=8;
        var progress=new DhRoadProgress();
        var expected=new HashSet<Long>();
        for(int x=-100;x<=100;x++)for(int z=-100;z<=100;z++){
            if(watch.contains(x*16+8,z*16+8,11.314) && roads.roadPriority(x,z)>=0)
                expected.add(DhPoiUpdates.key(x,z));
        }
        assertEquals(0,roads.roadPriority(5,-4));
        assertEquals(1,roads.roadPriority(3,2));
        assertEquals(2,roads.roadPriority(-94,0));
        assertEquals(3,roads.roadPriority(94,0));
        var order=new ArrayList<Long>();
        for(int tick=0;tick<1000 && !expected.isEmpty();tick++){
            long key=watch.roads.next(watch.x,watch.z,watch.radius,tick,roads,progress);
            if(key==DhRoadCursor.NONE)continue;
            assertTrue("duplicate or out of range "+key,expected.remove(key));
            progress.mark(key);
            order.add(key);
        }
        assertTrue("missing "+expected,expected.isEmpty());
        long first=order.get(0);
        assertEquals(0,roads.roadPriority(DhPoiUpdates.x(first),DhPoiUpdates.z(first)));
        int highway=order.indexOf(DhPoiUpdates.key(3,2));
        int branch=order.indexOf(DhPoiUpdates.key(0,0));
        assertTrue(highway>0 && highway<branch);
        assertTrue(branch<order.indexOf(DhPoiUpdates.key(-94,0)));
        assertTrue(branch<order.indexOf(DhPoiUpdates.key(94,0)));
        assertFalse(progress.has(DhPoiUpdates.key(96,0)));
        assertEquals(DhRoadCursor.NONE,watch.roads.next(8,8,1536,1001,roads,progress));
        // Moving to the far end wakes a scanned cursor without waiting for its next cycle.
        assertEquals(DhPoiUpdates.key(96,0),watch.roads.next(1544,8,1536,1002,roads,progress));
    }

    @Test public void savedProgressSkipsAcceptedChunksButRetriesAnInterruptedOne() {
        var roads=RoadWarmupFixture.network();
        var cursor=new DhRoadCursor();
        var progress=new DhRoadProgress();
        long sent=cursor.next(8,8,512,0,roads,progress);
        assertNotEquals(DhRoadCursor.NONE,sent);
        progress.mark(sent);
        progress.mark(DhPoiUpdates.key(-71,-82));
        assertTrue(progress.isDirty());
        progress.setDirty(false);
        progress.mark(sent);
        assertFalse(progress.isDirty());
        long interrupted=cursor.next(8,8,512,1,roads,progress);
        assertNotEquals(DhRoadCursor.NONE,interrupted);
        var restored=DhRoadProgress.load(progress.save(new CompoundTag()));
        assertEquals(2,restored.size());
        assertTrue(restored.has(sent));
        assertTrue(restored.has(DhPoiUpdates.key(-71,-82)));
        assertFalse(restored.has(interrupted));
        assertFalse(restored.isDirty());
        var resume=new DhRoadCursor();
        for(int tick=0;tick<100;tick++){
            long next=resume.next(8,8,512,tick,roads,restored);
            assertNotEquals(sent,next);
            if(next==interrupted)return;
        }
        fail("Interrupted chunk was skipped");
    }

    @Test public void onlyAcceptedCurrentRoadRevisionsAdvanceProgress() {
        var updates=new DhPoiUpdates();
        var progress=new DhRoadProgress();
        updates.acceptedRoad=progress::mark;
        try(var access=new DhPoiDhAccess(null,()->0L,1,100,100,10)){
            updates.road(-4,6,0,false);
            var edit=updates.next(10);
            var failed=new DhPoiPublishHandle(1);
            updates.submitted(edit,failed);
            failed.running();
            updates.poll(access,11);
            assertEquals(0,progress.size());
            failed.finish(DhPoiPublishState.FAILED,"rejected");
            updates.poll(access,12);
            assertFalse(updates.published(-4,6));
            assertEquals(0,progress.size());
            assertSame(edit,updates.next(52));
            var stale=new DhPoiPublishHandle(2);
            updates.submitted(edit,stale);
            updates.road(-4,6,53,true);
            stale.finish(DhPoiPublishState.SUBMITTED_UNCONFIRMED,"accepted old revision");
            updates.poll(access,54);
            assertFalse(updates.published(-4,6));
            assertEquals(0,progress.size());
            assertSame(edit,updates.next(94));
            var current=new DhPoiPublishHandle(3);
            updates.submitted(edit,current);
            current.finish(DhPoiPublishState.SUBMITTED_UNCONFIRMED,"accepted");
            updates.poll(access,95);
            assertTrue(updates.published(-4,6));
            assertTrue(progress.has(DhPoiUpdates.key(-4,6)));
            updates.changed(10,10,96);
            var city=new DhPoiPublishHandle(4);
            updates.submitted(updates.next(106),city);
            city.finish(DhPoiPublishState.SUBMITTED_UNCONFIRMED,"city");
            updates.poll(access,107);
            assertEquals(1,progress.size());
        }
    }

    private static final class Backend implements DhGroundObjectPrepareBackend<DhPoiWorld> {
        boolean visible=true, announced;
        double mspt=20;
        long now;
        final HashSet<Long> tickets=new HashSet<>();
        CompletableFuture<Boolean> future;
        public boolean wanted(DhPoiWorld world,int x,int z){return visible;}
        public boolean captured(DhPoiWorld world,int x,int z){return world.updates.releasable(x,z,now);}
        public double millisPerTick(DhPoiWorld world){return mspt;}
        public CompletableFuture<Boolean> acquire(DhPoiWorld world,int x,int z,long ticket,boolean actualWorld){
            assertTrue(actualWorld);
            assertTrue(tickets.add(ticket));
            announced=false;
            return future=new CompletableFuture<>();
        }
        public void ready(DhPoiWorld world,int x,int z,long tick){
            if(!announced)world.updates.changed(x,z,tick);
            announced=true;
        }
        public void release(DhPoiWorld world,int x,int z,long ticket){assertTrue(tickets.remove(ticket));}
        public void failure(DhPoiWorld world,int x,int z,Throwable cause){throw new AssertionError(cause);}
    }

    @Test public void pressureDefersFullAndTheUnheldTicketExpiresAfterSubmissionGrace() {
        var backend=new Backend();
        var queue=new DhGroundObjectPrepareQueue<>(backend);
        var world=new DhPoiWorld(null);
        var progress=new DhRoadProgress();
        world.updates.acceptedRoad=progress::mark;
        backend.mspt=32;
        assertTrue(queue.offer(world,5,-4,Double.MAX_VALUE,0,HOLDER));
        queue.tick(0,1,30);
        assertEquals(1,queue.pendingCount());
        assertTrue(backend.tickets.isEmpty());
        backend.mspt=20;
        queue.tick(1,1,30);
        assertEquals(1,backend.tickets.size());
        assertFalse(queue.holdsReady(world,5,-4,HOLDER,1));
        backend.future.complete(true);
        queue.tick(2,1,30);
        assertTrue(queue.holdsReady(world,5,-4,HOLDER,2));
        assertTrue(world.updates.road(5,-4,2,false));
        queue.releaseOwner(world,5,-4,HOLDER);
        assertFalse(queue.holdsReady(world,5,-4,HOLDER,2));
        assertEquals(0,progress.size());
        try(var access=new DhPoiDhAccess(null,()->0L,1,100,100,10)){
            var handle=new DhPoiPublishHandle(1);
            world.updates.submitted(world.updates.next(12),handle);
            handle.finish(DhPoiPublishState.SUBMITTED_UNCONFIRMED,"accepted");
            world.updates.poll(access,13);
        }
        assertTrue(progress.has(DhPoiUpdates.key(5,-4)));
        backend.mspt=90;
        backend.now=13+DhPoiUpdates.GRACE_TICKS-1;
        queue.tick(backend.now,1,30);
        assertEquals(1,queue.activeCount());
        queue.tick(++backend.now,1,30);
        assertEquals(0,queue.activeCount());
        assertTrue(backend.tickets.isEmpty());
    }

    @Test public void oneGenerationSlotCanHoldBothCurveEndsAndABoundarySupportThenRetireAll() {
        var world=new DhPoiWorld(null);
        var backend=new Backend();
        var queue=new DhGroundObjectPrepareQueue<>(backend);
        // Even a server configured for one generation job can finish this three-chunk window.
        for(int x=0;x<3;x++){
            assertTrue(queue.offer(world,x,0,Double.MAX_VALUE,2*x,HOLDER));
            queue.tick(2*x,1,30);
            assertEquals(1,queue.inFlightCount());
            assertEquals(x+1,backend.tickets.size());
            assertTrue(backend.future.complete(true));
            queue.tick(2*x+1,1,30);
            assertEquals(0,queue.inFlightCount());
            for(int k=0;k<=x;k++) assertTrue(queue.holdsReady(world,k,0,HOLDER,2*x+1));
        }
        for(int x=2;x>=0;x--) queue.releaseOwner(world,x,0,HOLDER);
        backend.mspt=80;
        queue.tick(6,1,30);
        for(long tick=7;tick<=250;tick++) queue.tick(tick,1,30);
        assertTrue(backend.tickets.isEmpty());
        assertEquals(0,queue.activeCount());
        assertEquals(0,queue.pendingCount());
    }

    @Test public void cancelledWatcherDroppedHolderAndReloadReleaseAllTicketsExactlyOnce() {
        var world=new DhPoiWorld(null);
        var backend=new Backend();
        var queue=new DhGroundObjectPrepareQueue<>(backend);
        world.roads.tick(world,List.of(),4,true);
        assertEquals("0/idle",world.roads.status());
        for(int i=0;i<3;i++){
            backend.visible=true;
            assertTrue(queue.offer(world,-94,0,Double.MAX_VALUE,10*i,HOLDER));
            queue.tick(10*i,1,30);
            assertEquals(1,backend.tickets.size());
            if(i==0){
                backend.visible=false;
                queue.tick(1,1,30);
            }else if(i==1){
                queue.releaseOwner(world,-94,0,HOLDER);
            }else{
                assertTrue(queue.offer(world,94,0,Double.MAX_VALUE,20,HOLDER));
                world.updates.acceptedRoad=new DhRoadProgress()::mark;
                world.roads.close(world);
                assertNull(world.updates.acceptedRoad);
                queue.closeWorld(world);
            }
            assertTrue(backend.future.isCancelled());
            assertTrue(backend.tickets.isEmpty());
            assertEquals(0,queue.pendingCount());
            assertEquals(0,queue.activeCount());
            queue.clear();
        }
    }
}
