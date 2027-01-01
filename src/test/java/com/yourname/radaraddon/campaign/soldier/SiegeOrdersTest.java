package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.CampaignSiegeInfantryOrder;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class SiegeOrdersTest {
    private final SiegeOrders queue = new SiegeOrders();
    private final List<String> skipped = new ArrayList<>();

    private void drop(CampaignSiegeInfantryOrder order,String reason) {
        skipped.add(order.sector + " " + reason);
    }

    private int due(long now,int live,int remote,int limit) {
        return queue.due(now,live,remote,limit,SiegeStrength.INTERVAL,this::drop);
    }

    private static CampaignSiegeInfantryOrder request(int sector,int count,long now) {
        return new CampaignSiegeInfantryOrder(7,0,count,sector,sector*100+.5,0,now);
    }

    @Test public void sleepingSectorDoesNotBlockAnOpenFront() {
        assertEquals(5,due(0,6,2,15));
        assertTrue(queue.offer(request(1,5,0),true));
        SiegePending blocked = queue.ready(0);
        assertTrue(queue.retry(blocked,0));
        assertFalse(queue.offer(request(1,2,20),true));
        assertEquals(2,due(20,6,2,15));
        assertTrue(queue.offer(request(2,2,20),true));
        assertEquals(0,due(20,6,2,15));
        assertEquals("town full or reserved",queue.blocked());
        assertEquals(2,queue.ready(20).order.sector);
        assertNull(queue.ready(39));
        assertSame(blocked,queue.ready(40));
    }

    @Test public void retryDelaysAreBoundedAndFailingOrdersReleaseTheirSlot() {
        due(0,0,0,5);
        assertTrue(queue.offer(request(1,5,0),true));
        SiegePending p = queue.ready(0);
        long now = 0;
        for (long delay : new long[]{40,80,160}) {
            assertTrue(queue.retry(p,now));
            now += delay;
            assertEquals(0,due(now-1,0,0,5));
            assertNull(queue.ready(now-1));
            assertSame(p,queue.ready(now));
        }
        assertFalse(queue.retry(p,now));
        assertFalse(queue.busy(1));
        assertEquals(5,due(now,0,0,5));
    }

    @Test public void ttlRunsWhileNoSpawnBudgetIsAvailable() {
        due(0,0,0,20);
        queue.offer(request(1,5,0),true);
        queue.offer(request(2,5,1),false);
        queue.retry(queue.ready(0),0);
        queue.expire(SoldierRoster.ORDER_TTL+1,this::drop);
        assertEquals(List.of("1 order TTL"),skipped);
        assertFalse(queue.busy(1));
        assertTrue(queue.busy(2));
        assertEquals(1,queue.size());
    }

    @Test public void oldWaveCannotStealFreshCreditEvenIfAnOrderIsAlreadyPolled() {
        due(0,0,0,10);
        queue.offer(request(1,5,0),true);
        queue.offer(request(2,5,0),true);
        var old = queue.ready(0);
        assertEquals(5,due(20,0,0,15));  // more active points open a new wave
        assertEquals(List.of("2 superseded wave"),skipped);
        assertEquals(0,queue.allowed(old,20,15));
        queue.joined(old,5);
        queue.offer(request(1,5,20),true);
        queue.offer(request(2,5,20),true);
        assertEquals(5,due(20,0,0,15));
    }

    @Test public void adjustingTheIntervalPreservesUntilTheNewDeadline() {
        queue.due(0,0,0,10,200,this::drop);
        queue.offer(request(1,5,0),true);
        queue.due(100,0,0,10,100,this::drop);
        queue.due(149,0,0,10,100,this::drop);
        assertTrue(queue.busy(1));
        queue.due(150,0,0,10,100,this::drop);
        assertFalse(queue.busy(1));
        assertEquals(List.of("1 superseded wave"),skipped);
    }

    @Test public void garrisonUsesTownRoomButCannotConsumeAReinforcementWave() {
        queue.offer(request(2,4,0),false);
        assertEquals(1,due(0,8,2,15));
        var garrison = queue.ready(0);
        queue.joined(garrison,4);
        assertEquals(5,due(20,8,2,15)); // the original garrison has since fallen
    }

    @Test public void aSmallDeficitDoesNotGrowIntoAFullSquadOnLateArrival() {
        assertEquals(2,due(0,10,3,15));
        queue.offer(request(2,2,0),true);
        var p = queue.ready(0);
        assertEquals(2,queue.allowed(p,20,12));
        assertEquals(1,queue.allowed(p,20,1));
        assertEquals(0,queue.allowed(p,20,-1));
        queue.joined(p,2);
        assertEquals(0,due(40,0,0,15));
        assertEquals("wave spent or reserved",queue.blocked());
        assertEquals(5,due(SiegeStrength.INTERVAL,0,0,15));
    }

    @Test public void queueIsBoundedAndShutdownClearsEveryReservation() {
        for (int n=0; n<SiegeOrders.MAX; n++) assertTrue(queue.offer(request(n,1,0),false));
        assertFalse(queue.offer(request(99,1,0),false));
        assertEquals(0,due(0,0,0,64));
        assertEquals("queue full",queue.blocked());
        queue.cancel(this::drop);
        assertEquals(SiegeOrders.MAX,skipped.size());
        assertEquals(0,queue.size());
        assertEquals(5,due(1,0,0,64));
    }
}
