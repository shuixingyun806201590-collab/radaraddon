package com.yourname.radaraddon.client;

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

/** Instantiated only from Forge's client item-extension callback. */
public final class N001ItemClient implements IClientItemExtensions {
    private N001ItemRenderer renderer;

    @Override
    public BlockEntityWithoutLevelRenderer getCustomRenderer() {
        if (renderer == null) renderer = new N001ItemRenderer();
        return renderer;
    }
}
