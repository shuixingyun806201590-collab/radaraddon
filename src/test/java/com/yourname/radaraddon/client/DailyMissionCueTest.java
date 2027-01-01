package com.yourname.radaraddon.client;

import com.yourname.radaraddon.company.CompanySnapshot;
import com.yourname.radaraddon.company.DailyMission;
import com.yourname.radaraddon.company.DailyMissionKind;
import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.*;

public class DailyMissionCueTest {
    private final UUID owner=new UUID(9,1);
    private CompanySnapshot signed() {
        var s=new CompanySnapshot();
        s.activeMissionId=new UUID(7,3);
        var m=new DailyMission(s.activeMissionId,DailyMissionKind.INTERCEPT,3180,-1420);
        m.acceptedBy=owner;
        m.deadline=36000;
        s.missions.add(m);
        return s;
    }

    @Test public void cueWaitsForViewAndDoesNotOverlapOrRepeat() {
        var state=new DailyMissionCueState();
        state.accept(signed());
        assertNull(state.current(new UUID(9,2)));
        assertNotNull(state.current(owner));
        assertEquals(0,state.next(1,false,false));
        assertEquals(1,state.next(10,true,false));
        assertEquals(.5,state.alpha(160),.001);
        assertEquals(1,state.alpha(310),.001);
        assertEquals(1,state.alpha(4310),.001);
        assertEquals(.5,state.alpha(4660),.001);
        assertEquals(0,state.next(2500,true,true));
        assertEquals(0,state.alpha(5010),.001);
        state.accept(signed());
        assertEquals(2,state.next(5010,true,true));
        state.accept(signed());
        assertEquals(0,state.next(10500,true,true));
        assertEquals(0,state.alpha(10500),0);
        state.accept(new CompanySnapshot());
        assertNull(state.current(owner));
    }

    @Test public void rejoinAndExpiry() {
        var state=new DailyMissionCueState();
        var s=signed();
        s.missions.get(0).firstCueShown=true;
        state.accept(s);
        assertEquals(0,state.next(0,true,false));
        assertEquals(2,state.next(1000,true,true));
        s.gameTime=36000;
        state.accept(s);
        assertNull(state.current(owner));
        assertEquals(0,state.alpha(1400),0);
    }

    @Test public void everyMapShapeRecordsAtBothZoomExtremes() {
        for (var kind:DailyMissionKind.values()) {
            var m=new DailyMission(owner,kind,42,30);
            m.marks=new int[]{30,40,45,19,43,22};
            m.mask=3;
            for (double scale:new double[]{.02,128}) {
                var ink=DailyMissionXaeroLayer.record(m,scale,.5f);
                assertTrue(kind.name(),ink.size()>0 && ink.size()<5000);
            }
        }
    }
}
