package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.road.RoadKind;
import org.junit.Test;
import static com.yourname.radaraddon.company.DailyMissionKind.*;
import static org.junit.Assert.*;

public class DailySitesTest {
    @Test public void contactLineAndEnemyAirspaceBeatACloserUnmarkedSite() {
        assertTrue(DailySites.rank(CAS_FRONTLINE,23000,true,false,false,0,3)
                > DailySites.rank(CAS_FRONTLINE,4000,false,false,true,0,0));
        for (var k : new com.yourname.radaraddon.company.DailyMissionKind[]{CAP,INTERCEPT}) {
            assertTrue(DailySites.rank(k,6500,false,false,true,0,0)
                    > DailySites.rank(k,3000,false,false,false,0,0));
        }
    }

    @Test public void preferFlatGroundForFacilitiesAndElevationForDefense() {
        assertTrue(DailySites.rank(BASE_DESTROY,5500,false,false,true,0,0)
                > DailySites.rank(BASE_DESTROY,4000,false,false,true,25,5));
        assertTrue(DailySites.rank(SEAD,5500,false,false,true,25,2)
                > DailySites.rank(SEAD,4000,false,false,true,0,0));
    }

    @Test public void convoyPrefersRoadsButAvoidsGapsAndElevatedDecks() {
        assertTrue(DailySites.rank(HVT_CONVOY,15000,false,true,true,0,2)
                > DailySites.rank(HVT_CONVOY,3500,false,false,true,0,0));
        assertTrue(DailySites.road(RoadKind.GROUND));
        assertFalse(DailySites.road(RoadKind.GAP));
        assertFalse(DailySites.road(RoadKind.BRIDGE));
        assertFalse(DailySites.road(RoadKind.VIADUCT));
    }
}
