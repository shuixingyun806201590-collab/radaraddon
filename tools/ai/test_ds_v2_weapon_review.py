"""Actual tail/heli guns against controllable registry, ship and entity admission boundaries."""
from pathlib import Path
import subprocess,tempfile
from test_ds_learning_weapon import STUBS as BASE_STUBS,ROOT,SRC,JAVA
STUBS=dict(BASE_STUBS)
STUBS['net/minecraft/core/BlockPos.java']='''package net.minecraft.core; public record BlockPos(int x,int y,int z){
public static final BlockPos ZERO=new BlockPos(0,0,0);public BlockPos immutable(){return this;}
public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}}'''
STUBS['net/minecraft/resources/ResourceLocation.java']='''package net.minecraft.resources; public record ResourceLocation(String namespace,String path){public String getNamespace(){return namespace;}public String getPath(){return path;}}'''
STUBS['net/minecraft/world/phys/AABB.java']='''package net.minecraft.world.phys; public class AABB {
 public double minX,minY,minZ,maxX=1,maxY=1,maxZ=1;
 public double getXsize(){return 8;}public double getYsize(){return 8;}public double getZsize(){return 8;}
 public AABB inflate(double n){return this;}public boolean contains(Vec3 v){return false;}}'''
STUBS['net/minecraft/world/level/block/entity/BlockEntity.java']='''package net.minecraft.world.level.block.entity;public class BlockEntity {
 public net.minecraft.core.BlockPos getBlockPos(){return net.minecraft.core.BlockPos.ZERO;}
 public BlockEntity getBlockState(){return this;}public Object getBlock(){return this;}}'''
STUBS['net/minecraftforge/registries/TestRegistry.java']='''package net.minecraftforge.registries;import net.minecraft.resources.ResourceLocation;
 public class TestRegistry<T>{public T value;public T getValue(ResourceLocation r){return value;}public ResourceLocation getKey(Object b){return new ResourceLocation("taov_core","gun");}}'''
STUBS['net/minecraftforge/registries/ForgeRegistries.java']=STUBS['net/minecraftforge/registries/ForgeRegistries.java'].replace('static {','public static final TestRegistry<Object> BLOCKS=new TestRegistry<>(); static {')
STUBS['com/yourname/radaraddon/vs2/VS2ReflectionHelper.java']='''package com.yourname.radaraddon.vs2;import net.minecraft.world.phys.*;import net.minecraft.server.level.ServerLevel;
public class VS2ReflectionHelper {
public static boolean isLiveMinecraftLevel(ServerLevel l){return l.live;}public static Vec3 getShipPos(Object s){return Vec3.ZERO;}
public static Vec3 getShipNose(Object s){return new Vec3(1,0,0);}public static Vec3 getShipForward(Object s){return getShipNose(s);}
public static AABB getShipAABB(Object s){return null;}public static AABB getShipyardAABB(Object s){return new AABB();}
public static ServerLevel resolveShipyardLevel(Object s,ServerLevel l){return l;}
public static Vec3 shipyardPosToWorld(Object s,double x,double y,double z){return new Vec3(x,y,z);}}'''
STUBS['com/yourname/radaraddon/vs2/VsShipCache.java']='''package com.yourname.radaraddon.vs2;import net.minecraft.world.phys.Vec3;import net.minecraft.server.level.ServerLevel;import java.util.*;
public class VsShipCache {public record CachedShip(long id,Vec3 pos,Vec3 vel){}
public static List<CachedShip> ships=List.of(new CachedShip(2,new Vec3(-100,0,0),Vec3.ZERO));
public static Optional<CachedShip> get(ServerLevel l,long id){return Optional.empty();}public static List<CachedShip> all(ServerLevel l){return ships;}}'''
STUBS['com/yourname/radaraddon/IffRegistry.java']='''package com.yourname.radaraddon;public class IffRegistry {public static boolean isFriend(net.minecraft.server.level.ServerLevel l,long a,long b){return false;}}'''
STUBS['com/yourname/radaraddon/compat/taov/TaovAllyIff.java']='''package com.yourname.radaraddon.compat.taov;public class TaovAllyIff {public static boolean isSameTeamOrAlly(net.minecraft.server.level.ServerLevel l,long a,long b){return false;}}'''
STUBS['com/yourname/radaraddon/world/ExistingBlockEntities.java']='''package com.yourname.radaraddon.world;public class ExistingBlockEntities {
public static void forEachBox(net.minecraft.server.level.ServerLevel l,int a,int b,int c,int d,int e,int f,java.util.function.Consumer<net.minecraft.world.level.block.entity.BlockEntity> cb){cb.accept(new net.minecraft.world.level.block.entity.BlockEntity());}}'''
HARNESS='''import com.yourname.radaraddon.ai.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.core.BlockPos;import net.minecraft.world.phys.Vec3;
public class WeaponReview {
static int n;static void check(boolean v,String m){n++;if(!v)throw new AssertionError(m);}
public static void main(String[] a){
 ServerLevel l=new ServerLevel();Object ship=new Object();l.limit=0;var tail=new AiTailGun();
 tail.tickTarget(l,ship,BlockPos.ZERO,1,200,60,100,2);check(tail.takeSpawned()==0&&l.attempts==2,"rejected tail entities are not launches");
 l=new ServerLevel();l.limit=1;tail=new AiTailGun();tail.tickTarget(l,ship,BlockPos.ZERO,1,200,60,100,2);
 check(tail.takeSpawned()==1,"partial tail admission counted exactly");
 l=new ServerLevel();tail=new AiTailGun();tail.tickTarget(l,ship,BlockPos.ZERO,1,200,60,100,3);
 check(l.attempts==0&&tail.takeSpawned()==0,"tail does not retarget another enemy behind arbitrator");
 tail.tickTarget(l,ship,BlockPos.ZERO,1,200,60,100,2);check(l.added==2,"assigned tail target can fire");
 tail.tickTarget(null,ship,BlockPos.ZERO,1,200,60,100,2);check(tail.takeSpawned()==0,"tail receipt cannot leak from previous call");
 l=new ServerLevel();l.limit=0;var heli=new AiHeliGun();heli.tick(l,ship,1,null,Vec3.ZERO,100,0,0);
 check(l.attempts==2&&heli.takeSpawned()==0,"rejected heli entities are not launches");
 l=new ServerLevel();l.limit=1;heli=new AiHeliGun();heli.tick(l,ship,1,null,Vec3.ZERO,100,0,0);
 check(heli.takeSpawned()==1,"partial heli admission counted exactly");
 l=new ServerLevel();heli=new AiHeliGun();heli.tick(l,ship,1,null,Vec3.ZERO,100,0,0);
 check(l.added==2,"heli normal launch");heli.tick(null,ship,1,null,Vec3.ZERO,100,0,0);
 check(heli.takeSpawned()==0,"heli receipt cannot leak from previous call");
 System.out.println("PASS "+n+" V2 production gun regressions");}}
'''
def main():
 with tempfile.TemporaryDirectory(prefix='ds-v2-guns-') as t:
  work=Path(t);files=[]
  for name,body in STUBS.items():
   p=work/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf-8');files.append(p)
  p=work/'WeaponReview.java';p.write_text(HARNESS,encoding='utf-8');files.append(p)
  files.extend([SRC/'ai/AiTailGun.java',SRC/'ai/AiHeliGun.java'])
  subprocess.run([str(JAVA/'javac.exe'),'-encoding','UTF-8','-d',str(work),*map(str,files)],check=True)
  subprocess.run([str(JAVA/'java.exe'),'-cp',str(work),'WeaponReview'],check=True)
if __name__=='__main__':main()
