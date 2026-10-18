package com.yourname.radaraddon.fleet;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.*;

/** Sparse per-cell hulls generated from the ready model; four facings cached once. */
public final class SamCollision {
 private static final Map<FleetLauncherKind,Map<Direction,Map<BlockPos,VoxelShape>>> CACHE=new java.util.concurrent.ConcurrentHashMap<>();
 private SamCollision(){}
 public static VoxelShape shape(FleetLauncherKind kind,Direction facing,BlockPos offset){
  return CACHE.computeIfAbsent(kind,k->new java.util.concurrent.ConcurrentHashMap<>()).computeIfAbsent(facing,f->bake(kind,f)).getOrDefault(offset,Shapes.empty());
 }
 private static Map<BlockPos,VoxelShape> bake(FleetLauncherKind kind,Direction facing){
  Map<BlockPos,VoxelShape> out=new HashMap<>();
  for(double[] b:SamCatalog.get(kind).collision){
   BlockPos cell=FleetFootprint.rotate(new BlockPos((int)b[0],(int)b[1],(int)b[2]),facing);
   Vec3 a=FleetLaunchGeometry.rotate(new Vec3(b[3]-.5,b[4],b[5]-.5),facing).add(.5,0,.5);
   Vec3 z=FleetLaunchGeometry.rotate(new Vec3(b[6]-.5,b[7],b[8]-.5),facing).add(.5,0,.5);
   out.put(cell,Shapes.box(Math.min(a.x,z.x),a.y,Math.min(a.z,z.z),Math.max(a.x,z.x),z.y,Math.max(a.z,z.z)));
  }
  return out;
 }
}
