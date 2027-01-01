package com.yourname.radaraddon.munitions.big_cannon;

import net.minecraft.nbt.CompoundTag;
import org.junit.Test;
import static org.junit.Assert.*;

public class CannonGuidanceJamTest {
    @Test public void clusterReleaseReusesOnlyTheSameTargetAndTick() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("target_ship", 81);
        assertFalse(CannonGuidanceJam.checked(tag, 0, 81));
        assertFalse(CannonGuidanceJam.remember(tag, 0, 81, false));
        assertTrue(CannonGuidanceJam.checked(tag, 0, 81));
        assertFalse(CannonGuidanceJam.checked(tag, 0, 82));
        assertFalse(CannonGuidanceJam.checked(tag, 1, 81));
        assertFalse(CannonGuidanceJam.lost(tag));
        assertEquals(81, tag.getLong("target_ship"));
    }

    @Test public void lossSurvivesReloadAndClearsBothAimSourcesOnly() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("launch_ship", 17);
        tag.putLong("target_ship", 81);
        tag.putLong("split_aim_ship", 82);
        tag.putInt("cluster_tick", 55);
        CannonGuidanceJam.remember(tag, 100, 81, false);
        assertTrue(CannonGuidanceJam.remember(tag, 101, 81, true));
        CompoundTag saved = tag.copy();
        assertTrue(CannonGuidanceJam.lost(saved));
        assertFalse(CannonGuidanceJam.checked(saved, 100, 81));
        assertFalse(saved.contains("target_ship"));
        assertFalse(saved.contains("split_aim_ship"));
        assertEquals(17, saved.getLong("launch_ship"));
        assertEquals(55, saved.getInt("cluster_tick"));
    }
}
