package com.yourname.radaraddon.dh;

import org.junit.Test;
import static org.junit.Assert.*;

public class DhLoadedRoadTest {
    @Test public void delayedWatcherReusesTheSameRevisionAndRealEditsReschedule(){
        DhPoiUpdates q=new DhPoiUpdates();
        assertTrue(q.road(-32,19,0,false));
        assertTrue(q.road(-32,19,5,false));
        assertEquals(1,q.size());
        assertNull(q.next(9));
        var first=q.next(10);
        assertNotNull(first);
        assertTrue(first.loadedRoad);
        assertEquals(1,first.revision);
        assertTrue(q.road(-32,19,10,true));
        assertNull(q.next(19));
        assertSame(first,q.next(20));
        assertEquals(2,first.revision);
        assertEquals(-32,DhPoiUpdates.x(first.key));
        assertEquals(19,DhPoiUpdates.z(first.key));
        q.poll(null,1211);
        assertFalse(q.hasRoads());
    }

    @Test public void nativeConstructionRetainsReservedSlotsAndGrace(){
        DhPoiUpdates q=new DhPoiUpdates();
        for(int i=0;i<192;i++)assertTrue(q.road(i,5,0,false));
        assertFalse(q.road(2000,5,0,false));
        q.changed(2000,5,0);
        assertEquals(193,q.size());
        assertTrue(q.road(2000,5,1,false));
        var first=q.next(10);
        first.submittedRevision=first.revision;
        first.submittedAt=10;
        q.road(0,5,12,true);
        assertEquals(10+DhPoiUpdates.GRACE_TICKS,first.nextTry);
        q.clear();
        assertFalse(q.hasRoads());
    }

    @Test public void unloadCancelsTheStaleRoadRevisionButKeepsOtherEdits(){
        DhPoiUpdates q=new DhPoiUpdates();
        q.changed(7,-7,1);
        q.road(-5,8,1,true);
        q.road(-5,8,1,true);
        q.roadUnloaded(7,-7);
        assertEquals(2,q.size());
        q.roadUnloaded(-5,8);
        assertEquals(1,q.size());
        assertFalse(q.hasRoads());
        q.road(-5,8,21,false);
        assertTrue(q.hasRoads());
        assertFalse(q.next(21).loadedRoad);
        q.later(q.next(21),40);
        assertNull(q.next(30));
        var road=q.next(31);
        assertEquals(1,road.revision);
        assertTrue(road.loadedRoad);
    }

    @Test public void acceptedOldSubmissionNeverConsumesAnEditArrivingInFlight(){
        var q=new DhPoiUpdates();
        try(var access=new DhPoiDhAccess(null,()->0L,1,100,100,10)){
            q.road(5,9,0,true);
            var first=q.next(10);
            var handle=new DhPoiPublishHandle(1);
            q.submitted(first,handle);
            q.road(5,9,11,true);
            handle.finish(DhPoiPublishState.SUBMITTED_UNCONFIRMED,"queued");
            q.poll(access,12);
            assertEquals(1,first.submittedRevision);
            assertEquals(2,first.revision);
            assertNull(q.next(51));
            assertSame(first,q.next(52));
            var second=new DhPoiPublishHandle(2);
            q.submitted(first,second);
            second.finish(DhPoiPublishState.SUBMITTED_UNCONFIRMED,"queued");
            q.poll(access,53);
            assertEquals(2,q.submittedUnconfirmed);
            q.poll(access,93);
            assertEquals(0,q.size());
        }
    }
}
