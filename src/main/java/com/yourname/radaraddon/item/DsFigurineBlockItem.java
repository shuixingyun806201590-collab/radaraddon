package com.yourname.radaraddon.item;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

import java.util.function.Consumer;

/** 手办物品。手持、掉落物和物品栏走客户端模型，不画方块 JSON 那块木板。 */
public class DsFigurineBlockItem extends BlockItem {

	public DsFigurineBlockItem(Block block, Item.Properties properties) {
		super(block, properties);
	}

	@Override
	public void initializeClient(Consumer<IClientItemExtensions> consumer) {
		consumer.accept(new com.yourname.radaraddon.client.DsFigurineItemClient());
	}
}
