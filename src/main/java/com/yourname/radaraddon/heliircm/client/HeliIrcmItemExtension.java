package com.yourname.radaraddon.heliircm.client;

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

public final class HeliIrcmItemExtension implements IClientItemExtensions {
    @Override
    public BlockEntityWithoutLevelRenderer getCustomRenderer() { return HeliIrcmItemRenderer.instance(); }
}
