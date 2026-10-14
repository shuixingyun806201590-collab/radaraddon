"""Exercise production aircraft masking against rotated assembled geometry with MC boundary doubles."""
from pathlib import Path
import shutil, subprocess, tempfile

ROOT=Path(__file__).resolve().parents[2]
PKG=ROOT/'src/main/java/com/yourname/radaraddon/eo'

def main():
    sources={
      'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
public class Vec3 {public final double x,y,z; public static final Vec3 ZERO=new Vec3(0,0,0);
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public Vec3 add(Vec3 b){return new Vec3(x+b.x,y+b.y,z+b.z);}public Vec3 subtract(Vec3 b){return new Vec3(x-b.x,y-b.y,z-b.z);}
 public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);}public double lengthSqr(){return x*x+y*y+z*z;}
 public Vec3 normalize(){double n=Math.sqrt(lengthSqr());return n<1e-14?ZERO:scale(1/n);}public double distanceToSqr(Vec3 b){return subtract(b).lengthSqr();}}
''',
      'net/minecraft/core/BlockPos.java': '''package net.minecraft.core;import net.minecraft.world.phys.Vec3;
public record BlockPos(int x,int y,int z){public static BlockPos containing(Vec3 p){return new BlockPos((int)Math.floor(p.x),(int)Math.floor(p.y),(int)Math.floor(p.z));}}
''',
      'net/minecraft/world/phys/AABB.java': '''package net.minecraft.world.phys;import java.util.*;import net.minecraft.core.BlockPos;
public class AABB {public final double x0,y0,z0,x1,y1,z1;
 public AABB(double a,double b,double c,double d,double e,double f){x0=a;y0=b;z0=c;x1=d;y1=e;z1=f;}
 public AABB(BlockPos p){this(p.x(),p.y(),p.z(),p.x()+1,p.y()+1,p.z()+1);}
 public boolean contains(Vec3 p){return p.x>=x0&&p.x<x1&&p.y>=y0&&p.y<y1&&p.z>=z0&&p.z<z1;}
 public Optional<Vec3> clip(Vec3 a,Vec3 b){double t0=0,t1=1;double[] p={a.x,a.y,a.z},d={b.x-a.x,b.y-a.y,b.z-a.z},lo={x0,y0,z0},hi={x1,y1,z1};
 for(int i=0;i<3;i++){if(Math.abs(d[i])<1e-12){if(p[i]<lo[i]||p[i]>hi[i])return Optional.empty();continue;}
 double n=(lo[i]-p[i])/d[i],f=(hi[i]-p[i])/d[i];if(n>f){double q=n;n=f;f=q;}t0=Math.max(t0,n);t1=Math.min(t1,f);if(t0>t1)return Optional.empty();}
 return Optional.of(a.add(b.subtract(a).scale(t0)));}}
''',
      'net/minecraft/world/phys/BlockHitResult.java': '''package net.minecraft.world.phys;public record BlockHitResult(Vec3 location){public Vec3 getLocation(){return location;}}''',
      'net/minecraft/world/phys/shapes/CollisionContext.java': '''package net.minecraft.world.phys.shapes;public class CollisionContext{public static CollisionContext empty(){return new CollisionContext();}}''',
      'net/minecraft/world/phys/shapes/VoxelShape.java': '''package net.minecraft.world.phys.shapes;import net.minecraft.world.phys.*;import net.minecraft.core.BlockPos;
public record VoxelShape(boolean full){public BlockHitResult clip(Vec3 a,Vec3 b,BlockPos p){return full?new AABB(p).clip(a,b).map(BlockHitResult::new).orElse(null):null;}}''',
      'net/minecraft/world/level/block/Block.java': '''package net.minecraft.world.level.block;public class Block{}''',
      'net/minecraft/world/level/block/Blocks.java': '''package net.minecraft.world.level.block;import net.minecraft.world.level.block.state.BlockState;
public class Blocks extends Block{public static final Blocks AIR=new Blocks(),STONE=new Blocks(),GLASS_PANE=new Blocks();public BlockState defaultBlockState(){return new BlockState(this,false);}}''',
      'net/minecraft/world/level/block/AbstractGlassBlock.java': '''package net.minecraft.world.level.block;public class AbstractGlassBlock extends Block{}''',
      'net/minecraft/world/level/block/StainedGlassPaneBlock.java': '''package net.minecraft.world.level.block;public class StainedGlassPaneBlock extends Block{}''',
      'com/yourname/radaraddon/block/LaserTargetingPodBlock.java': '''package com.yourname.radaraddon.block;public class LaserTargetingPodBlock extends net.minecraft.world.level.block.Block{}''',
      'net/minecraft/world/level/block/entity/BlockEntity.java': '''package net.minecraft.world.level.block.entity;public class BlockEntity{}''',
      'net/minecraft/world/level/material/FluidState.java': '''package net.minecraft.world.level.material;import net.minecraft.world.level.BlockGetter;import net.minecraft.core.BlockPos;import net.minecraft.world.phys.shapes.VoxelShape;
