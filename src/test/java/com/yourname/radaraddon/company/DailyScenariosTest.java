package com.yourname.radaraddon.company;

import org.junit.Test;
import java.util.UUID;
import static org.junit.Assert.*;

public class DailyScenariosTest {
    @Test public void requiredTargets() {
        for (var kind : DailyMissionKind.values()) {
            if (kind==DailyMissionKind.CITY_BOMBING) continue;
            var m=new DailyMission(UUID.randomUUID(),kind,0,0);
            var b=new MissionSpawnLedger(m.id,UUID.randomUUID(),0,0,0);
            var script=DailyScript.of(kind);
            script.plan(b);
            assertFalse(script.assess(b,m));
            if(kind==DailyMissionKind.CAP) {
                down(b.records.get(0)); assertFalse(script.assess(b,m));
                assertEquals(2,b.records.size());
                down(b.records.get(1)); assertFalse(script.assess(b,m));
                assertEquals(4,b.records.size());
                down(b.records.get(2));
            } else if (kind==DailyMissionKind.INTERCEPT || kind==DailyMissionKind.HVT_CONVOY) {
                down(b.records.get(1));down(b.records.get(2));
                assertFalse(script.assess(b,m));
                down(b.records.get(0));
            } else if (kind==DailyMissionKind.SEAD) {
                down(b.records.get(1));down(b.records.get(2));down(b.records.get(3));
                assertFalse(script.assess(b,m));
                down(b.records.get(0));
            } else if (kind==DailyMissionKind.BASE_DESTROY) {
                down(b.records.get(0));down(b.records.get(2));
                assertFalse(script.assess(b,m));assertEquals(5,m.mask);
                down(b.records.get(1));
            } else {
                for (int i=2;i<12;i++) down(b.records.get(i));
                assertFalse(script.assess(b,m));
                assertTrue(b.records.size()>19);
                down(b.records.get(12)); down(b.records.get(13));
                for (var r:b.records) if (r.role.equals("CAS_TANK")) down(r);
            }
            assertTrue(kind.name(),script.assess(b,m));
        }
    }

    private void down(MissionEntityRecord r) { r.observe(MissionEntityState.DESTROYED,0); }

    @Test public void bomberBreakthroughFails() {
        var m=new DailyMission(UUID.randomUUID(),DailyMissionKind.INTERCEPT,0,0);
        var b=new MissionSpawnLedger(m.id,UUID.randomUUID(),0,0,0);
        var script=DailyScript.of(m.kind);
        script.plan(b);
        b.failed=true;
        down(b.records.get(0));
        assertFalse(script.assess(b,m));
    }
}
