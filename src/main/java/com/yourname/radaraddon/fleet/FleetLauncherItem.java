package com.yourname.radaraddon.fleet;

import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
public class FleetLauncherItem extends BlockItem {
 public FleetLauncherItem(Block b){super(b,new Item.Properties().stacksTo(16));}
 @Override public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> c){c.accept(new com.yourname.radaraddon.fleet.client.FleetItemExtension());}
}
