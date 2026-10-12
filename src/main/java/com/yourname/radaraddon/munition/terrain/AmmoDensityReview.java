package com.yourname.radaraddon.munition.terrain;

import net.minecraft.world.level.levelgen.DensityFunction;

/** Main-thread walk. Returning the same node avoids rewriting the live router. */
final class AmmoDensityReview implements DensityFunction.Visitor {
    boolean allowed = true;

    @Override
    public DensityFunction apply(DensityFunction function) {
        if (!AmmoVanillaHeightCapture.vanillaFunction(function == null ? null : function.getClass())) {
            allowed = false;
        }
        return function;
    }
}
