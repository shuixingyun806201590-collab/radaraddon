package com.yourname.radaraddon.linecharge;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/** Places the 2-block bay (empty); drawn with the UR-77 model. */
public class LineChargeLauncherItem extends BlockItem {
    public LineChargeLauncherItem(Block block){super(block,new Item.Properties());}
    @Override public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> c){c.accept(new com.yourname.radaraddon.linecharge.client.LineChargeItemExtension());}
}
