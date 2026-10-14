"""Real registry/codec/packet checks with a test-only third registration (kind 300).

The production catalog is copied into a temporary compilation with one extra descriptor;
no test projectile is written to production sources. Minecraft/Forge are boundary doubles.
"""
from pathlib import Path
import subprocess
import tempfile
from test_munition_runtime import STUBS
from test_munition_terrain import java_tools
from munition_registry_test_support import NAMES

ROOT=Path(__file__).resolve().parents[2]/'src/main/java/com/yourname/radaraddon'
S=dict(STUBS)
def augment(name,text):
    old=S[name];n=old.rfind('}');S[name]=old[:n]+text+old[n:]
augment('net/minecraft/world/entity/Entity.java','public int getId(){return 1;}')
S['net/minecraft/resources/ResourceLocation.java']='package net.minecraft.resources; public record ResourceLocation(String value) {public String toString(){return value;}}'
S['io/netty/handler/codec/DecoderException.java']='package io.netty.handler.codec; public class DecoderException extends RuntimeException {public DecoderException(String message){super(message);}}'
S['net/minecraftforge/network/NetworkEvent.java']='''package net.minecraftforge.network; public class NetworkEvent {public static class Context {public void enqueueWork(Runnable r){r.run();} public void setPacketHandled(boolean b){}}}'''
S['com/yourname/radaraddon/munition/runtime/net/MunitionClientBridge.java']='package com.yourname.radaraddon.munition.runtime.net; public class MunitionClientBridge {public static void accept(MunitionBatchPacket p){}}'
S['com/yourname/radaraddon/bread/entity/TestMunitionEntity.java']='''package com.yourname.radaraddon.bread.entity; public class TestMunitionEntity extends RocketstanshewuEntity {public TestMunitionEntity(net.minecraft.world.level.Level l){super(null,l);}}'''
S['net/minecraft/network/FriendlyByteBuf.java']=r'''
package net.minecraft.network;
import java.io.*;import java.util.UUID;import java.nio.charset.StandardCharsets;import net.minecraft.resources.ResourceLocation;
public class FriendlyByteBuf {
 private final ByteArrayOutputStream out=new ByteArrayOutputStream();private DataInputStream input;
 public FriendlyByteBuf(){}public FriendlyByteBuf(byte[] bytes){input=new DataInputStream(new ByteArrayInputStream(bytes));}
 public byte[] bytes(){return out.toByteArray();}
 public void writeByte(int n){out.write(n);}public int readUnsignedByte(){try{return input.readUnsignedByte();}catch(IOException e){throw new IllegalArgumentException(e);}}
 public void writeBoolean(boolean b){writeByte(b?1:0);}public boolean readBoolean(){return readUnsignedByte()!=0;}
 public void writeVarInt(int n){while((n&~127)!=0){writeByte(n&127|128);n>>>=7;}writeByte(n);}
 public int readVarInt(){int n=0;for(int s=0;s<35;s+=7){int b=readUnsignedByte();n|=(b&127)<<s;if((b&128)==0)return n;}throw new IllegalArgumentException("varint");}
 public void writeVarLong(long n){while((n&~127L)!=0){writeByte((int)n&127|128);n>>>=7;}writeByte((int)n);}
 public long readVarLong(){long n=0;for(int s=0;s<70;s+=7){int b=readUnsignedByte();n|=(long)(b&127)<<s;if((b&128)==0)return n;}throw new IllegalArgumentException("varlong");}
 public void writeLong(long n){for(int s=56;s>=0;s-=8)writeByte((int)(n>>>s));}public long readLong(){long n=0;for(int i=0;i<8;i++)n=n<<8|readUnsignedByte();return n;}
 public void writeDouble(double n){writeLong(Double.doubleToLongBits(n));}public double readDouble(){return Double.longBitsToDouble(readLong());}
 public void writeFloat(float n){int v=Float.floatToIntBits(n);for(int s=24;s>=0;s-=8)writeByte(v>>>s);}public float readFloat(){int n=0;for(int i=0;i<4;i++)n=n<<8|readUnsignedByte();return Float.intBitsToFloat(n);}
 public void writeUUID(UUID id){writeLong(id.getMostSignificantBits());writeLong(id.getLeastSignificantBits());}public UUID readUUID(){return new UUID(readLong(),readLong());}
 public void writeUtf(String s,int max){if(s.length()>max)throw new IllegalArgumentException("length");byte[] b=s.getBytes(StandardCharsets.UTF_8);writeVarInt(b.length);out.writeBytes(b);}
 public String readUtf(int max){int len=readVarInt();if(len<0||len>max*3)throw new IllegalArgumentException("length");byte[] b=new byte[len];for(int i=0;i<len;i++)b[i]=(byte)readUnsignedByte();String s=new String(b,StandardCharsets.UTF_8);if(s.length()>max)throw new IllegalArgumentException("length");return s;}
 public void writeResourceLocation(ResourceLocation id){writeUtf(id.toString(),32767);}public ResourceLocation readResourceLocation(){return new ResourceLocation(readUtf(32767));}
}
'''

