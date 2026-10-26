package com.yourname.radaraddon.linecharge.client;

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

public final class LineChargeItemExtension implements IClientItemExtensions {
    @Override public BlockEntityWithoutLevelRenderer getCustomRenderer(){return LineChargeItemRenderer.instance();}
}
