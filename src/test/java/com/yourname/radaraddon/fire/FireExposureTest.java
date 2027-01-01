package com.yourname.radaraddon.fire;

import org.junit.Test;

import static org.junit.Assert.*;

public class FireExposureTest {
    private static int destroyed(int weight, double toughness, boolean weakened, int offset) {
        FireExposure burn = new FireExposure();
        int damage = 0;
        double effective = toughness * (weakened ? WeakFireNerf.MUL_MIN : 1);
        for (int tick=1; tick<=400; tick++) {
            if ((tick + offset) % 20 == 0) damage = Math.max(0, damage-3);
            burn.feed(tick, 4, weight);
            float first = burn.heat();
            burn.feed(tick, 4, weight);
            assertEquals("both fireballs share the tick",first,burn.heat(),0);
            if (burn.advance(tick,weight,weakened)) damage+=FireExposure.DOSE;
            assertFalse("no repeated damage on the same tick", burn.advance(tick,weight,weakened));
            if (damage / effective >= 10) return tick;
        }
        return Integer.MAX_VALUE;
    }

    private static void timing(String label, float hard, double toughness, boolean weakened, int from, int to) {
        int weight = FireExposure.resistance(hard,toughness);
        int early=Integer.MAX_VALUE,late=0;
        for (int shift=0; shift<20; shift++) {
            int time=destroyed(weight,toughness,weakened,shift);
            early=Math.min(early,time);
            late=Math.max(late,time);
        }
        System.out.printf("%s sustained fire %d..%d ticks%n",label,early,late);
        assertTrue(label, early>=from && late<=to);
    }

    @Test public void sustainedHeatAccountsForAllRepairPhases() {
        timing("planks",2,3,false,20,40);
        timing("stone",1.5f,6,false,80,120);
        timing("iron",5,9,true,240,360);
        timing("iron without weakening",5,9,false,240,360);
    }

    @Test public void resistanceUsesBothStatsAndCannotBurnProtectedBlocks() {
        assertEquals(0,FireExposure.resistance(-1,0));
        assertEquals(1,FireExposure.resistance(2,3));
        assertEquals(3,FireExposure.resistance(3,0));
        assertEquals(12,FireExposure.resistance(1,9));
        assertEquals(12,FireExposure.resistance(5,0));
    }

    @Test public void coldOrAbandonedArmorNeverReachesAPulse() {
        FireExposure burn = new FireExposure();
        for (int tick=0; tick<400; tick++) {
            if (tick<80) burn.feed(tick,4,12);
            assertFalse(burn.advance(tick,12,true));
        }
        assertEquals(0,burn.heat(),0);
        burn.reset(1);
        for (int tick=0; tick<60; tick++) assertFalse(burn.advance(tick,12,true));
        assertEquals(0,burn.heat(),0);
    }
}
