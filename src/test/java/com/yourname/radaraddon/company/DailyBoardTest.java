package com.yourname.radaraddon.company;

import org.junit.Test;
import java.util.UUID;
import static org.junit.Assert.*;

public class DailyBoardTest {
    private DailyMission issue(DailyMissionKind k) { return new DailyMission(UUID.randomUUID(), k, 0, 0); }

    @Test public void poolAcrossDays() {
        CompanyProfile p = new CompanyProfile(UUID.randomUUID());
        for (long i=0; i<100; i++) {
            assertTrue(DailyBoard.refresh(p, i*24000, this::issue));
            assertEquals(2, p.missions.stream().filter(m -> !m.kind.fighter()).count());
            assertTrue(p.missions.size() == 3 || p.missions.size() == 4);
            assertEquals(p.missions.size(), p.missions.stream().map(m -> m.kind).distinct().count());
            assertFalse(DailyBoard.refresh(p, i*24000+23999, this::issue));
        }
    }

    @Test public void carriedUntilSettledOrAbandoned() {
        for (boolean pay : new boolean[]{false,true}) {
            CompanyProfile p = new CompanyProfile(UUID.randomUUID());
            p.founderId = UUID.randomUUID();
            p.tradeRep = 90;
            assertEquals(1,p.maxActiveContracts());
            DailyBoard.refresh(p, 0, this::issue);
            UUID id=p.missions.get(0).id;
            assertTrue(DailyBoard.accept(p,id,23999));
            assertFalse(DailyBoard.accept(p,p.missions.get(1).id,23999));
            assertFalse(DailyBoard.refresh(p,24000,this::issue));
            assertFalse(p.pendingFlipAnim);
            p=CompanyProfile.load(p.save());
            assertEquals(id,DailyBoard.active(p).id);
            DailyBoard.active(p).complete=pay;
            assertTrue(DailyBoard.finish(p,id,pay,24001,this::issue));
            assertFalse(DailyBoard.finish(p,id,pay,24001,this::issue));
            assertNull(p.activeMissionId);
            assertEquals(1,p.missionBoardDay);
            assertTrue(p.pendingFlipAnim);
            assertEquals(pay,p.pendingMissionCheque>0 && p.pendingMissionRp>0);
        }
    }
}
