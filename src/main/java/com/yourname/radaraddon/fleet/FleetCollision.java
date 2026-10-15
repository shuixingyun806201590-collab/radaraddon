package com.yourname.radaraddon.fleet;
import net.minecraft.core.*;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.*;
/** Clip the low SPIKE boxes to each occupied cell; empty space above remains walkable. */
public final class FleetCollision {
 private FleetCollision(){}
 public static VoxelShape shape(BlockState state,BlockGetter level,BlockPos pos){
  BlockPos root=pos;
  if(level.getBlockEntity(pos) instanceof FleetPartBlockEntity part)root=part.root();
  if(level instanceof net.minecraft.world.level.Level world&&!world.hasChunkAt(root))return Shapes.block();
  BlockState controller=root.equals(pos)?state:level.getBlockState(root);
  if(!(controller.getBlock() instanceof FleetLauncherBlock block))return Shapes.block();
  if(block.kind!=FleetLauncherKind.SPIKE_BOX&&block.kind!=FleetLauncherKind.SPIKE_TWIN)return Shapes.block();
  boolean twin=block.kind==FleetLauncherKind.SPIKE_TWIN;
  double x0=twin?.10:.32,x1=twin?.90:.68,z0=-.45,z1=1.45;
  Direction f=controller.getValue(FleetLauncherBlock.FACING);
  double ax=x0-.5,bx=x1-.5,az=z0-.5,bz=z1-.5;
  if(f==Direction.SOUTH){double t=ax;ax=-bx;bx=-t;t=az;az=-bz;bz=-t;}
  else if(f==Direction.EAST){double t=ax,u=bx;ax=-bz;bx=-az;az=t;bz=u;}
  else if(f==Direction.WEST){double t=ax,u=bx;ax=az;bx=bz;az=-u;bz=-t;}
  int dx=pos.getX()-root.getX(),dz=pos.getZ()-root.getZ();
  double loX=Math.max(0,ax+.5-dx),hiX=Math.min(1,bx+.5-dx),loZ=Math.max(0,az+.5-dz),hiZ=Math.min(1,bz+.5-dz);
  return loX>=hiX||loZ>=hiZ?Shapes.empty():Shapes.box(loX,0,loZ,hiX,twin?.663:.359,hiZ);
 }
}
