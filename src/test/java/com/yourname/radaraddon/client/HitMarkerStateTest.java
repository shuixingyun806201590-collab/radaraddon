package com.yourname.radaraddon.client;

import org.junit.Test;
import static com.yourname.radaraddon.network.HitMarkerPacket.*;
import static org.junit.Assert.*;

public class HitMarkerStateTest {
    private final HitMarkerState state = new HitMarkerState();

    @Test public void thinMarksOnlyPulseForEnemyKills() {
        state.show(HIT, 20);
        assertEquals(0xFFFFFF, state.color());
        assertEquals(1, state.scale(20), 0);
        assertFalse(state.active(200));
        state.show(KILL, 200);
        assertEquals(0xED2039, state.color());
        assertEquals(1.35, state.scale(200), .001);
        assertTrue(state.scale(270) < 1);
        assertEquals(1, state.scale(300), .001);
        state.show(VEHICLE_HIT, 330);
        assertTrue(state.kill());
        assertFalse(state.active(560));
    }

    @Test public void warningsAreIndependentOfOrdinaryHitDebounceAndEnemyPitch() {
        state.show(KILL, 1);
        assertEquals(0, state.scheduleKill(1));
        assertTrue(state.allowSound(HIT, 2));
        state.show(FRIENDLY_HIT, 3);
        assertEquals(0xD98A2B, state.color());
        assertEquals(1, state.scale(3), 0);
        assertTrue(state.allowSound(FRIENDLY_HIT, 3));
        assertFalse(state.allowSound(FRIENDLY_HIT, 4));
        assertTrue(state.allowSound(FRIENDLY_KILL, 5));
        state.show(FRIENDLY_KILL, 5);
        state.show(HIT, 6);
        state.show(FRIENDLY_HIT, 7);
        state.show(KILL, 7);
        assertEquals(0x82ADC8, state.color());
        assertEquals(1, state.scale(7), 0);
        assertEquals(58, state.scheduleKill(7));
        assertEquals(Math.pow(2, .65 / 12), state.killPitch(), .00001);
    }

    @Test public void bothVehicleKindsShareHitRules() {
        for (byte kind : new byte[]{VEHICLE_AIR_HIT, VEHICLE_HIT}) {
            byte other = kind == VEHICLE_AIR_HIT ? VEHICLE_HIT : VEHICLE_AIR_HIT;
            state.clear();
            state.show(kind, 0);
            assertFalse(state.kill());
            assertEquals(0xFFFFFF, state.color());
            assertTrue(state.allowSound(kind, 0));
            assertFalse(state.allowSound(other, 49));
            assertTrue(state.allowSound(other, 50));
            state.show(HEADSHOT_KILL, 60);
            state.show(kind, 115);
            assertEquals(0xFF7542, state.color());
            state.show(FRIENDLY_HIT, 120);
            state.show(kind, 150);
            assertEquals(0xD98A2B, state.color());
        }
    }

    @Test public void mixedKillsShareOneSequenceAndOneSize() {
        assertFalse(HitMarkerState.enemyKill(FRIENDLY_KILL));
        for (int i = 0; i <= HitMarkerState.MAX_PENDING; i++) {
            byte kind = i % 2 == 0 ? HEADSHOT_KILL : KILL;
            state.show(kind, 100);
            assertTrue(HitMarkerState.enemyKill(kind));
            assertTrue(state.allowSound(kind, 100));
            assertTrue(state.kill());
            assertEquals(1.35, state.scale(100), .001);
            assertEquals(kind == KILL ? 0xED2039 : 0xFF7542, state.color());
            assertEquals(i == HitMarkerState.MAX_PENDING ? -1 : i * 64L, state.scheduleKill(100));
            assertEquals(Math.min(5, i * .65), 12 * Math.log(state.killPitch()) / Math.log(2), .00001);
        }
    }

    @Test public void simultaneousKillsUseDistinctSlotsAndClampAtFiveSemitones() {
        for (int i = 0; i < 12; i++) {
            assertEquals(i * 64L, state.scheduleKill(1000));
            assertEquals(Math.min(5, i * .65), 12 * Math.log(state.killPitch()) / Math.log(2), .00001);
        }
        assertEquals(768 - 151, state.scheduleKill(1151));
        assertEquals(1, state.killPitch(), 0);
    }

    @Test public void windowUsesArrivalTimesAndWorldChangeDropsBacklog() {
        assertEquals(0, state.scheduleKill(0));
        assertEquals(14, state.scheduleKill(50));
        assertEquals(0, state.scheduleKill(200));
        assertEquals(Math.pow(2, 1.3 / 12), state.killPitch(), .00001);
        assertEquals(0, state.scheduleKill(351));
        assertEquals(1, state.killPitch(), 0);
        state.show(KILL, 351);
        state.clear();
        assertFalse(state.active(352));
        assertEquals(0, state.scheduleKill(352));
        assertEquals(1, state.killPitch(), 0);
    }
}
