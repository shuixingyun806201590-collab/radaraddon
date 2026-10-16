package com.yourname.radaraddon.fleet;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
public final class MineRailItem extends BlockItem {
 public MineRailItem(Block b){super(b,new Properties());}
 @Override public void appendHoverText(ItemStack s,net.minecraft.world.level.Level l,java.util.List<net.minecraft.network.chat.Component> t,TooltipFlag f){t.add(net.minecraft.network.chat.Component.translatable("fleet.radaraddon.rail_help"));}
 @Override public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> c){c.accept(new com.yourname.radaraddon.fleet.client.FleetItemExtension());}
}
