package com.yourname.radaraddon.fleet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
/** One combined rising edge for the entire launcher; never force-load a part's chunk. */
public final class FleetRedstone {
 private FleetRedstone(){}
 public static boolean powered(Level level,BlockPos root,BlockState state){
  for(BlockPos offset:FleetStructure.cells(state)){
   BlockPos p=root.offset(offset);
   if(level.hasChunkAt(p)&&(p.equals(root)||FleetStructure.owns(level,p,root))&&level.hasNeighborSignal(p))return true;
  }
  return false;
 }
}
