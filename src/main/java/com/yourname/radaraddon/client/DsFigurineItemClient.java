package com.yourname.radaraddon.client;

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

/** 手办物品的客户端扩展。顶层类，不挂在每帧渲染类上。 */
public final class DsFigurineItemClient implements IClientItemExtensions {

	private BlockEntityWithoutLevelRenderer renderer;

	@Override
	public BlockEntityWithoutLevelRenderer getCustomRenderer() {
		if (renderer == null) {
			renderer = new DsFigurineItemRenderer();
		}
		return renderer;
	}
}
