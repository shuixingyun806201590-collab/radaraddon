"""Observer production codec/session/server lifecycle checks with Minecraft/Forge/VS boundary doubles.

Does not claim live chunk subscriptions, shader compatibility, or native VS runtime validation.
"""
from pathlib import Path
import subprocess
import tempfile
from test_munition_registry import S as REGISTRY_STUBS
from test_munition_terrain import java_tools

ROOT = Path(__file__).resolve().parents[2] / 'src/main/java/com/yourname/radaraddon'
S = {}
S['net/minecraft/network/FriendlyByteBuf.java'] = REGISTRY_STUBS['net/minecraft/network/FriendlyByteBuf.java'].replace(
    'public byte[] bytes()', 'public int readableBytes(){try{return input.available();}catch(IOException e){throw new IllegalArgumentException(e);}} public byte[] bytes()')
S['io/netty/handler/codec/DecoderException.java'] = 'package io.netty.handler.codec; public class DecoderException extends RuntimeException {public DecoderException(String s){super(s);}public DecoderException(String s,Throwable t){super(s,t);}}'
S['net/minecraft/resources/ResourceLocation.java'] = 'package net.minecraft.resources; public record ResourceLocation(String value) {public static ResourceLocation tryParse(String s){return s.contains(":")?new ResourceLocation(s):null;} public String toString(){return value;}}'
S['net/minecraft/resources/ResourceKey.java'] = 'package net.minecraft.resources; public record ResourceKey<T>(ResourceLocation location) {public static <T> ResourceKey<T> create(Object registry,ResourceLocation id){return new ResourceKey<T>(id);}}'
S['net/minecraft/core/registries/Registries.java'] = 'package net.minecraft.core.registries; public class Registries {public static final Object DIMENSION=new Object();}'
S['net/minecraft/core/BlockPos.java'] = 'package net.minecraft.core;public record BlockPos(int getX,int getY,int getZ){}'
S['net/minecraft/world/phys/Vec3.java'] = '''package net.minecraft.world.phys; public class Vec3 {public final double x,y,z; public static final Vec3 ZERO=new Vec3(0,0,0);public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}public double distanceToSqr(Vec3 p){double a=x-p.x,b=y-p.y,c=z-p.z;return a*a+b*b+c*c;}public double lengthSqr(){return x*x+y*y+z*z;}}'''
S['net/minecraft/world/phys/AABB.java'] = 'package net.minecraft.world.phys; public record AABB(double minX,double minY,double minZ,double maxX,double maxY,double maxZ){public double getXsize(){return maxX-minX;}public double getYsize(){return maxY-minY;}public double getZsize(){return maxZ-minZ;}}'
S['net/minecraft/core/Direction.java'] = '''package net.minecraft.core; public enum Direction {DOWN(Axis.Y),UP(Axis.Y),NORTH(Axis.Z),SOUTH(Axis.Z),WEST(Axis.X),EAST(Axis.X);public enum Axis{X,Y,Z} private final Axis axis;Direction(Axis a){axis=a;}public Axis getAxis(){return axis;}public int get3DDataValue(){return ordinal();}public static Direction getNearest(double x,double y,double z){if(Math.abs(x)>Math.abs(z)&&Math.abs(x)>Math.abs(y))return x>0?EAST:WEST;if(Math.abs(y)>Math.abs(z))return y>0?UP:DOWN;return z>0?SOUTH:NORTH;}}'''
S['net/minecraft/world/level/GameType.java'] = 'package net.minecraft.world.level; public enum GameType{SURVIVAL,CREATIVE,ADVENTURE,SPECTATOR;public int getId(){return ordinal();}public static GameType byId(int id){return values()[id];}}'
S['net/minecraft/world/level/Level.java'] = 'package net.minecraft.world.level; import net.minecraft.resources.*;public class Level {public ResourceKey<Level> key;public ResourceKey<Level> dimension(){return key;}}'
S['net/minecraft/nbt/CompoundTag.java'] = '''package net.minecraft.nbt; import java.util.*;public class CompoundTag {private final Map<String,Object> m=new HashMap<>();public boolean contains(String k){return m.containsKey(k);} public boolean contains(String k,int t){Object v=m.get(k);return switch(t){case 10->v instanceof CompoundTag;case 8->v instanceof String;case 6->v instanceof Double;case 5->v instanceof Float;case 3->v instanceof Integer;default->false;};}public void putString(String k,String v){m.put(k,v);} public String getString(String k){return (String)m.getOrDefault(k,"");}public void putDouble(String k,double v){m.put(k,v);}public double getDouble(String k){return ((Number)m.getOrDefault(k,0d)).doubleValue();}public void putFloat(String k,float v){m.put(k,v);}public float getFloat(String k){return ((Number)m.getOrDefault(k,0f)).floatValue();}public void putInt(String k,int v){m.put(k,v);}public int getInt(String k){return ((Number)m.getOrDefault(k,0)).intValue();}public void put(String k,CompoundTag v){m.put(k,v);}public CompoundTag getCompound(String k){return (CompoundTag)m.getOrDefault(k,new CompoundTag());}public void remove(String k){m.remove(k);}public CompoundTag copy(){CompoundTag t=new CompoundTag();t.m.putAll(m);return t;}}'''
S['net/minecraft/server/players/PlayerList.java'] = '''package net.minecraft.server.players;import java.util.*;import net.minecraft.server.level.ServerPlayer;public class PlayerList{public final Map<UUID,ServerPlayer> players=new HashMap<>();public ServerPlayer getPlayer(UUID id){return players.get(id);}public List<ServerPlayer> getPlayers(){return new ArrayList<>(players.values());}}'''
S['net/minecraft/server/MinecraftServer.java'] = '''package net.minecraft.server;import java.util.*;import net.minecraft.server.level.*;import net.minecraft.server.players.PlayerList;import net.minecraft.resources.*;import net.minecraft.world.level.Level;public class MinecraftServer {public int tick;public final PlayerList list=new PlayerList();public final Map<ResourceKey<Level>,ServerLevel> levels=new HashMap<>();public int getTickCount(){return tick;}public PlayerList getPlayerList(){return list;}public ServerLevel getLevel(ResourceKey<Level> id){return levels.get(id);}public ServerLevel overworld(){return levels.get(ResourceKey.create(null,new ResourceLocation("minecraft:overworld")));}}'''
S['net/minecraft/server/level/ServerLevel.java'] = '''package net.minecraft.server.level;import net.minecraft.world.level.Level;import net.minecraft.resources.*;import net.minecraft.server.MinecraftServer;public class ServerLevel extends Level {public final MinecraftServer server;public ServerLevel(MinecraftServer s,String dimension){server=s;key=ResourceKey.create(null,new ResourceLocation(dimension));s.levels.put(key,this);}public net.minecraft.core.BlockPos getSharedSpawnPos(){return new net.minecraft.core.BlockPos(0,64,0);}}'''
S['net/minecraft/server/level/ServerPlayer.java'] = '''package net.minecraft.server.level;import java.util.*;import net.minecraft.nbt.CompoundTag;import net.minecraft.server.MinecraftServer;import net.minecraft.world.level.*;import net.minecraft.world.phys.Vec3;public class ServerPlayer{public MinecraftServer server;public ServerLevel level;public UUID id=UUID.randomUUID();public boolean alive=true,removed,passenger,op=true;public float fallDistance,yaw,pitch;public int teleports;public Vec3 pos=new Vec3(1,70,2);public final CompoundTag data=new CompoundTag();public final Mode gameMode=new Mode();public static class Mode{public GameType mode=GameType.CREATIVE;public GameType getGameModeForPlayer(){return mode;}}public ServerPlayer(ServerLevel l){server=l.server;level=l;server.list.players.put(id,this);}public UUID getUUID(){return id;}public ServerLevel level(){return level;}public ServerLevel serverLevel(){return level;}public Vec3 position(){return pos;}public float getYRot(){return yaw;}public float getXRot(){return pitch;}public CompoundTag getPersistentData(){return data;}public boolean isAlive(){return alive;}public boolean isRemoved(){return removed;}public boolean isPassenger(){return passenger;}public boolean hasPermissions(int n){return op;}public boolean isSpectator(){return gameMode.mode==GameType.SPECTATOR;}public void setGameMode(GameType m){gameMode.mode=m;}public void setCamera(ServerPlayer p){}public void setDeltaMovement(Vec3 v){}public double distanceToSqr(double x,double y,double z){return pos.distanceToSqr(new Vec3(x,y,z));}public void teleportTo(double x,double y,double z){pos=new Vec3(x,y,z);teleports++;}public void teleportTo(ServerLevel l,double x,double y,double z,float yaw,float pitch){this.level=l;this.yaw=yaw;this.pitch=pitch;teleportTo(x,y,z);}}'''
S['com/yourname/radaraddon/RadarAddonMod.java'] = 'package com.yourname.radaraddon;public class RadarAddonMod{public static final String MOD_ID="radaraddon";public static final Log LOGGER=new Log();public static class Log{public void warn(String s,Object...args){}}}'
S['com/yourname/radaraddon/compat/ControlCraftCameras.java'] = 'package com.yourname.radaraddon.compat;public class ControlCraftCameras{public static void resetServer(java.util.UUID id){}}'
S['com/yourname/radaraddon/compat/taov/TaovAirFlightBridge.java'] = 'package com.yourname.radaraddon.compat.taov;public class TaovAirFlightBridge{public static net.minecraft.world.phys.Vec3 flightFacing(net.minecraft.server.level.ServerLevel l,Object s){return ((com.yourname.radaraddon.vs2.VsPhysics.Ship)s).facing;}}'
S['com/yourname/radaraddon/vs2/VsPhysics.java'] = '''package com.yourname.radaraddon.vs2;import java.util.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.*;public class VsPhysics{public static class Ship{public final long id;public Vec3 at=new Vec3(100,100,100),facing;public AABB bounds=new AABB(0,0,0,10,4,20);public Ship(long id){this.id=id;}}public static final Map<ServerLevel,Map<Long,Ship>> ships=new HashMap<>();public static List<Object> allShips(ServerLevel l){return new ArrayList<>(ships.getOrDefault(l,Map.of()).values());}public static Object loadedShipById(ServerLevel l,long id){return ships.getOrDefault(l,Map.of()).get(id);}public static long shipId(Object s){return ((Ship)s).id;}public static Vec3 worldPos(Object s){return ((Ship)s).at;}public static AABB localBounds(Object s){return ((Ship)s).bounds;}public static String shipName(Object s){return "ship "+((Ship)s).id;}}'''
S['com/yourname/radaraddon/observer/net/ObserverNetwork.java'] = '''package com.yourname.radaraddon.observer.net;import net.minecraft.server.level.ServerPlayer;import java.util.*;public class ObserverNetwork {public static final Map<UUID,ObserverStatePacket> sent=new HashMap<>();public static void send(ServerPlayer p,ObserverStatePacket state){sent.put(p.id,state);}}'''
S['net/minecraftforge/network/NetworkEvent.java'] = '''package net.minecraftforge.network;import net.minecraft.server.level.ServerPlayer;public class NetworkEvent{public static class Context{public ServerPlayer sender;public void enqueueWork(Runnable r){r.run();}public void setPacketHandled(boolean b){}public ServerPlayer getSender(){return sender;}}}'''
S['net/minecraftforge/eventbus/api/SubscribeEvent.java'] = 'package net.minecraftforge.eventbus.api;public @interface SubscribeEvent{}'
S['net/minecraftforge/fml/common/Mod.java'] = 'package net.minecraftforge.fml.common;public @interface Mod{public @interface EventBusSubscriber{String modid();Bus bus();public enum Bus{FORGE}}}'
S['net/minecraftforge/event/TickEvent.java'] = '''package net.minecraftforge.event;import net.minecraft.server.MinecraftServer;public class TickEvent{public enum Phase{START,END}public static class ServerTickEvent{public Phase phase=Phase.END;public MinecraftServer server;public ServerTickEvent(MinecraftServer s){server=s;}public MinecraftServer getServer(){return server;}}}'''
S['net/minecraftforge/event/entity/player/PlayerEvent.java'] = '''package net.minecraftforge.event.entity.player;import net.minecraft.server.level.ServerPlayer;public class PlayerEvent{final ServerPlayer p;public PlayerEvent(ServerPlayer p){this.p=p;}public Object getEntity(){return p;}public static class PlayerLoggedInEvent extends PlayerEvent{public PlayerLoggedInEvent(ServerPlayer p){super(p);}}public static class PlayerLoggedOutEvent extends PlayerEvent{public PlayerLoggedOutEvent(ServerPlayer p){super(p);}}public static class PlayerChangedDimensionEvent extends PlayerEvent{public PlayerChangedDimensionEvent(ServerPlayer p){super(p);}}public static class PlayerRespawnEvent extends PlayerEvent{public PlayerRespawnEvent(ServerPlayer p){super(p);}}public static class Clone extends PlayerEvent{public final ServerPlayer old;public Clone(ServerPlayer p,ServerPlayer old){super(p);this.old=old;}public ServerPlayer getOriginal(){return old;}}}'''
for event in ('ServerStoppingEvent', 'ServerStoppedEvent'):
    S[f'net/minecraftforge/event/server/{event}.java'] = f'package net.minecraftforge.event.server;public record {event}(net.minecraft.server.MinecraftServer getServer){{}}'
