"""Execute production voxel/armor code with a small loaded-world/VS transform fixture.
This is not a Minecraft runtime test. No renderer/server startup claim is made.
"""
from pathlib import Path
import subprocess,shutil,json
ROOT=Path(__file__).resolve().parents[2];OUT=ROOT/'build/pbk-test';SRC=ROOT/'src/main/java'
files={
'com/yourname/radaraddon/world/RiderChunkGate.java':'''package com.yourname.radaraddon.world; public class RiderChunkGate {public static boolean free; public static boolean chunkFree(){return free;}}''',
'net/minecraft/core/BlockPos.java':'''package net.minecraft.core; public record BlockPos(int x,int y,int z){public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}}''',
'net/minecraft/world/phys/Vec3.java':'''package net.minecraft.world.phys; public class Vec3 {public final double x,y,z;public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}public Vec3 subtract(Vec3 b){return new Vec3(x-b.x,y-b.y,z-b.z);}public Vec3 add(Vec3 b){return new Vec3(x+b.x,y+b.y,z+b.z);}public Vec3 scale(double t){return new Vec3(x*t,y*t,z*t);}}''',
'net/minecraft/world/phys/AABB.java':'''package net.minecraft.world.phys;public class AABB {public double minX,minY,minZ,maxX,maxY,maxZ;public AABB(double a,double b,double c,double d,double e,double f){minX=a;minY=b;minZ=c;maxX=d;maxY=e;maxZ=f;}}''',
'net/minecraft/world/level/block/Blocks.java':'''package net.minecraft.world.level.block;public class Blocks {public static final String IRON_BLOCK="iron";}''',
'net/minecraft/world/level/Level.java':'''package net.minecraft.world.level;
import java.util.*;import net.minecraft.core.BlockPos;
public class Level {public boolean live=true;public Map<BlockPos,String> blocks=new HashMap<>();public Set<String> missing=new HashSet<>();public Level getChunkSource(){return this;}public Level getChunkNow(int x,int z){return missing.contains(x+","+z)?null:this;}public State getBlockState(BlockPos p){return new State(blocks.getOrDefault(p,"air"));}}
''',
'net/minecraft/world/level/State.java':'''package net.minecraft.world.level;import net.minecraft.core.BlockPos;public record State(String kind){public boolean is(String s){return kind.equals(s);}public boolean isAir(){return kind.equals("air");}public Fluid getFluidState(){return new Fluid(kind.equals("water"));}public record Fluid(boolean water){public boolean isEmpty(){return !water;}}public float getDestroySpeed(Level l,BlockPos p){return kind.equals("bedrock")?-1:1;}}''',
'com/yourname/radaraddon/vs2/VsPhysics.java':'''package com.yourname.radaraddon.vs2;
import java.util.*;import net.minecraft.world.level.Level;import net.minecraft.world.phys.*;
public class VsPhysics {public static final List<Object> ships=new ArrayList<>();public static boolean isLiveLevel(Level l){return l!=null&&l.live;}public static List<Object> rayShips(Level l,Vec3 a,Vec3 b){return ships;}public static long shipId(Object s){return 1;}public static AABB worldBounds(Object s){return ((Ship)s).world;}public static AABB localBounds(Object s){return ((Ship)s).local;}public static Level shipLevel(Level l,Object s){return ((Ship)s).level;}public static Vec3 pointToLocal(Object obj,Vec3 v,boolean r){Ship s=(Ship)obj;if(s.invalid)return null;double c=Math.cos(s.angle),n=Math.sin(s.angle);return new Vec3(s.offset+v.x*c+v.z*n,v.y,s.offset-v.x*n+v.z*c);}}
''',
'com/yourname/radaraddon/vs2/Ship.java':'''package com.yourname.radaraddon.vs2;import net.minecraft.world.level.Level;import net.minecraft.world.phys.AABB;public class Ship {public double offset=28000000,angle=0;public boolean invalid;public Level level=new Level();public AABB world=new AABB(-10,-10,-10,10,10,10),local=new AABB(offset-10,-10,offset-10,offset+10,10,offset+10);}''',
'com/yourname/radaraddon/vs2/WorldShipRayTarget.java':'''package com.yourname.radaraddon.vs2;import net.minecraft.world.phys.AABB;public record WorldShipRayTarget(Object ship,long id,AABB bounds){}''',
'com/yourname/radaraddon/vs2/WorldShipRayCheck.java':'''package com.yourname.radaraddon.vs2;public record WorldShipRayCheck(boolean complete){}''',
'com/yourname/radaraddon/vs2/WorldShipRayClip.java':'''package com.yourname.radaraddon.vs2;import java.util.*;import net.minecraft.world.level.Level;import net.minecraft.world.phys.Vec3;public class WorldShipRayClip{public static WorldShipRayCheck clipMunition(Level l,Vec3 a,Vec3 b,long s,List<WorldShipRayTarget> t){return new WorldShipRayCheck(true);}}''',
'Probe.java':'''import com.yourname.radaraddon.pbk.*;import com.yourname.radaraddon.vs2.*;import net.minecraft.world.level.Level;import net.minecraft.world.phys.*;import net.minecraft.core.BlockPos;
public class Probe {
 static int checks;static void ok(boolean x,String why){checks++;if(!x)throw new AssertionError(why);}static Vec3 v(double x,double y,double z){return new Vec3(x,y,z);}
 public static void main(String[] args){
  Level l=new Level();Vec3 a=v(-.01,.5,.5),b=v(5,.5,.5);
  for(int layers=0;layers<=4;layers++){
   l.blocks.clear();for(int i=0;i<layers;i++)l.blocks.put(new BlockPos(i,0,0),"iron");
   int n=PbkTrace.armor(l,a,b);ok(n==Math.min(3,layers),"world armor "+layers);
   ok((PbkRules.damage(5,n)>0)==(layers<3),"living shield "+layers);
   ok(PbkTrace.armor(l,b,a)==n,"reverse "+layers);
  }
  l.blocks.clear();for(int i:new int[]{0,2,4})l.blocks.put(new BlockPos(i,0,0),"iron");ok(PbkTrace.armor(l,a,b)==3,"gaps do not reset layers");
  l.blocks.clear();l.blocks.put(new BlockPos(1,0,0),"bedrock");ok(PbkTrace.armor(l,a,b)==3,"unbreakable");
  l.blocks.clear();l.blocks.put(new BlockPos(1,0,0),"stone");ok(PbkTrace.armor(l,a,b)==0,"ordinary block penetration");
  l.missing.add("0,0");ok(PbkTrace.armor(l,a,b)==3,"unknown world blocks damage");ok(!PbkTrace.worldReady(l,a,b),"absent world column");
  ok(PbkTrace.contact(l,a,b,-1)==null,"strict trace waits for terrain");
  com.yourname.radaraddon.world.RiderChunkGate.free=true;
  ok(PbkTrace.contact(l,a,b,-1).complete(),"chunk-free flight reaches the resident voxel and ship sweep");
  com.yourname.radaraddon.world.RiderChunkGate.free=false;l.missing.clear();
  l.live=false;ok(PbkTrace.armor(l,a,b)==3,"fake level");l.live=true;l.blocks.clear();
  for(double angle:new double[]{0,Math.PI/2,Math.PI,-Math.PI/3}){
   Ship ship=new Ship();ship.angle=angle;VsPhysics.ships.add(ship);
   // An armor line in local space, converted into a rotating world's ray.
   double c=Math.cos(angle),s=Math.sin(angle);Vec3 wa=v(-.01*c-.5*s,.5,-.01*s+.5*c),wb=v(5*c-.5*s,.5,5*s+.5*c);
   for(int layers=1;layers<=3;layers++){
    ship.level.blocks.clear();for(int i=0;i<layers;i++)ship.level.blocks.put(new BlockPos(28000000+i,0,28000000),"iron");
    ok(PbkTrace.armor(l,wa,wb)==layers,"rotated VS "+angle+" layers "+layers);
    ok(PbkTrace.armor(l,wb,wa)==layers,"reverse large coordinate "+angle);
   }
   ship.invalid=true;ok(PbkTrace.armor(l,wa,wb)==3,"missing transform blocks");VsPhysics.ships.clear();
  }
  Ship ship=new Ship();VsPhysics.ships.add(ship);ship.level.blocks.put(new BlockPos(28000000,0,28000000),"iron");l.blocks.put(new BlockPos(2,0,0),"iron");l.blocks.put(new BlockPos(3,0,0),"iron");ok(PbkTrace.armor(l,a,b)==3,"world+VS combined");VsPhysics.ships.clear();l.blocks.clear();
  for(double offset:new double[]{0,28000000,-28000000}){
   int n=PbkVoxelTrace.count(offset+3,.5,.5,offset,.5,.5,(x,y,z)->1);ok(n==3,"negative exact boundary");
   n=PbkVoxelTrace.count(offset,.5,.5,offset+2.99,.5,.5,(x,y,z)->1);ok(n==3,"positive exact boundary");
  }
  ok(PbkVoxelTrace.count(.5,.5,.5,3.5,3.5,3.5,(x,y,z)->x==y&&y==z?1:0)==3,"diagonal unique cells");
  ok(PbkVoxelTrace.count(0,0,0,Double.NaN,0,0,(x,y,z)->0)==3,"invalid input");
  ok(PbkRules.damage(6,0)==0&&PbkRules.damage(-1,0)==0&&PbkRules.damage(Double.NaN,0)==0,"bounded damage");
  ok(PbkRules.damage(0,0)>PbkRules.damage(0,1)&&PbkRules.damage(0,1)>PbkRules.damage(0,2),"armor attenuation");
  ok(!PbkRules.canOpen(15,-1,20)&&PbkRules.canOpen(16,-1,24)&&!PbkRules.canOpen(100,1,24)&&!PbkRules.canOpen(100,-1,25),"armed descending airburst");
  System.out.println("PASS "+checks+" production math/armor adapter assertions; live VS/game NOT_RUN");
 }
}'''}
def main():
 OUT.mkdir(parents=True,exist_ok=True)
 for path,text in files.items():
  p=OUT/'src'/path;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf-8')
 production=[SRC/'com/yourname/radaraddon/pbk'/f'{name}.java' for name in ['PbkRules','PbkVoxelReader','PbkVoxelTrace','PbkTrace']]
 sources=list((OUT/'src').rglob('*.java'))+production
 subprocess.run(['javac','-encoding','UTF-8','-d',str(OUT/'classes')]+list(map(str,sources)),check=True)
 result=subprocess.run(['java','-cp',str(OUT/'classes'),'Probe'],check=True,capture_output=True,text=True);print(result.stdout,end='')
 (OUT/'result.txt').write_text(result.stdout,encoding='utf-8')
if __name__=='__main__':main()
