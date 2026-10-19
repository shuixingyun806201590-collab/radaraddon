package com.yourname.radaraddon.fleet;

import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
public class FleetLauncherItem extends BlockItem {
 public FleetLauncherItem(Block b){super(b,new Item.Properties().stacksTo(16));}
 @Override public net.minecraft.world.item.context.BlockPlaceContext updatePlacementContext(net.minecraft.world.item.context.BlockPlaceContext c){
  // Normal placement rests the VLS bottom on the clicked surface. Shift retains deck-level anchoring.
  if(getBlock() instanceof FleetLauncherBlock f&&f.kind==FleetLauncherKind.VLS&&(c.getPlayer()==null||!c.getPlayer().isShiftKeyDown()))
   return net.minecraft.world.item.context.BlockPlaceContext.at(c,c.getClickedPos().above(9),net.minecraft.core.Direction.UP);
  return c;
 }
 @Override public void appendHoverText(ItemStack s,net.minecraft.world.level.Level l,java.util.List<net.minecraft.network.chat.Component> lines,TooltipFlag flag){
  super.appendHoverText(s,l,lines,flag);
  if(getBlock() instanceof FleetLauncherBlock f&&f.kind.sam())lines.add(net.minecraft.network.chat.Component.translatable("fleet.radaraddon.sam_help",f.kind.cells));
  if(getBlock() instanceof FleetLauncherBlock f&&(f.kind.mk41()||f.kind==FleetLauncherKind.SM6_TUBE))lines.add(net.minecraft.network.chat.Component.translatable("fleet.radaraddon.mk41_help"));
  if(getBlock() instanceof FleetLauncherBlock f&&f.kind==FleetLauncherKind.VLS)lines.add(net.minecraft.network.chat.Component.translatable("fleet.radaraddon.vls_placement"));
 }
 @Override protected boolean canPlace(net.minecraft.world.item.context.BlockPlaceContext c,net.minecraft.world.level.block.state.BlockState s){
  boolean ok=super.canPlace(c,s)&&FleetStructure.canFill(c.getLevel(),c.getClickedPos(),s,c.getPlayer());
  if(!ok&&c.getPlayer()!=null)c.getPlayer().displayClientMessage(net.minecraft.network.chat.Component.translatable("fleet.radaraddon.space_required"),true);
  return ok;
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
