package com.yourname.radaraddon.crew.backend;

import net.minecraft.server.level.ServerLevel;

/**
 * CREW-P3 / P3T (card 3.2): user 11-18 - a campaign unit's gun is never taken over by the crew (its campaign identity, not
 * whether it has crew seats). Shared by the gun back ends (moved out of {@code GroundGunBackend} unchanged). Read-only:
 * {@code DimensionDataStorage.get} never creates the data; no contact-id lookups (those could collide with a ship id). Top-level.
 */
public final class CrewCampaignUnits {
    private CrewCampaignUnits() {}

    /** The ship {@code id} is a campaign unit: its runtime tank table, or a unit bound to it in the campaign's saved data. */
    public static boolean campaignUnit(ServerLevel level, long id) {
        if (id <= 0) return false;
        if (com.yourname.radaraddon.campaign.CampaignGroundTanks.byShip(id) != null) return true;
        ServerLevel ow = level.getServer().overworld();
        com.yourname.radaraddon.campaign.CampaignSavedData d = ow.getDataStorage().get(com.yourname.radaraddon.campaign.CampaignSavedData::load, "radaraddon_campaign");
        return d != null && d.byShip(id) != null;
    }
}
