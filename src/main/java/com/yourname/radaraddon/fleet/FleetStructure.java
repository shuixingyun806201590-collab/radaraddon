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
 /** Campaign launchers reject ordinary redstone launch requests. During their synchronous
  * assembly, retain every block notification but scan this launcher's final power only once. */
 public static boolean fillCampaign(Level level,BlockPos root,BlockState state){
  if(com.yourname.radaraddon.campaign.CampaignBases.at(level,root)==null
    ||!(level.getBlockEntity(root) instanceof FleetLauncherBlockEntity be))return fill(level,root,state,null);
  boolean previous=be.fillingCampaignStructure;
  boolean filled;
  be.fillingCampaignStructure=true;
  try{filled=fill(level,root,state,null);}
  finally{be.fillingCampaignStructure=previous;}
  // An exception from fill propagates unchanged. A rolled-back false result still
  // reconciles the surviving root; a removed/replaced root must not be touched.
  if(!previous&&level.getBlockEntity(root)==be){
   BlockState current=level.getBlockState(root);
   if(current.is(state.getBlock())&&current.getBlock() instanceof FleetLauncherBlock block)
    block.neighborChanged(current,level,root,block,root,false);
  }
  return filled;
 }
 /**
  * Root gone: each collision cell checks itself next tick and goes if the root is still gone (FleetPartBlock.tick).
  * Not removed here: VS assembly / yard deploy moves blocks one by one with moving=false, and removing the cells not
  * yet moved left the rebuilt ship with the model and no collision (user 10-21 "垂发单元…入库…碰撞箱会消失").
  */
 public static void clear(Level level,BlockPos root,BlockState old){
  if(!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level))return;
  for(BlockPos offset:cells(old)){BlockPos p=root.offset(offset);if(!p.equals(root)&&owns(level,p,root))level.scheduleTick(p,FleetRegistry.PART.get(),1);}
 }
 /** A loaded collision cell that is not this root's (lost to an older assembly, or never placed). */
 public static boolean missing(Level level,BlockPos root,BlockState state){
  for(BlockPos offset:cells(state)){BlockPos p=root.offset(offset);if(!p.equals(root)&&level.hasChunkAt(p)&&!owns(level,p,root))return true;}
  return false;
 }
 public static void check(Level level,BlockPos root,BlockState state){
  if(!(level.getBlockEntity(root) instanceof FleetLauncherBlockEntity be)||!be.structured)return;
  // Load-time check: put back cells an older assembly lost instead of destroying the launcher (saves broken before
  // the clear() fix). A cell broken by hand afterwards still takes the launcher down (part-removal check below).
  if(be.repairOnCheck){be.repairOnCheck=false;if(missing(level,root,state)&&fill(level,root,state,null))return;}
  // Assembly removes the root as well: this scheduled check only sees a surviving stationary root.
  for(BlockPos offset:cells(state)){
   BlockPos p=root.offset(offset);if(!level.hasChunkAt(p)){level.scheduleTick(root,state.getBlock(),20);return;}
   if(!p.equals(root)&&!owns(level,p,root)){var campaign=com.yourname.radaraddon.campaign.CampaignBases.at(level,root);if(campaign!=null&&level instanceof net.minecraft.server.level.ServerLevel sl)com.yourname.radaraddon.campaign.CampaignCombat.damage(sl,campaign,campaign.hp,null);else level.destroyBlock(root,true);return;}
  }
 }
}
