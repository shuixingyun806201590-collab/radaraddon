package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityRepair;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/** Read-only handoff to the campaign journals. No planning, chunk generation or city undo here. */
public final class TerrainRestoreSites {
    private TerrainRestoreSites() {}

    public static boolean reservedColumn(ServerLevel level, int x, int z) {
        return protectedColumn(level, x, z) || NodeSites.reserved(CampaignSavedData.get(level), x, z);
    }

    static boolean protectedColumn(ServerLevel level, int x, int z) {
        if (CampaignTerrain.protectedArea(level, x, z) || RoadTargets.excludes(level, x, z, 0)) return true;
        for (var region : CampaignSavedData.get(level).regions) {
            for (var hole : region.exclusions) {
                double dx = hole.x - x, dz = hole.z - z;
                if (dx * dx + dz * dz <= hole.y * hole.y) return true;
            }
        }
        CampaignCityData cities = CampaignCityData.get(level);
        for (int i = 0; i < CampaignCityData.SLOTS; ++i) {
            if (cities.state[i] != CampaignCityData.BUILDING && cities.state[i] != CampaignCityData.BUILT) continue;
            double dx = x + .5 - cities.x[i], dz = z + .5 - cities.z[i], radius = cities.radius[i] + CityRepair.MARGIN;
            if (dx * dx + dz * dz <= radius * radius) return true;
        }
        return false;
    }

    public static boolean reservedCell(ServerLevel level, BlockPos pos, BlockState before) {
        return CampaignScars.reserved(level, pos) || CampaignVillages.owns(level, pos)
                || CampaignRoads.roadZone(pos, before) >= 0;
    }
}
