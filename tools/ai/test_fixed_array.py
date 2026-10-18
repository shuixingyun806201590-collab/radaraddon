"""Run production settings, codec, placement alignment and packet handler with tiny Java fixtures.
Does not start Minecraft or simulate actual radar contacts.
"""
from pathlib import Path
import subprocess
ROOT=Path(__file__).resolve().parents[2];OUT=ROOT/'build/fixed-array-test'
FILES={
'net/minecraft/nbt/CompoundTag.java':'''package net.minecraft.nbt; import java.util.*;public class CompoundTag {
Map<String,Object> m=new HashMap<>();public void putFloat(String k,float v){m.put(k,v);}public float getFloat(String k){return m.get(k) instanceof Float f?f:0;}
public void putBoolean(String k,boolean v){m.put(k,v);}public boolean getBoolean(String k){return Boolean.TRUE.equals(m.get(k));}
public void put(String k,CompoundTag v){m.put(k,v);}public CompoundTag getCompound(String k){return m.get(k) instanceof CompoundTag c?c:new CompoundTag();}
public boolean contains(String k,int type){return type==10?m.get(k) instanceof CompoundTag:m.containsKey(k);}}''',
'net/minecraft/core/BlockPos.java':'''package net.minecraft.core;public record BlockPos(int x,int y,int z){}''',
'net/minecraft/resources/ResourceLocation.java':'''package net.minecraft.resources;public record ResourceLocation(String key){}''',
'net/minecraft/network/FriendlyByteBuf.java':'''package net.minecraft.network;import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.resources.ResourceLocation;
public class FriendlyByteBuf {List<Object> values=new ArrayList<>();int i;public void writeFloat(float v){values.add(v);}public float readFloat(){return (Float)values.get(i++);}
public void writeBoolean(boolean v){values.add(v);}public boolean readBoolean(){return (Boolean)values.get(i++);}
public void writeBlockPos(BlockPos v){values.add(v);}public BlockPos readBlockPos(){return (BlockPos)values.get(i++);}
public void writeResourceLocation(ResourceLocation v){values.add(v);}public ResourceLocation readResourceLocation(){return (ResourceLocation)values.get(i++);}}''',
'net/minecraftforge/network/NetworkEvent.java':'''package net.minecraftforge.network;import fixture.Player;
public class NetworkEvent {public static class Context {public Player player;public boolean handled;public Player getSender(){return player;}public void enqueueWork(Runnable r){r.run();}public void setPacketHandled(boolean v){handled=v;}}}''',
'fixture/Player.java':'''package fixture;public class Player {public final World world=new World();public World level(){return world;}}''',
'fixture/World.java':'''package fixture;import net.minecraft.resources.ResourceLocation;import net.minecraft.core.BlockPos;
public class World {public Part part=new Part();public Dim dimension(){return new Dim();}public Object getBlockEntity(BlockPos pos){return part;}}''',
'fixture/Dim.java':'''package fixture;import net.minecraft.resources.ResourceLocation;public class Dim {public ResourceLocation location(){return new ResourceLocation("overworld");}}''',
'fixture/Part.java':'''package fixture;import com.yourname.radaraddon.array.*;public class Part implements ArrayPart {public int edits;public ArrayPose pose=ArrayPose.DEFAULT;public boolean enabled=true;public ArrayPose pose(){return pose;}public boolean deployed(){return enabled;}public void configure(ArrayPose p,boolean d){edits++;pose=p;enabled=d;}}''',
'com/yourname/radaraddon/array/ArrayNetwork.java':'''package com.yourname.radaraddon.array;import fixture.Player;import net.minecraft.core.BlockPos;public class ArrayNetwork {public static boolean allowed=true;public static boolean mayEdit(Player p,BlockPos pos){return allowed;}}''',
'Probe.java':'''import com.yourname.radaraddon.array.*;import net.minecraft.nbt.CompoundTag;import net.minecraft.network.FriendlyByteBuf;import net.minecraft.core.BlockPos;import net.minecraft.resources.ResourceLocation;import net.minecraftforge.network.NetworkEvent;import fixture.Player;
public class Probe {
static int count;static void ok(boolean v,String why){count++;if(!v)throw new AssertionError(why);}
static boolean near(double a,double b){return Math.abs(a-b)<1e-5;}static double dot(double[] a,double[] b){return a[0]*b[0]+a[1]*b[1]+a[2]*b[2];}
public static void main(String[] args){
 ok(ArrayPose.DEFAULT.valid(),"default valid");
 ok(new ArrayPose(180,-180,180,2,-2,2,.25f,2).valid(),"inclusive bounds");
 for(float bad:new float[]{Float.NaN,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY,181})ok(!new ArrayPose(bad,0,0,0,0,0,1,1).valid(),"reject invalid angle");
 ok(!new ArrayPose(0,0,0,2.01f,0,0,1,1).valid(),"offset bound");
 ok(!new ArrayPose(0,0,0,0,0,0,0,1).valid(),"zero size");
 ok(!new ArrayPose(0,0,0,0,0,0,1,Float.NaN).valid(),"invalid height");
 for(float yaw:new float[]{0,90,-90,180,27})for(float pitch:new float[]{0,15,90,-45}){
  ArrayPose p=new ArrayPose(yaw,pitch,33,0,0,0,1,1);double[] u=p.rotate(1,0,0),v=p.rotate(0,1,0),n=p.rotate(0,0,-1);
  ok(near(dot(n,n),1)&&near(dot(u,n),0)&&near(dot(v,n),0)&&near(dot(u,v),0),"orthonormal face "+yaw+" "+pitch);
 }
 double[] front=new ArrayPose(90,0,0,0,0,0,1,1).rotate(0,0,-1);ok(near(front[0],-1)&&near(front[2],0),"positive yaw faces west");
 front=new ArrayPose(0,30,0,0,0,0,1,1).rotate(0,0,-1);ok(near(front[1],.5),"positive pitch faces upward");
 ArrayPose pose=new ArrayPose(27,15,33,.2f,-.3f,.5f,1.4f,.7f,72,34);
 CompoundTag tag=new CompoundTag();ArrayData.save(tag,pose,false);ok(ArrayData.load(tag).equals(pose)&&!ArrayData.deployed(tag),"save reload all fields");
 ok(ArrayData.load(new CompoundTag()).equals(ArrayPose.DEFAULT)&&ArrayData.deployed(new CompoundTag()),"old empty NBT defaults");
 tag.getCompound("FixedArrayV1").putFloat("Yaw",Float.NaN);ok(ArrayData.load(tag).equals(ArrayPose.DEFAULT),"corrupt NBT repaired");
 FriendlyByteBuf buf=new FriendlyByteBuf();ArrayData.write(buf,pose);ok(ArrayData.read(buf).equals(pose),"wire roundtrip");
 for(float tilt:new float[]{0,15,30,45,-30}){
  ArrayPose source=new ArrayPose(0,tilt,0,0,0,0,1,1),target=source.adjacent(0,1,0);double[] v=source.rotate(0,1,0);
  ok(target!=null&&near(target.x(),v[0])&&near(1+target.y(),v[1])&&near(target.z(),v[2]),"shared edge "+tilt);
  double[] n=source.rotate(0,0,-1);ok(near(dot(new double[]{target.x(),1+target.y(),target.z()},n),0),"same plane "+tilt);
 }
 // A large wall is not restricted by number of tiles: stagger backing blocks to follow the tilted face.
 ArrayPose source=new ArrayPose(0,30,0,0,0,0,1,1);int py=0,pz=0;java.util.Set<String> occupied=new java.util.HashSet<>();occupied.add("0,0");
 for(int i=1;i<=64;i++){
  double ey=i*Math.cos(Math.PI/6),ez=i*.5,best=100;int ny=0,nz=0;
  for(int y=(int)Math.floor(ey)-1;y<=(int)Math.ceil(ey)+1;y++)for(int z=(int)Math.floor(ez)-1;z<=(int)Math.ceil(ez)+1;z++){
   double score=(y-ey)*(y-ey)+(z-ez)*(z-ez);
   if(!occupied.contains(y+","+z)&&score<best&&(y-py)*Math.cos(Math.PI/6)+(z-pz)*.5>0){best=score;ny=y;nz=z;}
  }
  ArrayPose target=source.adjacent(0,ny-py,nz-pz);ok(target!=null&&near(ny+target.y(),ey)&&near(nz+target.z(),ez),"64-row continuous wall "+i);source=target;py=ny;pz=nz;occupied.add(ny+","+nz);
 }
 double[] n=ArrayGeometry.normal(ArrayPose.DEFAULT,true,90,0);ok(near(n[0],-1)&&near(n[1],0),"independent head yaw");
 n=ArrayGeometry.normal(ArrayPose.DEFAULT,true,0,30);ok(near(n[1],.5),"independent head elevation");
 n=ArrayGeometry.normal(ArrayPose.DEFAULT,false,90,80);ok(near(n[2],-1),"naval fixed face ignores head servo");
 double[] c0=ArrayGeometry.center(ArrayPose.DEFAULT,true,0,15),c1=ArrayGeometry.center(ArrayPose.DEFAULT,true,90,15);
 ok(near(c0[1],c1[1])&&!near(c0[0],c1[0]),"head turns about fixed trunnion, not trailer origin");
 ArrayPose scaled=new ArrayPose(0,0,0,0,0,0,2,.5f);n=ArrayGeometry.normal(scaled,true,45,30);
 double yaw=Math.PI/4,pitch=Math.PI/6;double[] tangentX={Math.cos(yaw)*2,0,-Math.sin(yaw)},tangentY={Math.sin(yaw)*Math.sin(pitch)*2,Math.cos(pitch)*.5,Math.cos(yaw)*Math.sin(pitch)};
 ok(near(dot(n,tangentX),0)&&near(dot(n,tangentY),0),"nonuniform scale inverse transpose normal");
 ok(near(ArrayGeometry.lift(0),2.8)&&near(ArrayGeometry.lift(.4f),2.8)&&near(ArrayGeometry.lift(1),0),"carriage stow/deploy endpoints");
 NetworkEvent.Context c=new NetworkEvent.Context();c.player=new Player();BlockPos pos=new BlockPos(28000000,70,28000000);ResourceLocation dim=new ResourceLocation("overworld");
 ArrayEditPacket edit=new ArrayEditPacket(dim,pos,pose,false);buf=new FriendlyByteBuf();ArrayEditPacket.encode(edit,buf);ok(ArrayEditPacket.decode(buf).equals(edit),"packet including large shipyard pos roundtrip");
 ArrayEditPacket.handle(edit,()->c);ok(c.handled&&c.player.world.part.edits==1&&!c.player.world.part.enabled,"authorized edit applied");
 ArrayNetwork.allowed=false;ArrayEditPacket.handle(edit,()->c);ok(c.player.world.part.edits==1,"permission/range rejection honored");ArrayNetwork.allowed=true;
 ArrayEditPacket.handle(new ArrayEditPacket(new ResourceLocation("nether"),pos,pose,true),()->c);ok(c.player.world.part.edits==1,"stale dimension rejected");
 ArrayEditPacket.handle(new ArrayEditPacket(dim,pos,new ArrayPose(Float.NaN,0,0,0,0,0,1,1),true),()->c);ok(c.player.world.part.edits==1,"NaN packet rejected");
 c.player=null;ArrayEditPacket.handle(edit,()->c);ok(c.handled,"missing player safe");
 System.out.println("PASS "+count+" production pose/NBT/codec/alignment/packet assertions; live Minecraft and VS NOT_RUN");
}}
'''}

def main():
 for path,text in FILES.items():
  p=OUT/'src'/path;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf-8')
 sources=list((OUT/'src').rglob('*.java'))+[ROOT/'src/main/java/com/yourname/radaraddon/array'/f'{name}.java' for name in ['ArrayPose','ArrayPart','ArrayData','ArrayEditPacket','ArrayGeometry']]
 subprocess.run(['javac','-encoding','UTF-8','-d',str(OUT/'classes')]+list(map(str,sources)),check=True)
 r=subprocess.run(['java','-cp',str(OUT/'classes'),'Probe'],capture_output=True,text=True)
 if r.returncode:print(r.stderr);r.check_returncode()
 print(r.stdout,end='');(OUT/'result.txt').write_text(r.stdout,encoding='utf-8')
if __name__=='__main__':main()
