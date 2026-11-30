"""Production GPS protocol/client bridge/service/worker checks with Minecraft and terrain boundary doubles."""
from pathlib import Path
import os, shutil, subprocess, tempfile
ROOT=Path(__file__).resolve().parents[2]
SRC=ROOT/'src/main/java'
GPS=SRC/'com/yourname/radaraddon/gps'
STUBS={
'net/minecraft/network/FriendlyByteBuf.java': r'''package net.minecraft.network;import java.io.*;import java.nio.*;import java.nio.charset.*;public class FriendlyByteBuf{
 ByteArrayOutputStream out=new ByteArrayOutputStream();ByteBuffer in;public FriendlyByteBuf(){}public FriendlyByteBuf(byte[] b){in=ByteBuffer.wrap(b);}public byte[] bytes(){return out.toByteArray();}public int readableBytes(){return in.remaining();}
 public void writeByte(int n){out.write(n);}public byte readByte(){return in.get();}public void writeInt(int n){for(int i=3;i>=0;i--)out.write(n>>(i*8));}public int readInt(){return in.getInt();}public void writeLong(long n){for(int i=7;i>=0;i--)out.write((int)(n>>(i*8)));}public long readLong(){return in.getLong();}public void writeShort(int n){out.write(n>>8);out.write(n);}public short readShort(){return in.getShort();}
 public void writeUUID(java.util.UUID id){writeLong(id.getMostSignificantBits());writeLong(id.getLeastSignificantBits());}public java.util.UUID readUUID(){return new java.util.UUID(readLong(),readLong());}
 public void writeUtf(String s,int cap){byte[] b=s.getBytes(StandardCharsets.UTF_8);int n=b.length;while((n&~127)!=0){writeByte((n&127)|128);n>>>=7;}writeByte(n);out.writeBytes(b);}public String readUtf(int cap){int n=0,shift=0;for(;;){int b=readByte()&255;n|=(b&127)<<shift;if((b&128)==0)break;if((shift+=7)>28)throw new IllegalArgumentException();}if(n<0||n>cap*3||n>readableBytes())throw new IllegalArgumentException();byte[] b=new byte[n];in.get(b);try{String s=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString();if(s.length()>cap)throw new IllegalArgumentException();return s;}catch(CharacterCodingException e){throw new IllegalArgumentException();}}
}''',
'net/minecraft/resources/ResourceLocation.java': '''package net.minecraft.resources;public record ResourceLocation(String text){public ResourceLocation(String ns,String path){this(ns+":"+path);}public String toString(){return text;}}''',
'net/minecraft/resources/ResourceKey.java': '''package net.minecraft.resources;public record ResourceKey(String text){public ResourceLocation location(){return new ResourceLocation(text);}}''',
'net/minecraft/network/Connection.java': 'package net.minecraft.network;public class Connection{public boolean present=true;}',
'net/minecraft/client/multiplayer/ClientLevel.java': '''package net.minecraft.client.multiplayer;import net.minecraft.resources.ResourceKey;public class ClientLevel{public String dim="minecraft:overworld";public ResourceKey dimension(){return new ResourceKey(dim);}}''',
'net/minecraft/client/multiplayer/ClientPacketListener.java': '''package net.minecraft.client.multiplayer;public class ClientPacketListener{public final net.minecraft.network.Connection connection=new net.minecraft.network.Connection();public net.minecraft.network.Connection getConnection(){return connection;}}''',
'net/minecraft/client/Minecraft.java': '''package net.minecraft.client;public class Minecraft{static final Minecraft INSTANCE=new Minecraft();public net.minecraft.client.multiplayer.ClientLevel level;public net.minecraft.client.multiplayer.ClientPacketListener connection=new net.minecraft.client.multiplayer.ClientPacketListener();public static Minecraft getInstance(){return INSTANCE;}public net.minecraft.client.multiplayer.ClientPacketListener getConnection(){return connection;}}''',
'net/minecraft/server/MinecraftServer.java': '''package net.minecraft.server;import java.util.*;import net.minecraft.server.level.ServerPlayer;public class MinecraftServer{public int tick;public final PlayerList players=new PlayerList();public int getTickCount(){return tick;}public PlayerList getPlayerList(){return players;}public static class PlayerList{public final Map<UUID,ServerPlayer> all=new HashMap<>();public ServerPlayer getPlayer(UUID id){return all.get(id);}}}''',
'net/minecraft/server/level/ServerLevel.java': '''package net.minecraft.server.level;import net.minecraft.server.MinecraftServer;import net.minecraft.resources.ResourceKey;public class ServerLevel{public final MinecraftServer server;public boolean live=true,supported=true,fail;public String dim="minecraft:overworld";public final Source source=new Source();public ServerLevel(MinecraftServer s){server=s;}public MinecraftServer getServer(){return server;}public ResourceKey dimension(){return new ResourceKey(dim);}public Source getChunkSource(){return source;}public static class Source{public Object generator=new Object(),random=new Object();public Object getGenerator(){return generator;}public Object randomState(){return random;}}}''',
'net/minecraft/server/level/ServerPlayer.java': '''package net.minecraft.server.level;import java.util.UUID;public class ServerPlayer{public UUID id=UUID.randomUUID();public ServerLevel level;public double x,z;public boolean alive=true,removed;public ServerPlayer(ServerLevel l){level=l;l.server.players.all.put(id,this);}public ServerLevel serverLevel(){return level;}public ServerLevel level(){return level;}public UUID getUUID(){return id;}public double getX(){return x;}public double getZ(){return z;}public boolean isAlive(){return alive;}public boolean isRemoved(){return removed;}}''',
'net/minecraftforge/eventbus/api/SubscribeEvent.java': 'package net.minecraftforge.eventbus.api;public @interface SubscribeEvent{}',
'net/minecraftforge/fml/common/Mod.java': 'package net.minecraftforge.fml.common;public @interface Mod{public @interface EventBusSubscriber{String modid();Bus bus();public enum Bus{MOD,FORGE}}}',
'net/minecraftforge/fml/event/lifecycle/FMLCommonSetupEvent.java': 'package net.minecraftforge.fml.event.lifecycle;public class FMLCommonSetupEvent{public void enqueueWork(Runnable r){r.run();}}',
'net/minecraftforge/event/TickEvent.java': '''package net.minecraftforge.event;import net.minecraft.server.MinecraftServer;public class TickEvent{public enum Phase{START,END}public static class ServerTickEvent{public Phase phase=Phase.END;private final MinecraftServer server;public ServerTickEvent(MinecraftServer s){server=s;}public MinecraftServer getServer(){return server;}}}''',
'net/minecraftforge/event/entity/player/PlayerEvent.java': '''package net.minecraftforge.event.entity.player;import net.minecraft.server.level.ServerPlayer;public class PlayerEvent{public record PlayerLoggedOutEvent(ServerPlayer player){public ServerPlayer getEntity(){return player;}}public record PlayerChangedDimensionEvent(ServerPlayer player){public ServerPlayer getEntity(){return player;}}}''',
'net/minecraftforge/event/level/LevelEvent.java': 'package net.minecraftforge.event.level;public class LevelEvent{public record Unload(Object level){public Object getLevel(){return level;}}}',
'net/minecraftforge/event/server/ServerStoppedEvent.java': 'package net.minecraftforge.event.server;public class ServerStoppedEvent{}',
'net/minecraftforge/network/NetworkDirection.java': 'package net.minecraftforge.network;public enum NetworkDirection{PLAY_TO_SERVER,PLAY_TO_CLIENT}',
'net/minecraftforge/network/NetworkEvent.java': '''package net.minecraftforge.network;import net.minecraft.server.level.ServerPlayer;public class NetworkEvent{public static class Context{public ServerPlayer sender;public net.minecraft.network.Connection connection;public boolean handled;public ServerPlayer getSender(){return sender;}public net.minecraft.network.Connection getNetworkManager(){return connection;}public void enqueueWork(Runnable r){r.run();}public void setPacketHandled(boolean b){handled=b;}}}''',
'net/minecraftforge/network/PacketDistributor.java': '''package net.minecraftforge.network;import java.util.function.Supplier;public class PacketDistributor{public static final PacketDistributor PLAYER=new PacketDistributor();public Object with(Supplier<?> s){return s.get();}}''',
'net/minecraftforge/network/NetworkRegistry.java': '''package net.minecraftforge.network;import java.util.function.*;import net.minecraft.resources.ResourceLocation;import net.minecraftforge.network.simple.SimpleChannel;public class NetworkRegistry{public static final String ABSENT="ABSENT",ACCEPTVANILLA="ACCEPTVANILLA";public static Predicate<String> accepted;public static SimpleChannel newSimpleChannel(ResourceLocation id,Supplier<String> version,Predicate<String> a,Predicate<String>b){accepted=a;return new SimpleChannel();}}''',
'net/minecraftforge/network/simple/SimpleChannel.java': '''package net.minecraftforge.network.simple;import java.util.*;import java.util.function.*;import net.minecraft.network.*;import net.minecraftforge.network.*;public class SimpleChannel{public static final List<Integer> ids=new ArrayList<>();public static final List<NetworkDirection> directions=new ArrayList<>();public static final List<Object> toClient=new ArrayList<>(),toServer=new ArrayList<>();public static boolean fail;public <T>void registerMessage(int id,Class<T> type,BiConsumer<T,FriendlyByteBuf> enc,Function<FriendlyByteBuf,T> dec,BiConsumer<T,Supplier<NetworkEvent.Context>> handler,Optional<NetworkDirection> dir){ids.add(id);directions.add(dir.orElseThrow());}public void send(Object target,Object packet){toClient.add(packet);}public void sendToServer(Object packet){if(fail)throw new IllegalStateException();toServer.add(packet);}public boolean isRemotePresent(Connection c){return c.present;}}''',
'com/yourname/radaraddon/RadarAddonMod.java': '''package com.yourname.radaraddon;public class RadarAddonMod{public static final Log LOGGER=new Log();public static class Log{public int count;public void warn(String m,Object...a){count++;}}}''',
'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java': '''package com.yourname.radaraddon.vs2;public class VS2ReflectionHelper{public static boolean isLiveMinecraftLevel(net.minecraft.server.level.ServerLevel l){return l!=null&&l.live;}}''',
'com/yourname/radaraddon/network/SafeClientDispatch.java': '''package com.yourname.radaraddon.network;public class SafeClientDispatch{public static void run(String c,String m,Class<?> type,Object p){try{Class.forName(c).getMethod(m,type).invoke(null,p);}catch(Exception e){throw new RuntimeException(e);}}}''',
'com/yourname/radaraddon/gps/GpsSeedBlueprint.java': 'package com.yourname.radaraddon.gps;record GpsSeedBlueprint(boolean fail){}',
'com/yourname/radaraddon/gps/GpsAtlasService.java': 'package com.yourname.radaraddon.gps;public final class GpsAtlasService{public static void request(net.minecraft.server.level.ServerPlayer p,GpsAtlasRequestPacket r){}}',
'com/yourname/radaraddon/gps/GpsSeedCapture.java': '''package com.yourname.radaraddon.gps;final class GpsSeedCapture{static int calls;static GpsSeedBlueprint capture(net.minecraft.server.level.ServerLevel l){if(Thread.currentThread().getName().contains("gps-seed"))throw new AssertionError("capture in worker");calls++;return l.supported?new GpsSeedBlueprint(l.fail):null;}}''',
'com/yourname/radaraddon/gps/GpsSeedSampler.java': '''package com.yourname.radaraddon.gps;import java.util.concurrent.*;import java.util.concurrent.atomic.AtomicInteger;final class GpsSeedSampler{static volatile CountDownLatch gate,entered;static final AtomicInteger calls=new AtomicInteger();private final GpsSeedBlueprint data;GpsSeedSampler(GpsSeedBlueprint b){data=b;}GpsMapSample sample(int x,int z,int step){if(!Thread.currentThread().getName().equals("radaraddon-gps-seed"))throw new AssertionError("sample on live thread");calls.incrementAndGet();if(gate!=null){entered.countDown();try{gate.await();}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException();}}if(data.fail())throw new IllegalArgumentException();return new GpsMapSample(x,z,step,0xff128840,70);}}''',
}
JAVA=r'''
package com.yourname.radaraddon.gps;
import java.util.*;import java.nio.*;import java.util.concurrent.*;import java.util.function.*;
import net.minecraft.network.FriendlyByteBuf;import net.minecraft.server.MinecraftServer;import net.minecraft.server.level.*;
import net.minecraftforge.network.*;import net.minecraftforge.network.simple.SimpleChannel;import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;import net.minecraftforge.event.level.LevelEvent;import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraft.client.Minecraft;import net.minecraft.client.multiplayer.ClientLevel;import com.yourname.radaraddon.client.worldmap.WorldMapPreview;
public class GpsSeedProbe{
 static int checks;static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static void rejects(Runnable r,String why){checks++;try{r.run();}catch(RuntimeException expected){return;}throw new AssertionError("accepted "+why);}
 static Object field(Class<?> c,String n)throws Exception{var f=c.getDeclaredField(n);f.setAccessible(true);return f.get(null);}
 static void set(Class<?> c,String n,Object v)throws Exception{var f=c.getDeclaredField(n);f.setAccessible(true);f.set(null,v);}
 static void waitFor(BooleanSupplier done,Runnable tick)throws Exception{long end=System.nanoTime()+8_000_000_000L;while(!done.getAsBoolean()){if(System.nanoTime()>end)throw new AssertionError("timeout");tick.run();Thread.sleep(3);}}
 static GpsMapResponsePacket response(GpsMapRequestPacket q,String dim,byte state){int[] c=new int[state==0?64:0];short[] h=new short[c.length];Arrays.fill(c,0xff128840);Arrays.fill(h,(short)70);return new GpsMapResponsePacket(q.session(),dim,q.x(),q.z(),q.step(),state,c,h);}
 static GpsMapRequestPacket sent(){return (GpsMapRequestPacket)SimpleChannel.toServer.get(SimpleChannel.toServer.size()-1);}
 static GpsMapResponsePacket replied(){return (GpsMapResponsePacket)SimpleChannel.toClient.get(SimpleChannel.toClient.size()-1);}
 static void reset(){GpsSeedService.stop(new ServerStoppedEvent());GpsSeedSampler.gate=null;GpsSeedSampler.entered=null;SimpleChannel.toClient.clear();SimpleChannel.toServer.clear();WorldMapPreview.onLogout();}
 public static void main(String[] args)throws Exception{
  GpsMapNetwork.register();GpsMapNetwork.register();ok(SimpleChannel.ids.equals(List.of(0,1,2,3,4)),"world hello appended after seed and atlas IDs, registered once");
  ok(SimpleChannel.directions.equals(List.of(NetworkDirection.PLAY_TO_SERVER,NetworkDirection.PLAY_TO_CLIENT,NetworkDirection.PLAY_TO_SERVER,NetworkDirection.PLAY_TO_CLIENT,NetworkDirection.PLAY_TO_CLIENT)),"request/reply/hello wire directions fixed");
  ok(NetworkRegistry.accepted.test("3")&&NetworkRegistry.accepted.test(NetworkRegistry.ABSENT)&&!NetworkRegistry.accepted.test("2")&&!NetworkRegistry.accepted.test("1"),"optional absent peer but reject incompatible wire version");
  for(int step:new int[]{1,2,4,8,16,32,64,128,256}){
   int x=GpsMapRules.origin(-1,step),z=GpsMapRules.origin(-8193,step);ok(x<0&&GpsMapRules.tile(x,z,step),"negative alignment "+step);
   var q=new GpsMapRequestPacket(44,x,z,step);var buf=new FriendlyByteBuf();GpsMapRequestPacket.encode(q,buf);ok(buf.bytes().length==20&&GpsMapRequestPacket.decode(new FriendlyByteBuf(buf.bytes())).equals(q),"bounded request roundtrip "+step);
   var p=response(q,"minecraft:overworld",(byte)0);buf=new FriendlyByteBuf();GpsMapResponsePacket.encode(p,buf);var read=GpsMapResponsePacket.decode(new FriendlyByteBuf(buf.bytes()));ok(Arrays.equals(p.colors(),read.colors())&&Arrays.equals(p.heights(),read.heights()),"response fixed arrays roundtrip "+step);
  }
  for(int step:new int[]{0,-1,3,255,512,Integer.MAX_VALUE})rejects(()->new GpsMapRequestPacket(1,0,0,step),"bad step "+step);
  rejects(()->new GpsMapRequestPacket(1,1,0,4),"unaligned tile");rejects(()->new GpsMapRequestPacket(1,Integer.MIN_VALUE,0,1),"outside world");
  rejects(()->GpsMapRequestPacket.decode(new FriendlyByteBuf(new byte[19])),"short request");rejects(()->GpsMapRequestPacket.decode(new FriendlyByteBuf(new byte[21])),"long request");
  var valid=response(new GpsMapRequestPacket(1,0,0,1),"minecraft:overworld",(byte)0);var out=new FriendlyByteBuf();GpsMapResponsePacket.encode(valid,out);byte[] encoded=out.bytes();
  for(int n:new int[]{0,8,9,25,encoded.length-1})rejects(()->GpsMapResponsePacket.decode(new FriendlyByteBuf(Arrays.copyOf(encoded,n))),"truncated response "+n);
  rejects(()->GpsMapResponsePacket.decode(new FriendlyByteBuf(Arrays.copyOf(encoded,encoded.length+1))),"trailing response");
  out=new FriendlyByteBuf();out.writeLong(1);out.writeUtf("a".repeat(129),200);byte[] longDim=out.bytes();rejects(()->GpsMapResponsePacket.decode(new FriendlyByteBuf(longDim)),"overlong dimension before allocating data");
  rejects(()->new GpsMapResponsePacket(1,"../world",0,0,1,(byte)0,new int[64],new short[64]),"invalid dimension");
  rejects(()->new GpsMapResponsePacket(1,"minecraft:overworld",0,0,1,(byte)9,new int[0],new short[0]),"unknown status");
  rejects(()->new GpsMapResponsePacket(1,"minecraft:overworld",0,0,1,(byte)0,new int[63],new short[64]),"short array");
  ok(!GpsMapRules.inRange(Double.NaN,0,0,0,1)&&!GpsMapRules.inRange(0,0,100000,0,1),"finite position and server range");
  Minecraft mc=Minecraft.getInstance();ClientLevel cl=new ClientLevel();mc.level=cl;
  ok(WorldMapPreview.request(mc,cl,3,5,16),"client queues first request");var q=sent();int sends=SimpleChannel.toServer.size();
  ok(WorldMapPreview.request(mc,cl,4,6,16)&&SimpleChannel.toServer.size()==sends,"same grid coalesces request");
  WorldMapPreview.accept(response(q,"minecraft:the_nether",(byte)0));ok(WorldMapPreview.poll()==null,"wrong dimension response never applied");
  var wrong=new GpsMapRequestPacket(q.session()+1,q.x(),q.z(),q.step());WorldMapPreview.accept(response(wrong,"minecraft:overworld",(byte)0));ok(WorldMapPreview.poll()==null,"wrong session never applied");
  WorldMapPreview.accept(response(q,"minecraft:overworld",(byte)0));var sample=WorldMapPreview.poll();ok(sample.wx()==0&&sample.wz()==0&&sample.step()==16&&sample.y()==70,"accepted data becomes typed predicted samples");
  int count=1;while(WorldMapPreview.poll()!=null)count++;ok(count==64,"exactly one fixed grid published");
  ok(WorldMapPreview.request(mc,cl,4,6,16)&&SimpleChannel.toServer.size()==sends,"completed grid deduplication");
  ok(WorldMapPreview.poll()==null,"seed replay debounce avoids duplicate queue entries");
  var saved=((Map<?,?>)field(WorldMapPreview.class,"COMPLETE")).values().iterator().next();
  var queuedAt=saved.getClass().getDeclaredField("queuedAt");queuedAt.setAccessible(true);queuedAt.setLong(saved,System.nanoTime()-2_000_000_000L);
  ok(WorldMapPreview.request(mc,cl,4,6,16)&&SimpleChannel.toServer.size()==sends,"evicted live seed tile replays full cache without network");
  count=0;while(WorldMapPreview.poll()!=null)count++;ok(count==64,"cached seed restores every sample");
  ok(WorldMapPreview.request(mc,cl,128,0,16),"queue a separate mixed-void real reply");var mixed=sent();
  var palette=new int[64];Arrays.fill(palette,0xff338855);palette[0]=palette[63]=0;
  WorldMapPreview.accept(new GpsMapResponsePacket(mixed.session(),"minecraft:overworld",mixed.x(),mixed.z(),mixed.step(),GpsMapRules.OK,palette,new short[64]));
  var empty=(Map<?,?>)field(WorldMapPreview.class,"EMPTY_COLUMNS");
  ok(empty.get(new GpsMapTileKey(128,0,16)).equals(1L|Long.MIN_VALUE),"real OK bridge keeps exactly the two empty cells, including the high bit");
  ((Map<?,?>)field(WorldMapPreview.class,"COMPLETE")).clear();
  ok(empty.size()==1,"void knowledge survives payload eviction for the same connection");
  mc.connection=new net.minecraft.client.multiplayer.ClientPacketListener();
  ok(WorldMapPreview.poll()==null&&((Map<?,?>)field(WorldMapPreview.class,"COMPLETE")).isEmpty(),"same level with new connection clears seed cache");
  ok(empty.isEmpty(),"previous connection void metadata cannot leak into a different world");
  WorldMapPreview.onLogout();WorldMapPreview.request(mc,cl,0,0,16);var fresh=sent();WorldMapPreview.accept(response(q,"minecraft:overworld",(byte)0));ok(WorldMapPreview.poll()==null,"late old world response rejected after reconnect");
  WorldMapPreview.accept(response(fresh,"minecraft:overworld",GpsMapRules.BUSY));ok(!WorldMapPreview.request(mc,cl,0,0,16)&&WorldMapPreview.status().contains("忙")&&!WorldMapPreview.unavailable(),"busy request remains retryable with backoff");
  set(WorldMapPreview.class,"cooldownUntil",0L);ok(WorldMapPreview.request(mc,cl,0,0,16),"busy can retry same key");
  WorldMapPreview.accept(response(sent(),"minecraft:overworld",(byte)0));mc.level=new ClientLevel();ok(WorldMapPreview.poll()==null,"already queued old samples revoked on world switch");
  cl=mc.level;mc.connection.connection.present=false;ok(!WorldMapPreview.request(mc,cl,0,0,16)&&WorldMapPreview.status().contains("不支持")&&WorldMapPreview.unavailable(),"old servers fall back honestly");mc.connection.connection.present=true;
  WorldMapPreview.onLogout();ok(!WorldMapPreview.unavailable(),"availability belongs to the session");WorldMapPreview.request(mc,cl,0,0,16);WorldMapPreview.accept(response(sent(),"minecraft:overworld",GpsMapRules.UNSUPPORTED));ok(WorldMapPreview.unavailable(),"unsupported status permits independent observed/DH sampling");
  WorldMapPreview.onLogout();SimpleChannel.fail=true;ok(!WorldMapPreview.request(mc,cl,0,0,16),"disconnect during send cannot crash engine");SimpleChannel.fail=false;WorldMapPreview.onLogout();
  for(int i=0;i<4;i++)ok(WorldMapPreview.request(mc,cl,i*128,0,16),"client outstanding budget accepts "+i);
  ok(!WorldMapPreview.request(mc,cl,512,0,16),"client outstanding hard cap");
  @SuppressWarnings("unchecked") Map<GpsMapTileKey,Long> pending=(Map<GpsMapTileKey,Long>)field(WorldMapPreview.class,"PENDING");pending.replaceAll((k,v)->System.nanoTime()-16_000_000_000L);
  WorldMapPreview.tick(mc,cl);ok(pending.isEmpty()&&WorldMapPreview.status().contains("超时"),"timed out requests free budget and permit future retry");
  reset();MinecraftServer server=new MinecraftServer();ServerLevel level=new ServerLevel(server);ServerPlayer player=new ServerPlayer(level);
  final MinecraftServer firstServer=server;Runnable tick=()->GpsSeedService.tick(new TickEvent.ServerTickEvent(firstServer));GpsSeedService.request(player,new GpsMapRequestPacket(1,0,0,16));
  waitFor(()->!SimpleChannel.toClient.isEmpty(),tick);ok(replied().status()==0&&replied().heights()[0]==70,"real service/worker yields prediction");
  int calls=GpsSeedSampler.calls.get();GpsSeedService.request(player,new GpsMapRequestPacket(1,0,0,16));ok(replied().status()==0&&GpsSeedSampler.calls.get()==calls,"server tile cache avoids repeated generation");
  GpsSeedService.request(player,new GpsMapRequestPacket(1,200064,0,16));ok(replied().status()==GpsMapRules.OUTSIDE,"server range checked before sampling");
  GpsSeedService.request(player,new GpsMapRequestPacket(1,0,0,16));GpsSeedService.request(player,new GpsMapRequestPacket(2,0,0,16));ok(replied().status()==GpsMapRules.BUSY,"rotating session cannot reset rate limiter");
  server.tick+=5;GpsSeedService.request(player,new GpsMapRequestPacket(2,0,0,16));ok(replied().status()==0,"request credit refills over time");
  reset();server=new MinecraftServer();level=new ServerLevel(server);level.supported=false;player=new ServerPlayer(level);GpsSeedService.request(player,new GpsMapRequestPacket(1,0,0,16));ok(replied().status()==GpsMapRules.UNSUPPORTED,"custom generator explicit unsupported");
  reset();server=new MinecraftServer();level=new ServerLevel(server);player=new ServerPlayer(level);GpsSeedSampler.gate=new CountDownLatch(1);GpsSeedSampler.entered=new CountDownLatch(1);
  GpsSeedService.request(player,new GpsMapRequestPacket(9,0,0,16));ok(GpsSeedSampler.entered.await(3,TimeUnit.SECONDS),"background worker entered detached sampler");
  GpsSeedService.logout(new PlayerEvent.PlayerLoggedOutEvent(player));GpsSeedSampler.gate.countDown();Thread.sleep(60);GpsSeedService.tick(new TickEvent.ServerTickEvent(server));ok(SimpleChannel.toClient.isEmpty(),"logout drops pending old worker output");
  reset();server=new MinecraftServer();level=new ServerLevel(server);player=new ServerPlayer(level);GpsSeedSampler.gate=new CountDownLatch(1);GpsSeedSampler.entered=new CountDownLatch(1);
  GpsSeedService.request(player,new GpsMapRequestPacket(10,0,0,16));GpsSeedSampler.entered.await(3,TimeUnit.SECONDS);GpsSeedService.unload(new LevelEvent.Unload(level));GpsSeedSampler.gate.countDown();Thread.sleep(60);GpsSeedService.tick(new TickEvent.ServerTickEvent(server));ok(SimpleChannel.toClient.isEmpty(),"dimension unload revokes running results");
  reset();server=new MinecraftServer();level=new ServerLevel(server);player=new ServerPlayer(level);level.fail=true;GpsSeedService.request(player,new GpsMapRequestPacket(11,0,0,16));final MinecraftServer brokenServer=server;
  waitFor(()->!SimpleChannel.toClient.isEmpty(),()->GpsSeedService.tick(new TickEvent.ServerTickEvent(brokenServer)));ok(replied().status()==GpsMapRules.FAILED,"sampling exception produces visible failure response");
  server.tick+=5;calls=GpsSeedSampler.calls.get();GpsSeedService.request(player,new GpsMapRequestPacket(11,128,0,16));ok(replied().status()==GpsMapRules.FAILED&&GpsSeedSampler.calls.get()==calls,"failed dimension does not busy-loop generator");
  reset();server=new MinecraftServer();level=new ServerLevel(server);player=new ServerPlayer(level);ServerPlayer other=new ServerPlayer(level);GpsSeedSampler.gate=new CountDownLatch(1);GpsSeedSampler.entered=new CountDownLatch(1);calls=GpsSeedSampler.calls.get();
  GpsSeedService.request(player,new GpsMapRequestPacket(12,0,0,16));GpsSeedSampler.entered.await(3,TimeUnit.SECONDS);GpsSeedService.request(other,new GpsMapRequestPacket(99,0,0,16));
  ok(((Map<?,?>)field(GpsSeedService.class,"PENDING")).size()==1,"two players share one tile computation");GpsSeedSampler.gate.countDown();final MinecraftServer sharedServer=server;
  waitFor(()->SimpleChannel.toClient.size()==2,()->GpsSeedService.tick(new TickEvent.ServerTickEvent(sharedServer)));ok(GpsSeedSampler.calls.get()-calls==64,"shared grid samples only once");
  reset();server=new MinecraftServer();level=new ServerLevel(server);GpsSeedSampler.gate=new CountDownLatch(1);GpsSeedSampler.entered=new CountDownLatch(1);
  for(int i=0;i<40;i++){ServerPlayer p=new ServerPlayer(level);GpsSeedService.request(p,new GpsMapRequestPacket(1,i*128,0,16));}
  ok(((Map<?,?>)field(GpsSeedService.class,"PENDING")).size()==32,"global pending hard cap");ok(SimpleChannel.toClient.size()==8&&replied().status()==GpsMapRules.BUSY,"saturation gives explicit busy responses");
  ok(((java.util.concurrent.BlockingQueue<?>)field(GpsSeedService.class,"JOBS")).size()<=32,"bounded worker queue");GpsSeedSampler.gate.countDown();
  reset();server=new MinecraftServer();level=new ServerLevel(server);player=new ServerPlayer(level);GpsSeedSampler.gate=new CountDownLatch(1);GpsSeedSampler.entered=new CountDownLatch(1);
  GpsSeedService.request(player,new GpsMapRequestPacket(1,0,0,16));GpsSeedSampler.entered.await(3,TimeUnit.SECONDS);level.source.generator=new Object();GpsSeedService.request(player,new GpsMapRequestPacket(1,128,0,16));GpsSeedSampler.gate.countDown();final MinecraftServer replacedServer=server;
  waitFor(()->!SimpleChannel.toClient.isEmpty(),()->GpsSeedService.tick(new TickEvent.ServerTickEvent(replacedServer)));ok(SimpleChannel.toClient.size()==1&&replied().x()==128,"generator replacement revokes old running tile");
  reset();server=new MinecraftServer();level=new ServerLevel(server);player=new ServerPlayer(level);GpsSeedSampler.gate=new CountDownLatch(1);GpsSeedSampler.entered=new CountDownLatch(1);
  GpsSeedService.request(player,new GpsMapRequestPacket(1,0,0,16));GpsSeedSampler.entered.await(3,TimeUnit.SECONDS);
  GpsSeedService.request(player,new GpsMapRequestPacket(2,0,0,16));GpsSeedSampler.gate.countDown();final MinecraftServer retryServer=server;
  waitFor(()->!SimpleChannel.toClient.isEmpty(),()->GpsSeedService.tick(new TickEvent.ServerTickEvent(retryServer)));ok(SimpleChannel.toClient.size()==1&&replied().session()==2&&replied().status()==0,"cancelled old job cannot consume or fail replacement same-key work");
  reset();System.out.println("PASS: "+checks+" GPS protocol/client/session/service/worker checks (worldgen boundary doubles; real server NOT_RUN)");
 }
}'''

