package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.city.CityPondIntentStore;
import com.yourname.radaraddon.campaign.city.CityPondIdentity;
import com.yourname.radaraddon.campaign.city.CityPondIntentState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** World/city identity and lifecycle boundary for the small persistent fill-intent file. */
final class CampaignCityPondIntents {
    private CampaignCityPondIntents() {}

    static Path file(ServerLevel level, int city) {
        if (city < 0 || city >= CampaignCityData.SLOTS) throw new IllegalArgumentException("Invalid city pond slot");
        return level.getServer().getWorldPath(LevelResource.ROOT).resolve("data").resolve("radaraddon_city_ponds")
                .resolve("city-" + city + ".bin");
    }

    static CityPondIdentity identity(ServerLevel level, int city) {
        CampaignCityData data = CampaignCityData.get(level);
        return new CityPondIdentity(level.getSeed(), data.seed[city], city, data.x[city], data.z[city],
                data.radius[city], data.planner[city]);
    }

    /** Write a durable empty state before undo, abandoning a site or replacing its plan. A restart cannot revive that job. */
    static boolean cancel(ServerLevel level, int city) {
        return retire(level, city, true);
    }

    /** Retire the old site before changing city data; its empty record also permits the subsequently assigned new identity. */
    static boolean replace(ServerLevel level, int city) {
        return retire(level, city, false);
    }

    private static boolean retire(ServerLevel level, int city, boolean cancelled) {
        Path path = file(level, city);
        if (!cancelled && Files.notExists(path)) return true;
        try {
            var identity = identity(level, city);
            CityPondIntentStore.save(path, cancelled ? CityPondIntentState.cancelled(identity) : CityPondIntentState.empty(identity));
            return true;
        } catch (IOException failure) {
            RadarAddonMod.LOGGER.error("City {} pond fill could not be cancelled; keeping its intent and refusing the lifecycle change: {}", city, failure.toString());
            return false;
        }
    }
}
