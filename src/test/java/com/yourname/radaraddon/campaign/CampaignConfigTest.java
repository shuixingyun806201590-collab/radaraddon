package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class CampaignConfigTest {
    @Test public void roamingNodesEnabledByDefaultAndRestoredOnlyOnce() {
        String key = "legacy_roaming_nodes";
        CampaignConfig fresh = new CampaignConfig();
        assertEquals(1d, fresh.get(key), 0d);

        CompoundTag old = fresh.save();
        old.putInt("cfg_ver", 9);
        old.putDouble(key, 0d);
        CampaignConfig migrated = new CampaignConfig();
        migrated.load(old);
        assertEquals(1d, migrated.get(key), 0d);

        assertTrue(migrated.set(key, 0d));
        CompoundTag saved = migrated.save();
        assertEquals(10, saved.getInt("cfg_ver"));
        CampaignConfig reloaded = new CampaignConfig();
        reloaded.load(saved);
        assertEquals(0d, reloaded.get(key), 0d);
    }
}
