package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * CITY-2: one city per control zone, in its own SavedData file {@code radaraddon_campaign_cities} (no other save file changes).
 * Keys per zone {@code zone<i>}: x, z, radius, seed, state (0 none, 1 sited; later cards add verified / building / built). A city
 * once sited stays where it is (RD-4: what is fixed does not move).
 */
public final class CampaignCityData extends SavedData {
    static final int ZONES = CampaignRoadData.ZONES;
    static final int NONE = 0, SITED = 1;
    final int[] x = new int[ZONES], z = new int[ZONES], radius = new int[ZONES], state = new int[ZONES];
    final long[] seed = new long[ZONES];

    public static CampaignCityData get(ServerLevel l) {
        return l.getDataStorage().computeIfAbsent(CampaignCityData::load, CampaignCityData::new, "radaraddon_campaign_cities");
    }

    @Override public CompoundTag save(CompoundTag t) {
        t.putInt("schema", 1);
        for (int i = 0; i < ZONES; i++) {
            if (state[i] == NONE) continue;
            CompoundTag c = new CompoundTag();
            c.putInt("x", x[i]); c.putInt("z", z[i]); c.putInt("radius", radius[i]); c.putLong("seed", seed[i]); c.putInt("state", state[i]);
            t.put("zone" + i, c);
        }
        return t;
    }

    static CampaignCityData load(CompoundTag t) {
        CampaignCityData d = new CampaignCityData();
        for (int i = 0; i < ZONES; i++) {
            if (!t.contains("zone" + i)) continue;
            CompoundTag c = t.getCompound("zone" + i);
            d.x[i] = c.getInt("x"); d.z[i] = c.getInt("z"); d.radius[i] = c.getInt("radius"); d.seed[i] = c.getLong("seed"); d.state[i] = c.getInt("state");
        }
        return d;
    }

    boolean sited(int zone) {
        return zone >= 0 && zone < ZONES && state[zone] >= SITED;
    }
}