S['net/minecraft/server/level/ServerPlayer.java'] = S['net/minecraft/server/level/ServerPlayer.java'].replace(
    'public int teleports;', 'public int teleports;public final Connection connection=new Connection();public static class Connection{public int resets;public void resetPosition(){resets++;}}public void setPos(double x,double y,double z){pos=new Vec3(x,y,z);}')
S['net/minecraft/server/level/ServerLevel.java'] = S['net/minecraft/server/level/ServerLevel.java'].replace(
    'public final MinecraftServer server;', 'public final MinecraftServer server;public final Source source=new Source();public static class Source{public int moves;public void move(ServerPlayer p){moves++;}}public Source getChunkSource(){return source;}')
S['com/yourname/radaraddon/vs2/VsPhysics.java'] = S['com/yourname/radaraddon/vs2/VsPhysics.java'].replace(
    'return new ArrayList<>(ships.getOrDefault(l,Map.of()).values());', 'List<Object> all=new ArrayList<>();for(var m:ships.values())all.addAll(m.values());return all;').replace(
    'public static Vec3 worldPos(Object s){return', 'public static int positionCalls;public static Vec3 worldPos(Object s){positionCalls++;return')

HARNESS = r'''
package com.yourname.radaraddon.observer;
import com.yourname.radaraddon.observer.net.*;import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.network.FriendlyByteBuf;import net.minecraft.server.*;import net.minecraft.server.level.*;
import net.minecraft.world.level.*;import net.minecraft.world.phys.*;import net.minecraftforge.event.*;
import net.minecraftforge.event.entity.player.PlayerEvent;import net.minecraftforge.event.server.*;import java.util.*;
public class ObserverChecks {
 static int cases;static void check(boolean b,String why){if(!b)throw new AssertionError(why);cases++;}
 static void rejects(Runnable action,String why){try{action.run();}catch(RuntimeException ok){cases++;return;}throw new AssertionError(why);}
 static ObserverTarget target(long id){return new ObserverTarget(id,"飞机",100,100,100,10,2,8,3);}
 static ObserverStatePacket state(ServerPlayer p){return ObserverNetwork.sent.get(p.id);}
 static void request(ServerPlayer p,int action,long id){p.server.tick+=2;ObserverServer.request(p,new ObserverRequestPacket(action,id));}
 static void tick(MinecraftServer s){s.tick++;ObserverServer.onTick(new TickEvent.ServerTickEvent(s));}
 public static void main(String[] args){
  for(int action=0;action<4;action++) {var p=new ObserverRequestPacket(action,action==2?7:0);var b=new FriendlyByteBuf();ObserverRequestPacket.encode(p,b);check(ObserverRequestPacket.decode(new FriendlyByteBuf(b.bytes())).equals(p),"request roundtrip");for(int n=0;n<9;n++){final int k=n;rejects(()->ObserverRequestPacket.decode(new FriendlyByteBuf(Arrays.copyOf(b.bytes(),k))),"short request rejected");}}
  for(int action:new int[]{-1,4,255})rejects(()->ObserverRequestPacket.encode(new ObserverRequestPacket(action,1),new FriendlyByteBuf()),"bad action");
  rejects(()->ObserverRequestPacket.encode(new ObserverRequestPacket(2,0),new FriendlyByteBuf()),"select zero");
  rejects(()->ObserverRequestPacket.encode(new ObserverRequestPacket(0,-1),new FriendlyByteBuf()),"negative id");
  FriendlyByteBuf badRequest=new FriendlyByteBuf();badRequest.writeByte(4);badRequest.writeLong(9);rejects(()->ObserverRequestPacket.decode(new FriendlyByteBuf(badRequest.bytes())),"wire invalid action");
  FriendlyByteBuf negativeId=new FriendlyByteBuf();negativeId.writeByte(0);negativeId.writeLong(-7);rejects(()->ObserverRequestPacket.decode(new FriendlyByteBuf(negativeId.bytes())),"wire negative id");
  var packet=new ObserverStatePacket(true,"开始",7,List.of(target(7)));var encoded=new FriendlyByteBuf();ObserverStatePacket.encode(packet,encoded);
  check(ObserverStatePacket.decode(new FriendlyByteBuf(encoded.bytes())).equals(packet),"state roundtrip");
  var ack=new ObserverStatePacket(false,"任意翻译文案",0,List.of(),true);var ackBytes=new FriendlyByteBuf();ObserverStatePacket.encode(ack,ackBytes);check(ObserverStatePacket.decode(new FriendlyByteBuf(ackBytes.bytes())).equals(ack),"explicit STOP ack roundtrip independent of text");
  rejects(()->new ObserverStatePacket(true,"",7,List.of(target(7)),true),"active STOP ack rejected");
  rejects(()->new ObserverStatePacket(false,"",0,List.of(target(7)),true),"STOP ack must have empty roster");
  for(int n=0;n<encoded.bytes().length;n++){final int k=n;rejects(()->ObserverStatePacket.decode(new FriendlyByteBuf(Arrays.copyOf(encoded.bytes(),k))),"truncated state");}
  rejects(()->new ObserverStatePacket(true,"",9,List.of(target(7))),"unknown active selection");
  rejects(()->new ObserverStatePacket(true,"",7,List.of(target(7),target(7))),"duplicate ids");
  rejects(()->new ObserverStatePacket(true,"x".repeat(161),7,List.of(target(7))),"message length");
  List<ObserverTarget> full=new ArrayList<>();for(int i=1;i<=128;i++)full.add(target(i));var max=new ObserverStatePacket(true,"",1,full);var buf=new FriendlyByteBuf();ObserverStatePacket.encode(max,buf);check(ObserverStatePacket.decode(new FriendlyByteBuf(buf.bytes())).targets().size()==128,"128 roster supported");full.add(target(129));rejects(()->new ObserverStatePacket(true,"",1,full),"129 denied");
  for(double d:new double[]{Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY}){check(!new ObserverTarget(1,"x",d,0,0,1,1,1,3).valid(),"nonfinite coordinate");check(!new ObserverTarget(1,"x",0,0,0,1,d,1,3).valid(),"nonfinite extent");}
  check(!new ObserverTarget(1,"x".repeat(65),0,0,0,1,1,1,3).valid(),"long name");check(!new ObserverTarget(1,"x",0,0,0,1,1,1,6).valid(),"bad facing");
  for(int variant=0;variant<4;variant++) {FriendlyByteBuf bad=new FriendlyByteBuf();bad.writeBoolean(true);bad.writeBoolean(false);bad.writeUtf(variant==0?"x".repeat(161):"",200);bad.writeLong(1);bad.writeVarInt(variant==1?129:1);if(variant>=2){bad.writeLong(1);bad.writeUtf(variant==2?"x".repeat(65):"x",100);bad.writeDouble(Double.NaN);for(int j=0;j<5;j++)bad.writeDouble(1);bad.writeByte(3);}rejects(()->ObserverStatePacket.decode(new FriendlyByteBuf(bad.bytes())),"wire bounds checked before allocation/use");}
  int[] received={0};ObserverClientBridge.install(p->received[0]++);ObserverClientBridge.accept(packet);check(received[0]==1,"bridge delivery");ObserverClientBridge.install(null);ObserverClientBridge.accept(packet);check(received[0]==1,"bridge safe uninstall");

  MinecraftServer server=new MinecraftServer();ServerLevel world=new ServerLevel(server,"minecraft:overworld"),other=new ServerLevel(server,"minecraft:the_nether");ServerPlayer p=new ServerPlayer(world);
  var ships=new HashMap<Long,VsPhysics.Ship>();VsPhysics.ships.put(world,ships);ships.put(1L,new VsPhysics.Ship(1));ships.put(2L,new VsPhysics.Ship(2));ships.get(2L).at=new Vec3(200,200,200);ships.get(2L).facing=new Vec3(1,0,0);
  VsPhysics.ships.put(other,Map.of(999L,new VsPhysics.Ship(999)));
  p.op=false;request(p,0,0);check(!state(p).active()&&p.gameMode.mode==GameType.CREATIVE,"non-op not changed");p.op=true;p.passenger=true;request(p,0,0);check(!state(p).active()&&p.teleports==0,"passenger rejected");p.passenger=false;
  Vec3 origin=p.pos;p.yaw=27;p.pitch=19;request(p,0,0);check(state(p).active()&&state(p).selectedId()==1&&p.isSpectator(),"start chooses nearest and spectator");check(state(p).targets().size()==2,"global VS ship world is filtered through current-dimension loaded lookup");check(p.data.contains(ObserverSession.RETURN_TAG),"return marker persisted before moving");check(p.pos.x==100&&p.pos.y==116,"server selected anchor");
  ObserverSession saved=ObserverSession.load(p);check(saved.origin.x==origin.x&&saved.mode==GameType.CREATIVE&&saved.yaw==27,"return snapshot exact");
  request(p,2,999);check(state(p).selectedId()==1,"unlisted selection cannot move");request(p,2,2);check(state(p).selectedId()==2&&p.pos.x==200,"listed target switch");
  var east=state(p).targets().stream().filter(t->t.shipId()==2).findFirst().orElseThrow();check(east.facing()==5&&east.halfWidth()==10&&east.halfLength()==5,"TAOV east facing swaps hull dimensions");
  int teleportsBefore=p.teleports;ships.get(2L).at=new Vec3(300,210,200);tick(server);check(p.pos.x==300,"runtime follows live target each tick");check(p.teleports==teleportsBefore&&p.connection.resets>0&&world.source.moves>0,"steady follow updates tracking without teleport handshakes");
  request(p,1,0);check(!state(p).active()&&p.pos.x==origin.x&&p.yaw==27&&p.pitch==19&&p.gameMode.mode==GameType.CREATIVE&&!p.data.contains(ObserverSession.RETURN_TAG),"stop restores origin orientation mode and clears marker");
  request(p,0,1);server.tick+=101;tick(server);check(!state(p).active()&&p.gameMode.mode==GameType.CREATIVE,"heartbeat timeout restores");
  request(p,0,1);server.tick+=70;request(p,3,0);server.tick+=70;tick(server);check(p.isSpectator()&&state(p).active(),"heartbeat extends session");request(p,1,0);
  request(p,0,1);ships.remove(1L);tick(server);check(!state(p).active()&&p.gameMode.mode==GameType.CREATIVE,"target deletion exits");ships.put(1L,new VsPhysics.Ship(1));
  request(p,0,1);ObserverServer.onLogout(new PlayerEvent.PlayerLoggedOutEvent(p));check(p.gameMode.mode==GameType.CREATIVE&&p.pos.x==origin.x,"logout restores before save");
  request(p,0,1);ObserverServer.onStopped(new ServerStoppedEvent(server));check(p.data.contains(ObserverSession.RETURN_TAG),"abrupt map loss retains recovery marker");ObserverServer.onLogin(new PlayerEvent.PlayerLoggedInEvent(p));check(p.gameMode.mode==GameType.CREATIVE&&!p.data.contains(ObserverSession.RETURN_TAG),"reconnect recovery");
  request(p,0,1);p.level=other;ObserverServer.onDimension(new PlayerEvent.PlayerChangedDimensionEvent(p));check(p.level==world&&p.gameMode.mode==GameType.CREATIVE,"dimension change restores original world");
  request(p,0,1);p.alive=false;int t=p.teleports;tick(server);check(p.teleports==t&&p.isSpectator()&&p.data.contains(ObserverSession.RETURN_TAG),"dead player not teleported or mode changed");
  ServerPlayer respawn=new ServerPlayer(world);respawn.id=p.id;server.list.players.put(p.id,respawn);ObserverServer.onClone(new PlayerEvent.Clone(respawn,p));ObserverServer.onRespawn(new PlayerEvent.PlayerRespawnEvent(respawn));check(respawn.gameMode.mode==GameType.CREATIVE&&!respawn.data.contains(ObserverSession.RETURN_TAG)&&respawn.pos.x==origin.x,"respawn copy safely restores saved state");
  respawn.gameMode.mode=GameType.SPECTATOR;respawn.op=false;request(respawn,0,1);check(state(respawn).active(),"original spectator needs no op");request(respawn,1,0);check(respawn.isSpectator(),"original spectator remains spectator");
  respawn.gameMode.mode=GameType.SURVIVAL;respawn.op=true;request(respawn,0,1);ObserverServer.onStopping(new ServerStoppingEvent(server));check(respawn.gameMode.mode==GameType.SURVIVAL&&!respawn.data.contains(ObserverSession.RETURN_TAG),"normal stop restores all sessions");
  respawn.level=other;new ObserverSession(respawn,server.tick).save(respawn);respawn.gameMode.mode=GameType.SPECTATOR;server.levels.remove(other.dimension());ObserverServer.onLogin(new PlayerEvent.PlayerLoggedInEvent(respawn));check(respawn.level==world&&respawn.pos.x==.5&&respawn.pos.y==65&&respawn.gameMode.mode==GameType.SURVIVAL,"removed origin dimension uses safe spawn fallback");
  ships.clear();for(long id=1;id<=150;id++)ships.put(id,new VsPhysics.Ship(id));VsPhysics.positionCalls=0;request(respawn,0,149);check(state(respawn).targets().size()==128&&state(respawn).selectedId()==149,"large roster bounded and retains selected target");check(VsPhysics.positionCalls<=151,"roster freezes each VS position once instead of querying inside sorting");request(respawn,1,0);
  check(state(respawn).stopAck(),"explicit STOP produces ack after restoration");var previousAck=state(respawn);request(respawn,1,0);check(state(respawn)==previousAck,"duplicate idle STOP produces no extra reply");
  respawn.op=false;request(respawn,0,0);check(!state(respawn).active()&&!state(respawn).stopAck(),"START rejection cannot masquerade as stop acknowledgement");request(respawn,1,0);check(state(respawn).stopAck(),"cancel rejected START acknowledged even without session");
  respawn.op=true;request(respawn,0,0);ObserverServer.request(respawn,new ObserverRequestPacket(1,0));check(state(respawn).stopAck(),"immediate cancel bypasses rate limiter");
  ObserverServer.request(respawn,new ObserverRequestPacket(0,0));check(!state(respawn).active()&&!state(respawn).stopAck(),"rate-limited new START rejected explicitly");ObserverServer.request(respawn,new ObserverRequestPacket(1,0));check(state(respawn).stopAck(),"cancel rate-limited START cannot strand awaitingStopAck");
  System.out.println("PASS "+cases+" observer codec and production server lifecycle checks; API doubles, live VS/shaders pending");
 }
}
'''


def main():
    files = [ROOT / 'observer' / f'{n}.java' for n in ('ObserverTarget', 'ObserverSession', 'ObserverServer')]
    files += [ROOT / 'observer/net' / f'{n}.java' for n in ('ObserverRequestPacket', 'ObserverStatePacket', 'ObserverClientBridge')]
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix='observer-checks-') as folder:
        work = Path(folder)
        for name, body in S.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(body, encoding='utf-8')
        (work / 'ObserverChecks.java').write_text(HARNESS, encoding='utf-8')
        subprocess.run([javac, '-encoding', 'UTF-8', '-d', str(work / 'out'), *map(str, files), *map(str, work.rglob('*.java'))], check=True)
        subprocess.run([java, '-cp', str(work / 'out'), 'com.yourname.radaraddon.observer.ObserverChecks'], check=True)


if __name__ == '__main__':
    main()