def main():
 home=Path(os.environ.get('JAVA_HOME','C:/Program Files/BellSoft/LibericaJDK-17'));javac=home/'bin/javac.exe';java=home/'bin/java.exe'
 if not javac.exists():javac=shutil.which('javac');java=shutil.which('java')
 with tempfile.TemporaryDirectory(prefix='gps-seed-') as tmp:
  work=Path(tmp);files=[]
  for name,content in STUBS.items():
   p=work/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(content,encoding='utf8');files.append(p)
  probe=work/'GpsSeedProbe.java';probe.write_text(JAVA,encoding='utf8');files.append(probe)
  excluded={'GpsSeedBlueprint.java','GpsSeedCapture.java','GpsSeedSampler.java','GpsDensityReview.java','GpsSeedNoisePlan.java','GpsSeedNoiseInputs.java'}
  files.extend(p for p in GPS.glob('*.java') if p.name not in excluded and (p.name.startswith('GpsSeed') or p.name.startswith('GpsMap')))
  files.extend(GPS/n for n in ['GpsAtlasRules.java','GpsAtlasRequestPacket.java','GpsAtlasResponsePacket.java','GpsTileData.java'])
  files.extend(GPS/n for n in ['GpsWorldHelloPacket.java','GpsWorldDelivery.java'])
  files.extend(SRC/'com/yourname/radaraddon/client/worldmap'/n for n in ['WorldMapPreview.java','WorldMapPreviewCache.java'])
  classes=work/'classes';classes.mkdir()
  subprocess.run([str(javac),'-encoding','UTF-8','-d',str(classes),*map(str,files)],check=True)
  subprocess.run([str(java),'-Xmx256m','-cp',str(classes),'com.yourname.radaraddon.gps.GpsSeedProbe'],check=True)
if __name__=='__main__':main()
