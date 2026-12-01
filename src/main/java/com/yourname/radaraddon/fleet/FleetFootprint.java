package com.yourname.radaraddon.fleet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import java.util.ArrayList;
import java.util.List;

/** Fixed local cell bounds; VLS anchor is at the deck, nine cells descend below it. */
public record FleetFootprint(int minX,int minY,int minZ,int maxX,int maxY,int maxZ) {
 public static FleetFootprint of(FleetLauncherKind kind){if(kind.sam())return SamCatalog.get(kind).footprint();return switch(kind){
  case ESSM_CELL,SM6_CELL -> new FleetFootprint(-1,0,-1,1,7,1);
  case ESSM_VLS,SM6_VLS -> new FleetFootprint(-2,0,-1,2,7,1);
  case SM6_TUBE -> new FleetFootprint(0,0,0,0,7,0);
  case MK62_RACK,KH38MT_RACK,LD10_RACK,KH58_RACK,KH31P_RACK,AIM54_RACK,AIM260_RACK,R37M_RACK,KH35U_RACK,KH32_RACK,VIKHR_APU6,O25 -> new FleetFootprint(0,0,0,0,0,0);
  case VLS -> new FleetFootprint(-2,-9,-1,1,0,0);
  case ONIKS_TUBE -> new FleetFootprint(0,0,0,0,9,0);
  case ONIKS_TWIN -> new FleetFootprint(-1,0,-1,1,9,1);
  case SPIKE_BOX,SPIKE_TWIN -> new FleetFootprint(0,0,-1,0,0,1);
  case TERMIT_RACK,TERMIT_BOX -> new FleetFootprint(-1,0,-4,1,3,4);
  case HARPOON_RACK,AIR_MEDIUM_ANTISHIP_RACK -> new FleetFootprint(0,0,0,0,0,0);
  case SEA_SPARROW_QUAD -> new FleetFootprint(0,0,-3,1,1,0); // 2 x 2 x 4 box (art 1.664 x 1.640 x 4.187), muzzles north
  default -> throw new IllegalArgumentException("Unknown launcher "+kind);
 };}
 public static BlockPos rotate(BlockPos p,Direction facing){int x=p.getX(),y=p.getY(),z=p.getZ();return switch(facing){case SOUTH->new BlockPos(-x,y,-z);case EAST->new BlockPos(-z,y,x);case WEST->new BlockPos(z,y,-x);default->p;};}
 public List<BlockPos> cells(Direction facing){
  List<BlockPos> out=new ArrayList<>();
  for(int y=minY;y<=maxY;y++)for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++)
   out.add(rotate(new BlockPos(x,y,z),facing));
  return out;
 }
}
