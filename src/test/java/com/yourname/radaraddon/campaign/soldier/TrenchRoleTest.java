package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.front.FrontRoster;
import com.yourname.radaraddon.campaign.front.FrontSector;
import java.util.EnumSet;
import org.junit.Test;
import static org.junit.Assert.*;

public class TrenchRoleTest {
    @Test public void seventyFixedPostsHaveMixedRolesAndKits() {
        assertEquals(70, FrontSector.SLOTS);
        var squads = EnumSet.noneOf(SquadTemplate.class);
        int[] counts = new int[SoldierKind.COUNT];
        int heavy = 0, mounted = 0;
        for (int i = 0; i < FrontSector.SLOTS; i++) {
            int member = i % 5;
            var role = TrenchRole.at(i / 5, member);
            counts[role.kind()]++;
            squads.add(role.template());
            if (role.equipped()) {
                int kit = role.template().equipment(member);
                if (kit == 5) heavy++;
                if (kit == 4) mounted++;
            }
            assertFalse(role.label(member).isBlank());
        }
        assertEquals(EnumSet.of(SquadTemplate.INFANTRY, SquadTemplate.ANTI_TANK, SquadTemplate.HEAVY,
                SquadTemplate.TOW, SquadTemplate.MARKSMAN, SquadTemplate.BREACH, SquadTemplate.DISTANCE,
                SquadTemplate.ANTI_AIR), squads);
        assertEquals(4, heavy);
        assertEquals(1, mounted);
        assertEquals(4, counts[SoldierKind.SNIPER]);
        assertEquals(4, counts[SoldierKind.LMG]);
        assertEquals(5, counts[SoldierKind.RPG]);
        assertTrue(counts[SoldierKind.VERBA] >= 1 && counts[SoldierKind.VERBA] <= 2);
        assertEquals(56, counts[SoldierKind.RIFLE]);
    }

    @Test public void shortSquadsFillRemainingPostsWithoutKits() {
        int fillers = 0;
        for (int i = 0; i < FrontSector.SLOTS; i++) {
            var role = TrenchRole.at(i / 5, i % 5);
            if (i % 5 < role.template().size()) continue;
            assertEquals(SoldierKind.RIFLE, role.kind());
            assertFalse(role.equipped());
            assertTrue(role.label(i % 5).endsWith("步枪兵"));
            fillers++;
        }
        assertEquals(7, fillers);
    }

    @Test public void reinforcementDoesNotRollAdditionalAirDefence() {
        FrontRoster roster = new FrontRoster();
        for (int wave = 0; wave < 8; wave++) {
            int air = 0;
            for (int i = 0; i < FrontSector.SLOTS; i++) {
                var before = TrenchRole.at(i / 5, i % 5);
                roster.lost(i, 2000L * wave);
                assertTrue(roster.replacement(i));
                roster.joined(i, 2000L * wave + 400);
                assertFalse(roster.replacement(i));
                var after = TrenchRole.at(i / 5, i % 5);
                assertEquals(before, after);
                if (after.kind() == SoldierKind.VERBA) air++;
            }
            assertTrue(air >= 1 && air <= 2);
        }
    }
}
