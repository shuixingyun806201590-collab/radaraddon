package com.yourname.radaraddon.munitions.heavy.client;

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

public final class HeavyBombItemExtension implements IClientItemExtensions {
    @Override
    public BlockEntityWithoutLevelRenderer getCustomRenderer() { return HeavyBombItemRenderer.instance(); }
}
