package com.yourname.radaraddon.campaign;

import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import java.util.HashSet;

import static org.junit.Assert.*;

public class DailyActorTest {
    @Test public void stagingFanIncludesTwelveDistinctNearPadsAndOpenAlternates() {
        Vec3 origin = new Vec3(47, 88, -126);
        var used = new HashSet<String>();
        for (int i = 0; i < 48; i++) {
            var at = DailyPlacement.candidate(origin, i, 112);
            assertTrue(used.add(Math.floor(at.x) + "/" + Math.floor(at.z)));
            assertEquals(origin.y, at.y, 0);
            double distance = at.distanceTo(origin);
            if (i < 12) assertTrue(distance <= 32.001);
            else assertTrue(distance > 32 && distance <= 112.001);
        }
    }

    @Test public void launchAltitudesStayInsidePatrolBand() {
        for (int i = 0; i < 96; i++) for (int height : new int[]{-30, 205, 228, 270, 363}) {
            var point = DailyPlacement.altitude(new Vec3(0, height, 0), i);
            assertTrue(point.y >= 200 && point.y <= 280);
        }
    }

    @Test public void transportGateIgnoresAltitudeAndRejectsWideMisses() {
        Vec3 goal = new Vec3(-700, 80, 400);
        Vec3 start = new Vec3(200, 238, 400);
        assertFalse(DailyPlacement.arrived(start, start, goal));
        assertFalse(DailyPlacement.arrived(start, goal.add(150, 200, 0), goal));
        assertTrue(DailyPlacement.arrived(start, goal.add(12, 240, 10), goal));
        assertTrue(DailyPlacement.arrived(start, goal.add(-110, 180, 132), goal));
        assertFalse(DailyPlacement.arrived(start, goal.add(-110, 180, 350), goal));
    }

    @Test public void dormantContactRetainsHealthAndDestructionIsExplicit() {
        assertEquals(.35f, new DailyActorStatus(Vec3.ZERO, 7, .35f, "UNLOADED_ALIVE").hp(), 0);
        assertEquals(0, new DailyActorStatus(Vec3.ZERO, 7, .35f, "DESTROYED").hp(), 0);
    }
}
