package com.yourname.radaraddon.munitions.big_cannon;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/**
 * 制导炮弹物品 —— 方块物品形式，用于背包/合成栏。
 */
public class GuidedShellBlockItem extends BlockItem {
    public GuidedShellBlockItem(Block block, Item.Properties properties) {
        super(block, properties);
    }
}
