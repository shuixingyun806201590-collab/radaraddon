package com.yourname.radaraddon.worldgen.continent;

/** Package-local terrain producers must participate in persistent prediction cache invalidation. */
public final class ContinentFarFingerprint {
    private ContinentFarFingerprint() {}

    public static Class<?>[] inputs() {
        return new Class<?>[] {
            ContinentTrunkNet.class, TrunkSegment.class, TrunkPathfinder.class, TrunkPlanner.class, TrunkRoute.class, TrunkSurface.class, TrunkTunnel.class,
            com.yourname.radaraddon.campaign.CampaignRoadStyle.class,
            TrunkBridgeSpan.class, ContinentBridgeKit.class, BridgeMaterial.class, BridgeBlocks.class,
            CoastArchetype.class, WildlandField.class, WildlandPattern.class, WildlandCover.class,
            TerraceSurface.class, ContinentScenery.class, ContinentForest.class,
            ArtisanForest.class, ContinentCountryside.class, ContinentPlacementGuards.class,
            WonderApproach.class, WonderLandmark.class, WonderVantage.class, WonderColumn.class,
            WonderMassifs.class, WonderWilds.class, WonderSurface.class, WonderBlueprint.class, WonderErosion.class
        };
    }
}
