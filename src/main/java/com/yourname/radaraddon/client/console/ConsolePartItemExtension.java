package com.yourname.radaraddon.client.console;

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

/** 部件物品的客户端扩展：物品栏 / 手持 / 掉落物都走 {@link ConsolePartItemRenderer}（3D，A3）。 */
public final class ConsolePartItemExtension implements IClientItemExtensions {
    @Override
    public BlockEntityWithoutLevelRenderer getCustomRenderer() {
        return ConsolePartItemRenderer.instance();
    }
}