HARNESS=r'''
import com.yourname.radaraddon.munition.runtime.*;import com.yourname.radaraddon.munition.runtime.net.*;
import com.yourname.radaraddon.bread.entity.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;
import net.minecraft.nbt.*;import net.minecraft.network.FriendlyByteBuf;import net.minecraft.resources.ResourceLocation;
import java.util.*;
public class RegistryChecks {
 static int cases;static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);cases++;}
 static void rejects(Runnable task,String msg){try{task.run();}catch(IllegalArgumentException|io.netty.handler.codec.DecoderException e){cases++;return;}throw new AssertionError(msg);}
 static MunitionDefinition copy(MunitionDefinition d,int kind,String id,Class<? extends Entity> type){return new MunitionDefinition(kind,id,type,d.profile(),d.factory(),d.blocksDetonation(),d.eventRadius(),d.impact(),d.visualStyle());}
 static class SubRocket extends RocketstanshewuEntity {SubRocket(ServerLevel l){super(null,l);}}
 static MunitionBatchPacket packet(MunitionRecord r){return new MunitionBatchPacket(UUID.randomUUID(),new ResourceLocation("minecraft:overworld"),77,List.of(MunitionSnapshot.of(r)),List.of(new MunitionRemoval(UUID.randomUUID(),9)));}
 static FriendlyByteBuf invalidType(String id,int version){FriendlyByteBuf b=new FriendlyByteBuf();b.writeUUID(UUID.randomUUID());b.writeResourceLocation(new ResourceLocation("minecraft:overworld"));b.writeLong(1);b.writeVarInt(1);b.writeUUID(UUID.randomUUID());b.writeVarLong(1);b.writeUtf(id,128);b.writeVarInt(version);return new FriendlyByteBuf(b.bytes());}
 public static void main(String[] args) {
  var bomb=MunitionTypes.CATALOG.requireKind(0);var rocket=MunitionTypes.CATALOG.requireKind(1);var third=MunitionTypes.CATALOG.requireKind(300);ServerLevel level=new ServerLevel();
  check(MunitionTypes.CATALOG.definitions().size()==11,"production AGM1-4 plus ordinance plus test-only third");
  for(int agm:new int[]{6,7,8,9}) check(MunitionTypes.CATALOG.requireKind(agm).guidance()!=MunitionGuidanceAdapter.NONE,"AGM observe adapter registered");
  var reverse=new MunitionCatalog(List.of(third,rocket,bomb));
  check(reverse.byId(bomb.id())==bomb&&reverse.byKind(300)==third,"lookup independent of registration order");
  check(reverse.byEntity(new SubRocket(level))==null,"unregistered subclass not adopted");
  check(reverse.byEntity(new Entity(level))==null,"unregistered entity remains legacy");
  rejects(()->new MunitionCatalog(List.of(bomb,copy(rocket,0,rocket.id(),rocket.entityClass()))),"duplicate kind");
  rejects(()->new MunitionCatalog(List.of(bomb,copy(rocket,1,bomb.id(),rocket.entityClass()))),"duplicate id");
  rejects(()->new MunitionCatalog(List.of(bomb,copy(rocket,1,rocket.id(),bomb.entityClass()))),"duplicate exact class");
  rejects(()->copy(bomb,4,"external:cannon",bomb.entityClass()),"foreign namespace denied");
  rejects(()->new MunitionRecord(UUID.randomUUID(),400),"unknown kind cannot become rocket");
  try{reverse.definitions().clear();throw new AssertionError("mutable registry");}catch(UnsupportedOperationException ok){cases++;}
  var wrong=copy(bomb,4,"radaraddon:wrong_factory",rocket.entityClass());
  try{wrong.create(level);throw new AssertionError("wrong factory admitted");}catch(IllegalStateException ok){cases++;}
  for(int kind:new int[]{0,1,2,3,4,6,7,8,9,300}){
   MunitionRecord r=new MunitionRecord(UUID.randomUUID(),kind);r.state.elapsedSeconds=.5;r.state.positionX=123;r.generation=7;
   r.representation=RepresentationAdapter.prepare(level,r);
   check(r.representation.getClass()==r.definition.entityClass(),"factory bound to registered type");
   CompoundTag t=MunitionCodec.save(r);check(t.getInt("schema")==MunitionCodec.VERSION&&t.getString("munitionId").equals(r.definition.id()),"canonical ID saved");
   MunitionRecord loaded=MunitionCodec.load(t);check(loaded!=null&&loaded.kind==kind&&loaded.id.equals(r.id)&&loaded.generation==8&&loaded.state.positionX==123&&loaded.state.elapsedSeconds==.5,"schema2 identity and flight preserved");
   var packet=packet(r);FriendlyByteBuf encoded=new FriendlyByteBuf();MunitionBatchPacket.encode(packet,encoded);
   var decoded=MunitionBatchPacket.decode(new FriendlyByteBuf(encoded.bytes()));check(decoded.equals(packet),"canonical wire roundtrip including third kind above byte range");
   FriendlyByteBuf inspect=new FriendlyByteBuf(encoded.bytes());inspect.readUUID();inspect.readResourceLocation();inspect.readLong();inspect.readVarInt();inspect.readUUID();inspect.readVarLong();
   check(inspect.readUtf(128).equals(r.definition.id()),"wire uses stable canonical ID instead of kind byte");
   if(kind<2){t.putInt("schema",1);t.remove("munitionId");loaded=MunitionCodec.load(t);check(loaded!=null&&loaded.kind==kind&&loaded.state.fuelMassKg==r.state.fuelMassKg&&loaded.generation==8,"schema1 migration retains original type fuel and generation");check(MunitionCodec.save(loaded).getInt("schema")==MunitionCodec.VERSION,"old save upgrades on next write");}
  }
  CompoundTag good=MunitionCodec.save(new MunitionRecord(UUID.randomUUID(),1));
  CompoundTag bad=good.copy();bad.putString("munitionId","radaraddon:missing");check(MunitionCodec.load(bad)==null,"unknown ID isolated");
  CompoundTag badVersion=good.copy();badVersion.putInt("profileVersion",999);check(MunitionCodec.load(badVersion)==null,"profile mismatch isolated");
  CompoundTag conflict=good.copy();conflict.putInt("kind",0);check(MunitionCodec.load(conflict)==null,"conflicting canonical and legacy identity rejected");
  CompoundTag old=good.copy();old.putInt("schema",1);old.putInt("kind",300);check(MunitionCodec.load(old)==null,"schema1 cannot invent a nonlegacy kind");old.remove("kind");check(MunitionCodec.load(old)==null,"schema1 missing kind not silently bomb");
  CompoundTag root=new CompoundTag();ListTag list=new ListTag();list.add(bad);list.add(badVersion);root.put("munitions",list);var data=MunitionSavedData.load(root);var again=MunitionSavedData.load(data.save(new CompoundTag()));check(again.unread.size()==2&&again.records.isEmpty(),"unknown payloads survive save/reload quarantine");
  rejects(()->MunitionBatchPacket.decode(invalidType("radaraddon:missing",1)),"unknown wire ID rejected");
  rejects(()->MunitionBatchPacket.decode(invalidType(rocket.id(),999)),"wrong wire profile rejected");
  FriendlyByteBuf huge=new FriendlyByteBuf();huge.writeUUID(UUID.randomUUID());huge.writeResourceLocation(new ResourceLocation("minecraft:overworld"));huge.writeLong(1);huge.writeVarInt(129);
  rejects(()->MunitionBatchPacket.decode(new FriendlyByteBuf(huge.bytes())),"bounded packet count");
  check(!new MunitionSnapshot(UUID.randomUUID(),1,999,-1,true,0,0,0,0,0,0,0,0,0,1).valid(),"invalid snapshot type rejected");
  CompoundTag seed=new CompoundTag();seed.putByteArray("ord_layout",new byte[]{0,1,3});seed.putInt("ord_fuel_l",1000);
  MunitionRecord he=new MunitionRecord(UUID.randomUUID(),5,seed);
  check(he.profile.id.equals("radaraddon:prototype_ordinance")&&he.profile.version==1,"kind 5 keeps the ordinance template");
  check(MunitionSnapshot.of(he).layout().equals(List.of(0,1,3)),"snapshot reads ord_layout from the profile seed");
  FriendlyByteBuf wire=new FriendlyByteBuf();MunitionBatchPacket.encode(packet(he),wire);
  var back=MunitionBatchPacket.decode(new FriendlyByteBuf(wire.bytes()));
  check(back.snapshots().get(0).layout().equals(List.of(0,1,3)),"layout bytes survive the munition channel");
  check(!back.snapshots().get(0).powered(),"cold engine survives wire roundtrip");
  var coldState=new com.yourname.radaraddon.flight.MunitionState();coldState.copyFrom(he.state);
  he.state.enginePhase=com.yourname.radaraddon.flight.MunitionState.ENGINE_BOOST;he.state.fuelMassKg=1;he.command.throttle=1;
  FriendlyByteBuf burning=new FriendlyByteBuf();MunitionBatchPacket.encode(packet(he),burning);
  check(MunitionBatchPacket.decode(new FriendlyByteBuf(burning.bytes())).snapshots().get(0).powered(),"burning engine survives wire roundtrip");
  he.waitingTerrain=true;check(!MunitionSnapshot.of(he).powered(),"terrain wait suppresses engine FX");he.waitingTerrain=false;
  he.pendingImpact=true;check(!MunitionSnapshot.of(he).powered(),"pending impact suppresses engine FX");he.pendingImpact=false;he.state.copyFrom(coldState);
  MunitionRecord reloaded=MunitionCodec.load(MunitionCodec.save(he));
  check(reloaded!=null&&reloaded.profileSeed.getByteArray("ord_layout")[1]==1,"saved profile seed keeps the tank segment");
  rejects(()->{FriendlyByteBuf bare=new FriendlyByteBuf();MunitionBatchPacket.encode(packet(new MunitionRecord(UUID.randomUUID(),5,new CompoundTag())),bare);},"kind 5 without a layout is not sent");
  CompoundTag unknown=new CompoundTag();unknown.putByteArray("ord_layout",new byte[]{0,1,99});
  rejects(()->{FriendlyByteBuf raw=new FriendlyByteBuf();MunitionBatchPacket.encode(packet(new MunitionRecord(UUID.randomUUID(),5,unknown)),raw);},"code above the kind limit is not written");
  System.out.println("PASS "+cases+" registry/migration/wire assertions; test-only third type; API doubles");
 }
}
'''

