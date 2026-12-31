package com.yourname.radaraddon;

import net.minecraft.world.level.ChunkPos;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class WeaponFlightTrackTest {
    private static WeaponFlightTrack owner(int x, int radius) {
        var t = new WeaponFlightTrack();
        t.ticket = new ChunkPos(x, 3);
        t.radius = radius;
        return t;
    }

    @Test public void newAndDelayedOwnersSurviveTheSameTick() {
        var leaving = owner(5, 2);
        leaving.pendingDrop = true;
        leaving.delayDrop = new ChunkPos(4, 3);
        leaving.delayDropRadius = 4;
        var active = List.of(leaving, owner(5, 2), owner(5, 3), owner(4, 4));
        leaving.detachShared(WeaponFlightTrack.claims(active));
        assertNull(leaving.ticket);
        assertNull(leaving.delayDrop);
        assertNotNull(active.get(1).ticket);
        assertNotNull(active.get(3).ticket);
    }

    @Test public void differentRadiusAndOtherDeparturesCannotKeepOldTickets() {
        var leaving = owner(5, 4);
        leaving.pendingDrop = true;
        leaving.delayDrop = new ChunkPos(3, 3);
        leaving.delayDropRadius = 3;
        var other = owner(5, 4);
        other.pendingDrop = true;
        leaving.detachShared(WeaponFlightTrack.claims(List.of(leaving, other, owner(5, 2), owner(3, 4))));
        assertNotNull(leaving.ticket);
        assertNotNull(leaving.delayDrop);
    }
}
