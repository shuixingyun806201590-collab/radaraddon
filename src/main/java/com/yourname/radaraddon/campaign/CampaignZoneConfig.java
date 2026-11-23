package com.yourname.radaraddon.campaign;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * ZONE-1 card v3: the adjustable defaults of a new world's single campaign zone (config/radaraddon-zone.toml). Only read when a world has
 * no zone file yet (CampaignZoneSpec): once written, the zone of that world stays as it is whatever this file says later.
 */
public final class CampaignZoneConfig {
    public static final String FILE = "radaraddon-zone.toml";
    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.DoubleValue NEAR, AREA;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("singleZone");
        NEAR = b.comment("Distance in blocks from the world origin to the nearest point of a new world's campaign zone (its border runs down the middle of a sea band 512 wide). Used only when the world has no data/radaraddon_zone.json yet; delete that file to lay the zone out again.")
                .defineInRange("singleZoneNear", CampaignSingleZone.NEAR, CampaignSingleZone.NEAR_MIN, CampaignSingleZone.NEAR_MAX);
        AREA = b.comment("Area of that zone in km2 (the four old zones together are about 590). Same rule as singleZoneNear.")
                .defineInRange("singleZoneAreaKm2", CampaignSingleZone.AREA / 1e6, CampaignSingleZone.AREA_KM2_MIN, CampaignSingleZone.AREA_KM2_MAX);
        b.pop();
        SPEC = b.build();
    }

    private CampaignZoneConfig() {}

    /** The parameters (clamped); the defaults when the config is not loaded. */
    public static CampaignSingleZone.Params params() {
        try { return SPEC.isLoaded() ? new CampaignSingleZone.Params(NEAR.get(), AREA.get()) : CampaignSingleZone.Params.DEFAULT; }
        catch (IllegalStateException notLoaded) { return CampaignSingleZone.Params.DEFAULT; }
    }
}
