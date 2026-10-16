"""Execute production mine-rail controller and jet direction against a bounded fake world.
Not a Minecraft/CBC/VS runtime test. Also checks promoted geometry and exact requested labels.
"""
from PIL import Image
from pathlib import Path
import json, re, shutil, subprocess, tempfile
from test_fleet_flight import STUBS
from install_fleet_catalog import MODELS,NAMES
ROOT=Path(__file__).resolve().parents[2]
SRC=ROOT/'src/main/java/com/yourname/radaraddon'
FILES={
 'net/minecraft/core/Direction.java':'''package net.minecraft.core;public enum Direction{NORTH(0,-1),SOUTH(0,1),EAST(1,0),WEST(-1,0);final int x,z;Direction(int x,int z){this.x=x;this.z=z;}public Direction getOpposite(){return switch(this){case NORTH->SOUTH;case SOUTH->NORTH;case EAST->WEST;case WEST->EAST;};}public BlockPos getNormal(){return new BlockPos(x,0,z);}}''',
 'net/minecraft/core/BlockPos.java':'''package net.minecraft.core;import net.minecraft.world.phys.Vec3;public record BlockPos(int x,int y,int z){public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}public BlockPos relative(Direction d){return new BlockPos(x+d.x,y,z+d.z);}public long asLong(){return ((long)(x&65535)<<32)|((long)(y&65535)<<16)|(z&65535);}public static BlockPos of(long n){return new BlockPos((short)(n>>32),(short)(n>>16),(short)n);}public static BlockPos containing(Vec3 p){return new BlockPos((int)Math.floor(p.x),(int)Math.floor(p.y),(int)Math.floor(p.z));}}''',
 'net/minecraft/nbt/CompoundTag.java':'''package net.minecraft.nbt;import java.util.*;public class CompoundTag{final Map<String,Object> m=new HashMap<>();public void remove(String k){m.remove(k);}public double getDouble(String k){return (double)m.getOrDefault(k,0d);}public void putDouble(String k,double v){m.put(k,v);}public boolean contains(String k){return m.containsKey(k);}public void putBoolean(String k,boolean b){m.put(k,b);}public boolean getBoolean(String k){return Boolean.TRUE.equals(m.get(k));}public void putInt(String k,int b){m.put(k,b);}public int getInt(String k){return (int)m.getOrDefault(k,0);}public void putLong(String k,long b){m.put(k,b);}public long getLong(String k){return (long)m.getOrDefault(k,0L);}public void putUUID(String k,UUID b){m.put(k,b);}public UUID getUUID(String k){return (UUID)m.get(k);}public boolean hasUUID(String k){return m.get(k) instanceof UUID;}public void putLongArray(String k,long[] b){m.put(k,b.clone());}public long[] getLongArray(String k){return ((long[])m.getOrDefault(k,new long[0])).clone();}}''',
 'net/minecraft/world/level/block/state/BlockState.java':'''package net.minecraft.world.level.block.state;import com.yourname.radaraddon.fleet.*;import net.minecraft.core.Direction;public record BlockState(MineRailBlock block,Direction facing){public MineRailBlock getBlock(){return block;}public Direction getValue(Object o){return facing;}}''',
 'net/minecraft/world/level/block/entity/BlockEntity.java':'''package net.minecraft.world.level.block.entity;import net.minecraft.core.*;import net.minecraft.nbt.*;import net.minecraft.world.level.*;import net.minecraft.world.level.block.state.*;import net.minecraft.world.phys.*;import net.minecraft.network.protocol.game.*;public class BlockEntity{protected Level level;protected BlockPos worldPosition;private BlockState state;public BlockEntity(Object type,BlockPos p,BlockState s){worldPosition=p;state=s;}public void setLevel(Level l){level=l;}public BlockState getBlockState(){return state;}public void setChanged(){}protected void saveAdditional(CompoundTag n){}public CompoundTag saveWithoutMetadata(){var n=new CompoundTag();saveAdditional(n);return n;}public void load(CompoundTag n){}public CompoundTag getUpdateTag(){return new CompoundTag();}public ClientboundBlockEntityDataPacket getUpdatePacket(){return null;}public AABB getRenderBoundingBox(){return new AABB(worldPosition);}}''',
 'net/minecraft/network/protocol/game/ClientboundBlockEntityDataPacket.java':'''package net.minecraft.network.protocol.game;public class ClientboundBlockEntityDataPacket{public static ClientboundBlockEntityDataPacket create(Object o){return new ClientboundBlockEntityDataPacket();}}''',
 'net/minecraft/world/phys/AABB.java':'''package net.minecraft.world.phys;import net.minecraft.core.BlockPos;public class AABB{public AABB(BlockPos p){}public AABB inflate(double d){return this;}}''',
 'net/minecraft/world/level/Level.java':'''package net.minecraft.world.level;import java.util.*;import net.minecraft.core.*;import net.minecraft.world.level.block.state.*;import com.yourname.radaraddon.fleet.*;public class Level{public boolean isClientSide=false;public int updates;public final Map<BlockPos,MineRailBlockEntity> blocks=new HashMap<>();public final Set<BlockPos> unloaded=new HashSet<>();public boolean hasChunkAt(BlockPos p){return !unloaded.contains(p);}public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(BlockPos p){if(!hasChunkAt(p))throw new AssertionError("read unknown");return blocks.get(p);}public void sendBlockUpdated(BlockPos p,BlockState a,BlockState b,int f){updates++;}}''',
 'net/minecraft/server/level/ServerLevel.java':'''package net.minecraft.server.level;import com.yourname.radaraddon.fleet.*;import java.util.*;public class ServerLevel extends net.minecraft.world.level.Level{public boolean collision=false,failSpawn=false;public final List<NavalMineEntity> spawned=new ArrayList<>();public Object getPlayerByUUID(UUID id){return id;}public boolean noCollision(NavalMineEntity e){return !collision;}public boolean addFreshEntity(NavalMineEntity e){if(failSpawn)return false;spawned.add(e);return true;}}''',
 'com/yourname/radaraddon/fleet/MineRailBlock.java':'''package com.yourname.radaraddon.fleet;public class MineRailBlock{public static final Object FACING=new Object();public final MineRailKind kind;public MineRailBlock(MineRailKind k){kind=k;}}''',
 'com/yourname/radaraddon/fleet/FleetRegistry.java':'''package com.yourname.radaraddon.fleet;public class FleetRegistry{public static class Type{public Type get(){return this;}public NavalMineEntity create(Object l){return new NavalMineEntity();}}public static final Type MINE_RAIL_BE=new Type(),CONTACT_MINE=new Type();}''',
 'com/yourname/radaraddon/fleet/NavalMineEntity.java':'''package com.yourname.radaraddon.fleet;import net.minecraft.world.phys.Vec3;public class NavalMineEntity{public float yRotO,yaw;public void setYRot(float v){yaw=v;}public float getYRot(){return yaw;}public Vec3 pos,vel;public boolean rail;public void setPos(Vec3 p){pos=p;}public void setOwner(Object o){}public void markRailDrop(){rail=true;}public void setDeltaMovement(Vec3 p){vel=p;}}''',
 'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java':'''package com.yourname.radaraddon.vs2;public class VS2ReflectionHelper{public static boolean isLiveMinecraftLevel(Object l){return true;}}''',
 'com/yourname/radaraddon/vs2/VsPhysics.java':'''package com.yourname.radaraddon.vs2;import net.minecraft.world.phys.Vec3;public class VsPhysics{public static boolean ship;public static Object shipAt(Object l,Object p){return ship?new Object():null;}public static Vec3 pointToWorld(Object s,Vec3 p,boolean b){return new Vec3(-p.z+100,p.y,p.x+200);}}''',
 'com/yourname/radaraddon/BreadMissileVsSafety.java':'''package com.yourname.radaraddon;public class BreadMissileVsSafety{public static void rememberLaunchContextAt(Object e,Object p){}public static void applyLaunchInertiaNowBallistic(Object e){}}''',
}
FILES['net/minecraft/world/phys/Vec3.java']=STUBS['net/minecraft/world/phys/Vec3.java'].replace(' public Vec3 add(double', ''' public static Vec3 atBottomCenterOf(net.minecraft.core.BlockPos p){return new Vec3(p.x()+.5,p.y(),p.z()+.5);}public static Vec3 atLowerCornerOf(net.minecraft.core.BlockPos p){return new Vec3(p.x(),p.y(),p.z());}
 public Vec3 add(double''')
