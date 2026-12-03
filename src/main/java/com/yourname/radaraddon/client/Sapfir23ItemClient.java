package com.yourname.radaraddon.client;

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

/** Instantiated only from Forge's client item-extension callback. */
public final class Sapfir23ItemClient implements IClientItemExtensions {
    private Sapfir23ItemRenderer renderer;

    @Override
    public BlockEntityWithoutLevelRenderer getCustomRenderer() {
        if (renderer == null) renderer = new Sapfir23ItemRenderer();
        return renderer;
    }
}
