package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.client.DailyMissionBearing;
import com.yourname.radaraddon.company.CompanySnapshot;
import com.yourname.radaraddon.company.DailyMission;
import com.yourname.radaraddon.company.DailyMissionKind;
import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.*;

public class HallDailyDossierTest {
    private static CompanySnapshot sample() {
        var s=new CompanySnapshot();
        s.missionBoardDay=0;
        s.missions.add(new DailyMission(new UUID(1L,1L),DailyMissionKind.CAP,1,2));
        s.missions.add(new DailyMission(new UUID(1L,2L),DailyMissionKind.BASE_DESTROY,3,4));
        s.missions.add(new DailyMission(new UUID(1L,3L),DailyMissionKind.CAS_FRONTLINE,5,6));
        return s;
    }

    @Test public void signLockSettlementAndPayment() {
        var book=new HallOrderBook();
        var s=sample();
        book.update(s);
        assertEquals(1,book.fighters.size());
        assertEquals(2,book.ground.size());
        assertSame(s.missions.get(0),book.mission);
        assertEquals(1200,book.refreshSeconds());
        assertTrue(book.canIssue());
        assertFalse(book.canClaim());
        var next=sample();
        next.activeMissionId=next.missions.get(2).id;
        next.missions.get(2).deadline=36000;
        next.gameTime=25000;
        book.update(next);
        assertSame(next.missions.get(2),book.mission);
        assertEquals("执行中",book.status(book.mission));
        assertEquals("09:10",book.clock(book.mission));
        assertEquals("已锁定",book.status(book.fighters.get(0)));
        assertFalse(book.canIssue());
        book.mission.complete=true;
        assertEquals("待结算",book.status(book.mission));
        next.activeMissionId=null;
        book.mission.closed=true;
        next.pendingMissionRp=5;
        assertFalse(book.canIssue());
        assertTrue(book.canClaim());
        next.pendingMissionRp=0;
        next.pendingMoney=8;
        assertTrue(book.canClaim());
        next.pendingMoney=0;
        assertFalse(book.canClaim());
    }

    @Test public void onlyNewDayCanFlipOrSkip() {
        var f=new HallDossierFlipAnim();
        assertFalse(f.start(0,2,true,true));
        assertFalse(f.start(0,2,false,false));
        assertTrue(f.start(1000,2,true,false));
        assertEquals(1,HallDossierFlipAnim.fold(120),.001);
        assertEquals(0,HallDossierFlipAnim.fold(300),.001);
        assertEquals(-1,HallDossierFlipAnim.fold(480),.001);
        assertEquals(650,f.elapsed(1700));
        assertEquals(2,f.finish());
        assertFalse(f.start(1800,2,true,false));
        assertTrue(f.start(1900,3,true,false));
        assertEquals(3,f.finish());
        assertFalse(f.active());
        assertEquals(650,f.elapsed(1901));
    }

    @Test public void compassUsesMapNorth() {
        assertEquals(0,DailyMissionBearing.degrees(0,-8));
        assertEquals(270,DailyMissionBearing.degrees(-8,0));
        assertEquals("042° (东北)",DailyMissionBearing.compass(42));
        assertEquals("2.4 km",DailyMissionBearing.range(0,2428));
    }
}