public record FluidState(boolean water){public boolean isEmpty(){return !water;}public VoxelShape getShape(BlockGetter v,BlockPos p){return new VoxelShape(water);}}''',
      'net/minecraft/world/level/block/state/BlockState.java': '''package net.minecraft.world.level.block.state;
import net.minecraft.world.level.*;import net.minecraft.world.level.block.*;import net.minecraft.world.level.material.*;import net.minecraft.core.*;import net.minecraft.world.phys.shapes.*;
public record BlockState(Block block,boolean water){public boolean isAir(){return block==Blocks.AIR&&!water;}public Block getBlock(){return block;}
 public boolean is(Block b){return block==b;}public FluidState getFluidState(){return new FluidState(water);}
 public VoxelShape getShape(BlockGetter v,BlockPos p,CollisionContext c){return new VoxelShape(block!=Blocks.AIR);}}
''',
      'net/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplate.java': '''package net.minecraft.world.level.levelgen.structure.templatesystem;import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.state.BlockState;
public class StructureTemplate{public record StructureBlockInfo(BlockPos pos,BlockState state,Object nbt){}}''',
      'net/minecraft/world/level/BlockGetter.java': '''package net.minecraft.world.level;
import java.util.function.*;import net.minecraft.core.*;import net.minecraft.world.phys.*;import net.minecraft.world.level.block.entity.*;import net.minecraft.world.level.block.state.*;import net.minecraft.world.level.material.*;
public interface BlockGetter{
 BlockState getBlockState(BlockPos p);FluidState getFluidState(BlockPos p);BlockEntity getBlockEntity(BlockPos p);int getHeight();int getMinBuildHeight();
 static <C,T>T traverseBlocks(Vec3 a,Vec3 b,C context,BiFunction<C,BlockPos,T> test,Function<C,T> missed){
  int steps=(int)Math.ceil(Math.sqrt(a.distanceToSqr(b))*16);BlockPos last=null;
  for(int i=0;i<=steps;i++){BlockPos p=BlockPos.containing(a.add(b.subtract(a).scale(i/(double)Math.max(1,steps))));
   if(p.equals(last))continue;last=p;T hit=test.apply(context,p);if(hit!=null)return hit;}return missed.apply(context);}}
''',
      'com/yourname/radaraddon/eo/OpticalTargetRef.java': '''package com.yourname.radaraddon.eo;public record OpticalTargetRef(){}''',
      'com/yourname/radaraddon/wingman/LoyalWingmanEntity.java': '''package com.yourname.radaraddon.wingman;
import java.util.*;import net.minecraft.core.*;import net.minecraft.world.phys.*;import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
public class LoyalWingmanEntity{
 public static class Assembly{public AABB bounds=new AABB(-10,-10,-10,10,10,10);public Map<BlockPos,StructureBlockInfo> blocks=new HashMap<>();public Map<BlockPos,StructureBlockInfo> getBlocks(){return blocks;}}
 public final Assembly assembly=new Assembly();public double yaw,bank,pitch;public Vec3 position=new Vec3(123,80,-456);
 public Assembly getContraption(){return assembly;}
 private static Vec3 x(Vec3 v,double a){return new Vec3(v.x,v.y*Math.cos(a)-v.z*Math.sin(a),v.y*Math.sin(a)+v.z*Math.cos(a));}
 private static Vec3 y(Vec3 v,double a){return new Vec3(v.x*Math.cos(a)+v.z*Math.sin(a),v.y,-v.x*Math.sin(a)+v.z*Math.cos(a));}
 private static Vec3 z(Vec3 v,double a){return new Vec3(v.x*Math.cos(a)-v.y*Math.sin(a),v.x*Math.sin(a)+v.y*Math.cos(a),v.z);}
 public Vec3 toCameraGlobal(Vec3 v,float t){return y(z(x(v,-pitch),bank),yaw).add(position);}
 public Vec3 reverseRotation(Vec3 v,float t){return x(z(y(v,-yaw),-bank),pitch);}}
''',
      'com/yourname/radaraddon/eo/WingmanProbe.java': '''package com.yourname.radaraddon.eo;