def main():
    files=[ROOT/'flight'/f'{n}.java' for n in ('MunitionProfile','MunitionState','FlightCommand','FlightGuidance','ControlSurfaceProfile','FlightMassCenters','FlightAssemblyInput','FlightAssemblyModule','FlightAssemblyEngine','EnvironmentSnapshot','FlightStepResult','FlightScratch')]
    files += [ROOT/'munition/runtime'/f'{n}.java' for n in ('MunitionRecord','MunitionHandle','MunitionCodec','MunitionSavedData','RepresentationAdapter','CloseMissileCommand','AgmCommand','GlideBombGuidance',*NAMES) if n!='MunitionTypes']
    S['com/yourname/radaraddon/munition/runtime/MunitionRuntime.java']='''package com.yourname.radaraddon.munition.runtime;
import net.minecraft.world.entity.Entity;
public final class MunitionRuntime { public static MunitionRecord live(Entity entity){return null;} }'''
    files += [ROOT/'munition/runtime/net'/f'{n}.java' for n in ('MunitionSnapshot','MunitionRemoval','MunitionBatchPacket')]
    fixture='''new MunitionDefinition(300,"radaraddon:test_rocket_300",com.yourname.radaraddon.bread.entity.TestMunitionEntity.class,MunitionProfile.prototypeRocket(),level->new com.yourname.radaraddon.bread.entity.TestMunitionEntity(level),entity->false,24,(l,e,p,t)->{},MunitionVisualStyle.NONE),'''
    S['com/yourname/radaraddon/munition/runtime/MunitionTypes.java']=(ROOT/'munition/runtime/MunitionTypes.java').read_text(encoding='utf-8').replace('new MunitionCatalog(List.of(','new MunitionCatalog(List.of('+fixture,1)
    javac,java=java_tools()
    with tempfile.TemporaryDirectory(prefix='munition-registry-') as folder:
        work=Path(folder)
        for name,body in S.items():
            path=work/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(body,encoding='utf-8')
        (work/'RegistryChecks.java').write_text(HARNESS,encoding='utf-8')
        subprocess.run([javac,'-encoding','UTF-8','-d',str(work/'out'),*map(str,files),*map(str,work.rglob('*.java'))],check=True)
        subprocess.run([java,'-cp',str(work/'out'),'RegistryChecks'],check=True)
if __name__=='__main__':main()
