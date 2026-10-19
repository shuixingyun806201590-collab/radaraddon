"""Execute production core tick/availability/VS adapter paths using deterministic world fixtures."""
from pathlib import Path
import subprocess
import test_fixed_array as shared
ROOT=shared.ROOT;OUT=ROOT/'build/fixed-array-core-test'
FILES={'net/minecraft/nbt/CompoundTag.java':shared.FILES['net/minecraft/nbt/CompoundTag.java'],
'net/minecraft/network/FriendlyByteBuf.java':shared.FILES['net/minecraft/network/FriendlyByteBuf.java'],
'net/minecraft/resources/ResourceLocation.java':shared.FILES['net/minecraft/resources/ResourceLocation.java'],
'net/minecraft/core/BlockPos.java':'''package net.minecraft.core;public record BlockPos(int x,int y,int z){public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}}''',
'net/minecraft/world/phys/Vec3.java':'''package net.minecraft.world.phys;import net.minecraft.core.BlockPos;public record Vec3(double x,double y,double z){public static Vec3 atCenterOf(BlockPos p){return new Vec3(p.x()+.5,p.y()+.5,p.z()+.5);}public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}public double lengthSqr(){return x*x+y*y+z*z;}public Vec3 normalize(){double n=Math.sqrt(lengthSqr());return new Vec3(x/n,y/n,z/n);}}''',
'net/minecraft/world/phys/AABB.java':'''package net.minecraft.world.phys;import net.minecraft.core.BlockPos;public class AABB {public AABB(BlockPos p){}public AABB inflate(double d){return this;}}''',
'net/minecraft/world/level/Level.java':'''package net.minecraft.world.level;public class Level {public boolean isClientSide,live=true,ship;public int indexed,removed;}''',
'net/minecraft/world/level/block/state/BlockState.java':'''package net.minecraft.world.level.block.state;public record BlockState(Object block){public boolean is(Object b){return block==b;}}''',
'net/minecraft/network/protocol/Packet.java':'''package net.minecraft.network.protocol;public interface Packet<T>{}''',
'net/minecraft/network/protocol/game/ClientGamePacketListener.java':'''package net.minecraft.network.protocol.game;public interface ClientGamePacketListener{}''',
'net/minecraft/util/Mth.java':'''package net.minecraft.util;public class Mth {public static float approach(float a,float b,float step){return a+Math.max(-step,Math.min(step,b-a));}public static float wrapDegrees(float f){f%=360;return f>=180?f-360:f< -180?f+360:f;}public static float approachDegrees(float a,float b,float step){return a+Math.max(-step,Math.min(step,wrapDegrees(b-a)));}public static float rotLerp(float t,float a,float b){return a+t*wrapDegrees(b-a);}}''',
'com/yourname/radaraddon/array/ArrayContent.java':'''package com.yourname.radaraddon.array;public class ArrayContent {public static Object CORE_ENTITY=new Object(),PATRIOT=new Object();}''',
'com/yourname/radaraddon/array/ArrayNetwork.java':'''package com.yourname.radaraddon.array;public class ArrayNetwork {public static void changed(Object o){}}''',
'com/yourname/radaraddon/block/entity/AesaArrayBlockEntity.java':'''package com.yourname.radaraddon.block.entity;
import net.minecraft.core.BlockPos;import net.minecraft.nbt.CompoundTag;import net.minecraft.world.level.Level;import net.minecraft.world.level.block.state.BlockState;import net.minecraft.world.phys.*;import net.minecraft.network.protocol.*;import net.minecraft.network.protocol.game.*;
public class AesaArrayBlockEntity {protected boolean syncDedicated(){return false;}protected BlockPos worldPosition;protected Level level;private BlockState state;
public AesaArrayBlockEntity(Object type,BlockPos p,BlockState s){worldPosition=p;state=s;}public void setLevel(Level l){level=l;}public BlockState getBlockState(){return state;}public void setChanged(){}public void setCallsign(String s){}public boolean isAntennaAvailable(){return true;}
public static void tick(Level l,BlockPos p,BlockState s,AesaArrayBlockEntity b){l.indexed++;}public Vec3 boresightWorld(){return new Vec3(0,0,-1);}public Vec3 worldCenter(){return Vec3.atCenterOf(worldPosition);}public AABB getRenderBoundingBox(){return new AABB(worldPosition);}
protected void saveAdditional(CompoundTag t){}public void load(CompoundTag t){}public CompoundTag saveWithoutMetadata(){CompoundTag t=new CompoundTag();saveAdditional(t);return t;}public CompoundTag getUpdateTag(){return saveWithoutMetadata();}public Packet<ClientGamePacketListener> getUpdatePacket(){return null;}}
''',
'com/yourname/radaraddon/campaign/CampaignBases.java':'''package com.yourname.radaraddon.campaign;import net.minecraft.world.level.Level;import net.minecraft.core.BlockPos;public class CampaignBases {public static Object at(Level l,BlockPos p){return null;}}''',
'com/yourname/radaraddon/radar/AntennaIndex.java':'''package com.yourname.radaraddon.radar;import net.minecraft.world.level.Level;import net.minecraft.core.BlockPos;public class AntennaIndex {public static void remove(Level l,BlockPos p){l.removed++;}}''',
'com/yourname/radaraddon/vs2/VsPhysics.java':'''package com.yourname.radaraddon.vs2;import net.minecraft.world.level.Level;import net.minecraft.core.BlockPos;import net.minecraft.world.phys.Vec3;
public class VsPhysics {public static boolean isLiveLevel(Level l){return l!=null&&l.live;}public static Object shipAt(Level l,BlockPos p){return l.ship?l:null;}public static Vec3 directionToWorld(Object s,Vec3 v,boolean r){return new Vec3(v.z(),v.y(),-v.x());}public static Vec3 pointToWorld(Object s,Vec3 v,boolean r){return new Vec3(v.z()-28000000+100,v.y(),-(v.x()-28000000)+200);}}
''',
'Probe.java':'''import com.yourname.radaraddon.array.*;import net.minecraft.core.BlockPos;import net.minecraft.world.level.Level;import net.minecraft.world.level.block.state.BlockState;import net.minecraft.nbt.CompoundTag;
public class Probe {static int n;static void ok(boolean v,String why){n++;if(!v)throw new AssertionError(why);}static boolean close(double a,double b){return Math.abs(a-b)<1e-5;}
public static void main(String[] args){
 BlockPos pos=new BlockPos(28000000,64,28000000);BlockState state=new BlockState(ArrayContent.PATRIOT);Level world=new Level();ArrayCoreEntity core=new ArrayCoreEntity(pos,state);core.setLevel(world);
 ok(core.isAntennaAvailable(),"default antenna active");
 ArrayPose aim=new ArrayPose(0,0,0,0,0,0,1,1,90,0);core.configure(aim,true);
 for(int i=0;i<15;i++)ArrayCoreEntity.tick(world,pos,state,core);
 ok(close(core.headYaw(1),90)&&close(core.headPitch(1),0),"servo reaches independent target");ok(close(core.boresightWorld().x(),-1),"scan follows actual servo");ok(world.indexed==15,"active index refresh");
 core.configure(aim,false);ok(!core.isAntennaAvailable()&&world.removed>0,"stow withdraws immediately");int old=world.indexed;
 for(int i=0;i<10;i++)ArrayCoreEntity.tick(world,pos,state,core);
 ok(close(core.headPitch(1),0)&&core.headLift(1)>0,"raise carriage before folding over tall cabin");
 for(int i=10;i<40;i++)ArrayCoreEntity.tick(world,pos,state,core);
 ok(world.indexed==old&&close(core.headYaw(1),0)&&close(core.headPitch(1),90),"folded never indexed, stows at neutral yaw");
 CompoundTag saved=core.getUpdateTag();ArrayCoreEntity restored=new ArrayCoreEntity(pos,state);restored.setLevel(world);restored.load(saved);
 ok(!restored.deployed()&&!restored.isAntennaAvailable()&&close(restored.headPitch(1),90),"reload preserves folded state");
 restored.configure(aim,true);for(int i=0;i<39;i++)ArrayCoreEntity.tick(world,pos,state,restored);ok(!restored.isAntennaAvailable(),"deployment waits for settling");ArrayCoreEntity.tick(world,pos,state,restored);ok(restored.isAntennaAvailable(),"deployment becomes active after 40 ticks");
 world.ship=true;ok(close(restored.boresightWorld().z(),1),"VS rotation applied after head rotation");ok(Math.abs(restored.worldCenter().x())<1000&&Math.abs(restored.worldCenter().z())<1000,"VS origin leaves 28-million shipyard");
 Level client=new Level();client.isClientSide=true;ArrayCoreEntity visual=new ArrayCoreEntity(pos,state);visual.setLevel(client);visual.configure(aim,false);for(int i=0;i<40;i++)ArrayCoreEntity.tick(client,pos,state,visual);visual.configure(aim,true);for(int i=0;i<40;i++)ArrayCoreEntity.tick(client,pos,state,visual);
 ok(visual.isAntennaAvailable()&&close(visual.progress(1),1),"client settling completes too");ok(client.indexed==0,"client never registers server antenna");
 client.live=false;float before=visual.headYaw(1);visual.configure(new ArrayPose(0,0,0,0,0,0,1,1,-90,0),true);ArrayCoreEntity.tick(client,pos,state,visual);ok(close(visual.headYaw(1),before),"fake level does not tick geometry");
 System.out.println("PASS "+n+" production core servo/deployment/index/NBT/VS-adapter assertions; live game NOT_RUN");}}
'''}

def main():
 for path,text in FILES.items():
  p=OUT/'src'/path;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf-8')
 sources=list((OUT/'src').rglob('*.java'))+[ROOT/'src/main/java/com/yourname/radaraddon/array'/f'{name}.java' for name in ['ArrayPose','ArrayPart','ArrayData','ArrayGeometry','ArrayCoreEntity']]
 subprocess.run(['javac','-encoding','UTF-8','-d',str(OUT/'classes')]+list(map(str,sources)),check=True)
 r=subprocess.run(['java','-cp',str(OUT/'classes'),'Probe'],capture_output=True,text=True)
 if r.returncode:print(r.stderr);r.check_returncode()
 print(r.stdout,end='');(OUT/'result.txt').write_text(r.stdout,encoding='utf-8')
if __name__=='__main__':main()