import java.util.*;import net.minecraft.core.*;import net.minecraft.world.phys.*;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;import com.yourname.radaraddon.wingman.LoyalWingmanEntity;
public class WingmanProbe{
 static int count;static void ok(boolean b,String s){count++;if(!b)throw new AssertionError(s);}
 static void put(LoyalWingmanEntity w,int x,int y,int z,Block b,boolean water){var p=new BlockPos(x,y,z);w.assembly.blocks.put(p,new StructureBlockInfo(p,new BlockState(b,water),null));}
 static OpticalRayHit ray(LoyalWingmanEntity w,Vec3 a,Vec3 b,OpticalChannel band,List<OpticalGlassHit> panes){return OpticalWingmanMask.trace(w,w.toCameraGlobal(a,1),w.toCameraGlobal(b,1),band,panes);}
 public static void main(String[]args){
  LoyalWingmanEntity w=new LoyalWingmanEntity();var panes=new ArrayList<OpticalGlassHit>();Vec3 a=new Vec3(.5,.5,.5),b=new Vec3(20,.5,.5);
  ok(ray(w,a,b,OpticalChannel.TV,panes)==null,"empty assembled corridor remains clear");
  put(w,0,0,0,new com.yourname.radaraddon.block.LaserTargetingPodBlock(),false);
  ok(ray(w,a,b,OpticalChannel.TV,panes)==null,"only start optical mount ignored");
  put(w,3,0,0,Blocks.STONE,false);var hit=ray(w,a,b,OpticalChannel.TV,panes);
  ok(hit!=null&&hit.visibility()==OpticalVisibility.BLOCKED&&hit.reason().equals("own_platform"),"own fuselage blocks");
  ok(hit.target()==null,"cannot acquire own aircraft hull");
  ok(hit.point().distanceToSqr(w.toCameraGlobal(new Vec3(3,.5,.5),1))<1e-12,"actual voxel face");
  for(int yi=0;yi<8;yi++)for(int bi=0;bi<8;bi++)for(int pi=0;pi<6;pi++){
   w.yaw=yi*Math.PI/4;w.bank=bi*Math.PI/4;w.pitch=pi*Math.PI/6;
   hit=ray(w,a,b,OpticalChannel.THERMAL,panes);
   ok(hit!=null&&hit.visibility()==OpticalVisibility.BLOCKED,"full pose mask");
   ok(hit.point().distanceToSqr(w.toCameraGlobal(new Vec3(3,.5,.5),1))<1e-16,"full pose surface location");
  }
  w.yaw=w.bank=w.pitch=0;w.assembly.blocks.clear();put(w,0,0,0,Blocks.STONE,false);
  ok(ray(w,a,b,OpticalChannel.TV,panes)!=null,"origin inside fuselage is not ignored");
  w.assembly.blocks.clear();put(w,3,0,0,new AbstractGlassBlock(),false);panes.clear();
  ok(ray(w,a,b,OpticalChannel.TV,panes)==null&&panes.size()==1,"TV glass path records attenuation");panes.clear();
  ok(ray(w,a,b,OpticalChannel.LASER,panes)==null&&panes.size()==1,"laser glass path records attenuation");
  ok(ray(w,a,b,OpticalChannel.THERMAL,panes)!=null,"thermal glass masking");
  put(w,3,0,0,new AbstractGlassBlock(),true);
  ok(ray(w,a,b,OpticalChannel.TV,panes)!=null,"waterlogged glass blocks TV");
  w.assembly.blocks.clear();put(w,3,0,0,Blocks.AIR,true);
  ok(ray(w,a,b,OpticalChannel.LASER,panes)!=null,"water blocks laser");
  ok(ray(w,new Vec3(.5,2,.5),new Vec3(20,2,.5),OpticalChannel.TV,panes)==null,"air gap is not whole aircraft AABB");
  w.assembly.bounds=null;hit=ray(w,a,b,OpticalChannel.TV,panes);
  ok(hit.visibility()==OpticalVisibility.UNKNOWN,"missing geometry does not become air");
  System.out.println("EO wingman geometry assertions: "+count);
 }}'''
    }
    java=Path(r'C:/Program Files/Eclipse Adoptium/jdk-17.0.18.8-hotspot/bin')
    javac=shutil.which('javac') or str(java/'javac.exe')
    javarun=shutil.which('java') or str(java/'java.exe')
    with tempfile.TemporaryDirectory(prefix='eo-wingman-') as d:
        work=Path(d);files=[]
        for name,source in sources.items():
            p=work/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(source,encoding='utf-8');files.append(str(p))
        for name in ['OpticalAssemblyView','OpticalWingmanMask','OpticalRayHit','OpticalGlassHit','OpticalChannel','OpticalVisibility']:
            files.append(str(PKG/(name+'.java')))
        subprocess.run([javac,'-encoding','UTF-8','-d',str(work/'out'),*files],check=True)
        subprocess.run([javarun,'-cp',str(work/'out'),'com.yourname.radaraddon.eo.WingmanProbe'],check=True)

if __name__=='__main__':main()
