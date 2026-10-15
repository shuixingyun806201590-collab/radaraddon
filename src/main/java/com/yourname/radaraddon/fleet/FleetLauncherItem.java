package com.yourname.radaraddon.fleet;

import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
public class FleetLauncherItem extends BlockItem {
 public FleetLauncherItem(Block b){super(b,new Item.Properties().stacksTo(16));}
 @Override protected boolean canPlace(net.minecraft.world.item.context.BlockPlaceContext c,net.minecraft.world.level.block.state.BlockState s){
  return super.canPlace(c,s)&&FleetStructure.canFill(c.getLevel(),c.getClickedPos(),s,c.getPlayer());
 }
 @Override protected boolean placeBlock(net.minecraft.world.item.context.BlockPlaceContext c,net.minecraft.world.level.block.state.BlockState s){
  var old=c.getLevel().getBlockState(c.getClickedPos());
  if(!super.placeBlock(c,s))return false;
  if(c.getLevel().isClientSide)return true;
  if(FleetStructure.fill(c.getLevel(),c.getClickedPos(),s,c.getPlayer()))return true;
  c.getLevel().setBlock(c.getClickedPos(),old,3);return false;
 }
 @Override public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> c){c.accept(new com.yourname.radaraddon.fleet.client.FleetItemExtension());}
}
