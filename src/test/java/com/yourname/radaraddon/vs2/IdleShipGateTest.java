package com.yourname.radaraddon.vs2;

import java.util.*;
import java.util.function.LongPredicate;
import org.junit.Test;
import static org.junit.Assert.*;

public class IdleShipGateTest {
    @Test public void farWindowKeepsStrictThresholdsSeparate() {
        assertTrue(IdleProof.farBobbingForSleep(.35*.35, .08*.08));
        assertFalse(IdleProof.farBobbingForSleep(.351*.351, 0));
        assertFalse(IdleProof.farBobbingForSleep(0, .081*.081));
        assertFalse(IdleProof.farBobbingForSleep(Double.NaN, 0));
        assertFalse(IdleProof.stationary(.1*.1, .01*.01));
        IdleProof far = null, near = null;
        for (int t = 0; t <= 1200; t += 20) {
            double dy = t % 40 == 0 ? 0 : 1.2;
            far = IdleProof.sample(far, t, 0, dy, 0, true);
            near = IdleProof.sample(near, t, 0, dy, 0);
        }
        assertTrue(far.ready(1200, 1200));
        assertFalse(near.ready(1200, 200));
        assertFalse(IdleProof.sample(far, 1220, 0, 1.201, 0, true).ready(1220, 200));
        assertFalse(IdleProof.sample(far, 1221, 0, 0, 0, true).ready(1221, 200));
    }

    @Test public void defaultDistancesAndHysteresis() {
        VSPhysicsSoftTunerCfg c = new com.google.gson.Gson().fromJson("{\"defaultsRev\":2}", VSPhysicsSoftTunerCfg.class);
        assertTrue(c.autoSleepOnDedicated);
        assertFalse(c.autoSleepOnIntegrated);
        double sleep = c.farShipSleepDist, wake = c.farShipWakeDist;
        assertTrue(IdleProof.farEnough(256.1, false, sleep, wake));
        assertFalse(IdleProof.farEnough(256, false, sleep, wake));
        assertTrue(IdleProof.farEnough(180, true, sleep, wake));
        assertFalse(IdleProof.farEnough(179.9, true, sleep, wake));
    }

    @Test public void anyMemberReleasesWholeIslandAndNoOtherShip() {
        var graph = Map.of(1L, Set.of(3), 2L, Set.of(3,5), 3L, Set.of(5));
        Set<Long> group = IdleIslands.collect(1, graph.keySet(), graph, (key,id) -> (int) key - id);
        assertEquals(graph.keySet(), group);
        assertTrue(IdleIslands.collect(1, Set.of(1L,2L), graph, (key,id) -> (int) key - id).isEmpty());
        assertTrue(IdleIslands.collect(1, graph.keySet(), graph, (key,id) -> -1).isEmpty());
        IdleIslands islands = new IdleIslands();
        Set<Long> frozen = new HashSet<>(Set.of(99L));
        LongPredicate release = frozen::remove;
        assertFalse(islands.sleep(group, id -> id != 2, frozen::add, release));
        assertEquals(Set.of(99L), frozen);
        assertTrue(islands.sleep(group, id -> true, frozen::add, release));
        assertEquals(Set.of(1L,2L,3L,99L), frozen);
        assertTrue(islands.wake(3, release));
        assertEquals(Set.of(99L), frozen);
        for (long id : group) assertNull(islands.members(id));
    }

    @Test public void boundedTraversalAndRollback() {
        Map<Long, Set<Integer>> graph = new HashMap<>();
        for (int i = 1; i <= 33; i++) graph.put((long)i, Set.of(i, i == 1 ? 33 : i - 1));
        assertTrue(IdleIslands.collect(1, graph.keySet(), graph, (key,id) ->
                (int)key == id ? id % 33 + 1 : (int)key).isEmpty());
        IdleIslands islands = new IdleIslands();
        Set<Long> frozen = new HashSet<>();
        assertFalse(islands.sleep(Set.of(1L, 2L, 3L), id -> true,
                id -> frozen.size() < 2 && frozen.add(id), frozen::remove));
        assertTrue(frozen.isEmpty());
        assertNull(islands.members(1));
    }
}
