package com.yourname.radaraddon.fleet;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.player.Player;
import java.util.List;

/** Main-thread, bounded footprint operations. Never loads chunks or replaces solid construction. */
public final class FleetStructure {
 private FleetStructure(){}
 public static List<BlockPos> cells(BlockState state){
  FleetLauncherKind kind=((FleetLauncherBlock)state.getBlock()).kind;
  if(kind.sam()){
   java.util.LinkedHashSet<BlockPos> cells=new java.util.LinkedHashSet<>();cells.add(BlockPos.ZERO);
   for(double[] b:SamCatalog.get(kind).collision)cells.add(FleetFootprint.rotate(new BlockPos((int)b[0],(int)b[1],(int)b[2]),state.getValue(FleetLauncherBlock.FACING)));
   return new java.util.ArrayList<>(cells);
  }
  return FleetFootprint.of(((FleetLauncherBlock)state.getBlock()).kind).cells(state.getValue(FleetLauncherBlock.FACING));}
 public static boolean owns(Level level,BlockPos part,BlockPos root){
  return level.hasChunkAt(part)&&level.getBlockEntity(part) instanceof FleetPartBlockEntity p&&p.root().equals(root);
 }
 public static boolean canFill(Level level,BlockPos root,BlockState state,Player player){
  if(!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level))return false;
  for(BlockPos offset:cells(state)){
   BlockPos p=root.offset(offset);if(p.equals(root))continue;
   if(level.isOutsideBuildHeight(p)||!level.hasChunkAt(p)||(player!=null&&!level.mayInteract(player,p)))return false;
   if(!owns(level,p,root)&&!level.getBlockState(p).canBeReplaced())return false;
  }
  return true;
 }
 public static boolean fill(Level level,BlockPos root,BlockState state,Player player){
  if(!canFill(level,root,state,player))return false;
  java.util.LinkedHashMap<BlockPos,BlockState> added=new java.util.LinkedHashMap<>();
  for(BlockPos offset:cells(state)){
   BlockPos p=root.offset(offset);if(p.equals(root)||owns(level,p,root))continue;
   BlockState previous=level.getBlockState(p);
   if(!level.setBlock(p,FleetRegistry.PART.get().defaultBlockState().setValue(FleetPartBlock.FACING,state.getValue(FleetLauncherBlock.FACING)),3)){
    for(var a:added.entrySet())level.setBlock(a.getKey(),a.getValue(),3);return false;
   }
   if(level.getBlockEntity(p) instanceof FleetPartBlockEntity part){part.attach(offset.multiply(-1));added.put(p,previous);}
   else {level.setBlock(p,previous,3);for(var a:added.entrySet())level.setBlock(a.getKey(),a.getValue(),3);return false;}
  }
  if(level.getBlockEntity(root) instanceof FleetLauncherBlockEntity be){be.structured=true;be.setChanged();}
  return true;
 }
 public static void clear(Level level,BlockPos root,BlockState old){
  if(!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level))return;
  for(BlockPos offset:cells(old)){BlockPos p=root.offset(offset);if(!p.equals(root)&&owns(level,p,root))level.removeBlock(p,false);}
 }
 public static void check(Level level,BlockPos root,BlockState state){
  if(!(level.getBlockEntity(root) instanceof FleetLauncherBlockEntity be)||!be.structured)return;
  // Assembly removes the root as well: this scheduled check only sees a surviving stationary root.
  for(BlockPos offset:cells(state)){
   BlockPos p=root.offset(offset);if(!level.hasChunkAt(p)){level.scheduleTick(root,state.getBlock(),20);return;}
   if(!p.equals(root)&&!owns(level,p,root)){var campaign=com.yourname.radaraddon.campaign.CampaignBases.at(level,root);if(campaign!=null&&level instanceof net.minecraft.server.level.ServerLevel sl)com.yourname.radaraddon.campaign.CampaignCombat.damage(sl,campaign,campaign.hp,null);else level.destroyBlock(root,true);return;}
  }
 }
}