FILES.update({
 'net/minecraft/world/entity/Entity.java':'package net.minecraft.world.entity;public class Entity{final net.minecraft.nbt.CompoundTag n=new net.minecraft.nbt.CompoundTag();public boolean registered;public net.minecraft.nbt.CompoundTag getPersistentData(){return n;}}',
 'com/yourname/radaraddon/fleet/FleetCruisemissileEntity.java':'package com.yourname.radaraddon.fleet;public class FleetCruisemissileEntity extends net.minecraft.world.entity.Entity{public int age;public int flightAge(){return age;}}',
 'com/yourname/radaraddon/AntiRadiationHelper.java':'package com.yourname.radaraddon;public class AntiRadiationHelper{public static boolean isArm(net.minecraft.world.entity.Entity e){return e.getPersistentData().getBoolean("arm");}}',
 'com/yourname/radaraddon/MissileGuidanceSystem.java':'package com.yourname.radaraddon;public class MissileGuidanceSystem{public static void releaseToBreadGps(net.minecraft.world.entity.Entity e){e.registered=false;e.getPersistentData().remove("radaraddon_track_id");}}',
 'com/yourname/radaraddon/guidance/ArmSeeker.java':'package com.yourname.radaraddon.guidance;public class ArmSeeker{public static final String NBT_PREFER_SHIP="preferred";public static int calls;public static boolean tryAutonomousAcquire(net.minecraft.world.entity.Entity e){calls++;return false;}}',
})
HARNESS='''import com.yourname.radaraddon.fleet.*;import net.minecraft.core.*;import net.minecraft.world.level.block.state.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;import java.util.*;
public class CatalogProbe{
 static int checks;static void c(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}
 static final UUID OWNER=new UUID(1,2);
 static MineRailBlockEntity add(ServerLevel l,int z,MineRailKind k){var p=new BlockPos(0,64,z);var b=new MineRailBlockEntity(p,new BlockState(new MineRailBlock(k),Direction.NORTH));b.setLevel(l);l.blocks.put(p,b);return b;}
 static ServerLevel line(int n){var l=new ServerLevel();for(int i=0;i<n;i++)add(l,i,i==0?MineRailKind.RELEASE:i==n-1?MineRailKind.REAR:MineRailKind.EXTENSION);return l;}
 static MineRailBlockEntity root(ServerLevel l){return l.blocks.get(new BlockPos(0,64,0));}
 static int count(ServerLevel l){return (int)l.blocks.values().stream().filter(MineRailBlockEntity::loaded).count();}
 static void tick(ServerLevel l,int n){for(int i=0;i<n;i++)for(var b:new ArrayList<>(l.blocks.values()))MineRailBlockEntity.tick(l,null,b.getBlockState(),b);}
 static void reloadWorld(ServerLevel l){for(var entry:new ArrayList<>(l.blocks.entrySet())){var old=entry.getValue();var n=old.saveWithoutMetadata();var b=new MineRailBlockEntity(entry.getKey(),old.getBlockState());b.setLevel(l);b.load(n);l.blocks.put(entry.getKey(),b);}}
 public static void main(String[] args){
  for(int size:new int[]{2,4,17,100}){
   var l=line(size);for(var b:l.blocks.values())c(b.reload(OWNER),"load each module");root(l).redstone(true);
   for(int t=0;t<150;t++){tick(l,1);c(count(l)+l.spawned.size()==size,"inventory conservation tick "+t);if(t==25||t==65)reloadWorld(l);}
   c(l.spawned.size()==1,"one rising edge one mine");c(l.spawned.get(0).rail,"cart drop representation");
   root(l).redstone(true);tick(l,100);c(l.spawned.size()==1,"held redstone cannot repeat");
   root(l).redstone(false);root(l).redstone(true);tick(l,150);c(l.spawned.size()==2&&count(l)==size-2,"second pulse advances queue");
  }
  for(boolean failure:new boolean[]{false,true}){
   var l=line(4);root(l).reload(OWNER);l.collision=!failure;l.failSpawn=failure;root(l).redstone(true);tick(l,100);
   c(count(l)==1&&l.spawned.isEmpty(),"failed spawn preserves exact ammo");c(!root(l).busy(),"failure unlocks chain");
  }
  var l=line(4);l.blocks.get(new BlockPos(0,64,3)).reload(OWNER);root(l).redstone(true);tick(l,20);
  c(!l.blocks.get(new BlockPos(0,64,2)).reload(OWNER),"no mutation during active chain");
  l.unloaded.add(new BlockPos(0,64,2));int phase=root(l).phase();tick(l,100);c(root(l).phase()==phase&&l.spawned.isEmpty(),"unknown pauses animation");
  reloadWorld(l);l.unloaded.clear();tick(l,100);c(l.spawned.size()==1&&count(l)==0,"resume once after unknown/reload");
  l=line(3);root(l).reload(OWNER);root(l).redstone(true);tick(l,20);l.blocks.remove(new BlockPos(0,64,1));tick(l,100);c(count(l)==1&&l.spawned.isEmpty()&&!root(l).busy(),"broken track cancels without consuming");
  l=line(4);root(l).reload(OWNER);l.blocks.get(new BlockPos(0,64,3)).redstone(true);tick(l,100);c(l.spawned.size()==1,"signal at rear reaches release");
  l=line(3);root(l).reload(OWNER);com.yourname.radaraddon.vs2.VsPhysics.ship=true;root(l).redstone(true);tick(l,100);c(l.spawned.size()==1&&l.spawned.get(0).pos.x>100&&l.spawned.get(0).pos.z>200,"ship position transformed once");c(l.spawned.get(0).vel.x>0&&Math.abs(l.spawned.get(0).vel.z)<1e-9,"ship departure direction transformed");c(Math.abs(l.spawned.get(0).getYRot()+90)<.001,"cart departure yaw follows world rail");
  for(int yaw=0;yaw<360;yaw+=10)for(int pitch=-90;pitch<=90;pitch+=10){
   double a=Math.toRadians(yaw),p=Math.toRadians(pitch);Vec3 f=new Vec3(Math.sin(a)*Math.cos(p),Math.sin(p),Math.cos(a)*Math.cos(p));Vec3 u=new Vec3(-Math.sin(a)*Math.sin(p),Math.cos(p),-Math.cos(a)*Math.sin(p));
   for(Vec3 target:new Vec3[]{f.add(u.scale(.4)),f.add(f.cross(u).scale(.4)),f,new Vec3(Double.NaN,0,0)})for(int phaseJet:new int[]{1,-1}){
    Vec3 jet=FleetJetDirection.side(f,u,target,phaseJet);c(Math.abs(jet.dot(f))<1e-9,"jet perpendicular to body at every attitude");c(Math.abs(jet.length()-1)<1e-9,"finite unit port direction");
    if(Double.isFinite(target.lengthSqr()))c(jet.dot(target.subtract(f.scale(target.dot(f))))*phaseJet<1e-8,"exhaust opposes turn or counterpulse");
   }
  }
  var arm=new FleetCruisemissileEntity();arm.registered=true;var tag=arm.getPersistentData();tag.putLong("target_ship",73);tag.putBoolean("坐标模式",true);tag.putDouble("x_target",123);tag.putLong("radaraddon_track_id",999);
  FleetArmGuidance.prepare(arm);c(!arm.registered&&!tag.contains("target_ship")&&!tag.contains("x_target")&&!tag.contains("radaraddon_track_id")&&!tag.getBoolean("坐标模式"),"ordinary target and tracker released");c(tag.getLong("preferred")==73,"radar ship only an emitter preference");
  FleetArmGuidance.prepare(arm);c(tag.getLong("preferred")==73,"preference survives repeated prepare");
  for(int age=0;age<20;age++){arm.age=age;FleetArmGuidance.beforeTick(arm);}c(com.yourname.radaraddon.guidance.ArmSeeker.calls==4,"bounded existing emitter seeker cadence");
  tag.putBoolean("arm",true);tag.putLong("target_ship",77);arm.registered=true;FleetArmGuidance.prepare(arm);c(arm.registered&&tag.getLong("target_ship")==77,"actual emitter contract retained");
  System.out.println("PASS "+checks+" production inventory/restart/failure/unknown/rotation/jet checks");
 }
}'''
def main():
 with tempfile.TemporaryDirectory(prefix='fleet-catalog-') as tmp:
  files=[SRC/'fleet'/f'{n}.java' for n in ['MineRailKind','MineRailRules','MineRailBlockEntity','FleetJetDirection','FleetArmGuidance']]
  for name,text in {**FILES,'CatalogProbe.java':HARNESS}.items():
   p=Path(tmp)/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf8');files.append(p)
  subprocess.run(['javac','-encoding','UTF-8','-d',tmp,*map(str,files)],check=True)
  subprocess.run(['java','-cp',tmp,'CatalogProbe'],check=True)
 # Match every promoted addBox and UV command, allowing only interface/package adaptation.
 for visual,(folder,cls,stem) in MODELS.items():
  original=(ROOT/'docs/ai/assets'/folder/(cls+'.java')).read_text(encoding='utf8')
  runtime=(SRC/'fleet/client/model'/(cls+'.java')).read_text(encoding='utf8')
  pattern=r'\.texOffs\([^\n]+|\.addBox\([^\n]+'
  assert re.findall(pattern,original)==re.findall(pattern,runtime),visual
  assert (ROOT/'docs/ai/assets'/folder/(stem+'.png')).read_bytes()==(ROOT/'src/main/resources/assets/radaraddon/textures/fleet'/(visual+'.png')).read_bytes()
  pixels=Image.open(ROOT/'docs/ai/assets'/folder/(stem+'.png')).convert('RGBA')
  for cube in json.loads((ROOT/'docs/ai/assets'/folder/'geometry.json').read_text(encoding='utf8')):
   for face,uv in cube['faces'].items():
    left,top,right,bottom=uv
    for a in (.001,.25,.5,.75,.999):
     for b in (.001,.25,.5,.75,.999):
      x,y=int(left+(right-left)*a),int(top+(bottom-top)*b)
      assert 0<=x<pixels.width and 0<=y<pixels.height and pixels.getpixel((x,y))[3]==255,(visual,cube['name'],face,x,y)

 lang=json.loads((ROOT/'src/main/resources/assets/radaraddon/lang/zh_cn.json').read_text(encoding='utf8'))
 for stem,name in NAMES.items():assert lang['item.radaraddon.'+stem]==name
 assert 'phase==MineRailRules.SPAWN' in (SRC/'fleet/MineRailBlockEntity.java').read_text(encoding='utf8')
 print('PASS 10 exact geometry/texture promotions, 15 exact requested names')
if __name__=='__main__':main()
