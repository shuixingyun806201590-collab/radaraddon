package com.yourname.radaraddon.fleet.client;

import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
public final class FleetItemExtension implements IClientItemExtensions {
 @Override public BlockEntityWithoutLevelRenderer getCustomRenderer(){return FleetItemRenderer.instance();}
}
