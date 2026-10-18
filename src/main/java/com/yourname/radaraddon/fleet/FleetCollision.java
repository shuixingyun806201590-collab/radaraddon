package com.yourname.radaraddon.fleet;
import net.minecraft.core.*;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.*;
/** Clip the low SPIKE boxes to each occupied cell; empty space above remains walkable. */
public final class FleetCollision {
 private FleetCollision(){}
 private static VoxelShape navalShape(FleetLauncherKind kind,Direction facing,BlockPos offset){
  if(kind.cells==8)return Shapes.block();
  double halfX=kind==FleetLauncherKind.SM6_TUBE?.4125:kind.cells==8?1.728125:.528125;
  double halfZ=kind==FleetLauncherKind.SM6_TUBE?.4125:kind.cells==8?1.298125:.590625;
  if(facing==Direction.EAST||facing==Direction.WEST){double t=halfX;halfX=halfZ;halfZ=t;}
  double h=kind==FleetLauncherKind.SM6_TUBE?7.165625:7.665625;
  double x0=Math.max(0,.5-halfX-offset.getX()),x1=Math.min(1,.5+halfX-offset.getX());
  double z0=Math.max(0,.5-halfZ-offset.getZ()),z1=Math.min(1,.5+halfZ-offset.getZ());
  double y0=Math.max(0,-offset.getY()),y1=Math.min(1,h-offset.getY());
  return x0>=x1||z0>=z1||y0>=y1?Shapes.empty():Shapes.box(x0,y0,z0,x1,y1,z1);
 }

 public static VoxelShape shape(BlockState state,BlockGetter level,BlockPos pos){
  BlockPos root=pos;
  if(level.getBlockEntity(pos) instanceof FleetPartBlockEntity part)root=part.root();
  if(level instanceof net.minecraft.world.level.Level world&&!world.hasChunkAt(root))return Shapes.block();
  BlockState controller=root.equals(pos)?state:level.getBlockState(root);
  if(!(controller.getBlock() instanceof FleetLauncherBlock block))return Shapes.block();
  if(block.kind.sam())return SamCollision.shape(block.kind,controller.getValue(FleetLauncherBlock.FACING),pos.subtract(root));
  if(block.kind.mk41()||block.kind==FleetLauncherKind.SM6_TUBE)return navalShape(block.kind,controller.getValue(FleetLauncherBlock.FACING),pos.subtract(root));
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
