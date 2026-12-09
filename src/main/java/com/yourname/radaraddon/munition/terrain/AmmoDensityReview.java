package com.yourname.radaraddon.munition.terrain;

import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import com.yourname.radaraddon.worldgen.continent.ContinentRegionDensity;
import net.minecraft.world.level.levelgen.DensityFunction;

/** Main-thread walk. Returning the same node avoids rewriting the live router. */
final class AmmoDensityReview implements DensityFunction.Visitor {
    boolean allowed = true;
    boolean usesTerrain;
    private final TerrainWorldSnapshot terrain;

    AmmoDensityReview() { this(null); }

    AmmoDensityReview(TerrainWorldSnapshot terrain) { this.terrain = terrain; }

    @Override
    public DensityFunction apply(DensityFunction function) {
        Class<?> type = function == null ? null : function.getClass();
        if (!AmmoVanillaHeightCapture.vanillaFunction(type)) {
            if (AmmoVanillaHeightCapture.terrainFunction(type, terrain)
                    || ContinentRegionDensity.belongsTo(function, terrain)) usesTerrain = true;
            else allowed = false;
        }
        return function;
    }
}

