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
            } else if (kind==DailyMissionKind.CAS_FRONTLINE) {
                assertEquals("击杀步兵 40 名 · 击毁装甲 3 辆",kind.brief());
                for (int i=0;i<40;i++) {
                    downNext(b,"CAS_SOLDIER");
                    assertFalse(script.assess(b,m));
                    if (i==9) assertTrue(b.records.size()>19);
                }
                downNext(b,"CAS_TANK"); downNext(b,"CAS_TANK");
                assertFalse(script.assess(b,m));
                assertEquals("步兵 40/40 · 装甲 2/3",m.progress);
                downNext(b,"CAS_TANK");
            }
            assertTrue(kind.name(),script.assess(b,m));
        }
    }

    private void down(MissionEntityRecord r) { r.observe(MissionEntityState.DESTROYED,0); }

    private void downNext(MissionSpawnLedger b, String role) {
        down(b.records.stream().filter(r -> r.role.equals(role) && !r.dead()).findFirst().orElseThrow());
    }

    @Test public void frontlineResumesWithArmorReinforcementsAndOldProgress() {
        var m=new DailyMission(UUID.randomUUID(),DailyMissionKind.CAS_FRONTLINE,0,0);
        var b=new MissionSpawnLedger(m.id,UUID.randomUUID(),0,0,0);
        var script=DailyScript.of(m.kind);
        script.plan(b);
        downNext(b,"CAS_TANK"); downNext(b,"CAS_TANK");
        assertFalse(script.assess(b,m));
        for (int i=0;i<12;i++) downNext(b,"CAS_SOLDIER");
        m.progress="步兵 12/12 · 装甲 2/3";
        m=DailyMission.load(m.save(false));
        b=MissionSpawnLedger.load(b.save());
        downNext(b,"CAS_TANK");
        for (int i=12;i<40;i++) {
            assertFalse(script.assess(b,m));
            assertEquals("步兵 "+i+"/40 · 装甲 3/3",m.progress);
            downNext(b,"CAS_SOLDIER");
        }
        assertTrue(script.assess(b,m));
        assertEquals("步兵 40/40 · 装甲 3/3",m.progress);
    }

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
