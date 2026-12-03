package com.yourname.radaraddon.client;

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

public final class TieredAirborneRadarItemClient implements IClientItemExtensions {
    private TieredAirborneRadarItemRenderer renderer;

    @Override
    public BlockEntityWithoutLevelRenderer getCustomRenderer() {
        if (renderer == null) renderer = new TieredAirborneRadarItemRenderer();
        return renderer;
    }
}
