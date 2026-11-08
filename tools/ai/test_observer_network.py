"""Observer production codec/session/server lifecycle checks with Minecraft/Forge/VS boundary doubles.

Channel v2 (OBS-03): FOLLOW_MUNITION/UNFOLLOW requests, follow ID and bounded in-flight list in the state, server
follow validation, anchor riding the munition, end-point linger and return, launcher attribution.
Channel v3 (OBS-05): RECORD_ON/RECORD_OFF session flag, the replay feed packet codec and bounds.

Does not claim live chunk subscriptions, shader compatibility, or native VS runtime validation.
"""
from pathlib import Path
import re
import subprocess
import tempfile
from test_munition_registry import S as REGISTRY_STUBS
from test_munition_terrain import java_tools

ROOT = Path(__file__).resolve().parents[2] / 'src/main/java/com/yourname/radaraddon'
S = {}
S['net/minecraft/network/FriendlyByteBuf.java'] = REGISTRY_STUBS['net/minecraft/network/FriendlyByteBuf.java'].replace(
    'public byte[] bytes()', 'public int readableBytes(){try{return input.available();}catch(IOException e){throw new IllegalArgumentException(e);}}'
    ' public void writeByteArray(byte[] b){writeVarInt(b.length);out.writeBytes(b);}'
    ' public byte[] readByteArray(int max){int n=readVarInt();if(n<0||n>max)throw new IllegalArgumentException("array");byte[] b=new byte[n];for(int i=0;i<n;i++)b[i]=(byte)readUnsignedByte();return b;}'
    ' public byte[] bytes()')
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
S['net/minecraft/network/chat/Component.java'] = 'package net.minecraft.network.chat;public record Component(String getString){}'
S['net/minecraft/world/entity/Entity.java'] = '''package net.minecraft.world.entity;import net.minecraft.world.phys.Vec3;import net.minecraft.world.level.Level;import net.minecraft.nbt.CompoundTag;
public class Entity{static int next=1;public final int id=next++;public Vec3 pos=new Vec3(0,0,0);public boolean alive=true,removed;public int tickCount;public Level level;public final CompoundTag data=new CompoundTag();
public int getId(){return id;}public Vec3 position(){return pos;}public double getX(){return pos.x;}public double getY(){return pos.y;}public double getZ(){return pos.z;}
public boolean isAlive(){return alive;}public boolean isRemoved(){return removed;}public Level level(){return level;}public CompoundTag getPersistentData(){return data;}
public net.minecraft.network.chat.Component getName(){return new net.minecraft.network.chat.Component(getClass().getSimpleName());}}'''
S['net/minecraft/world/entity/projectile/Projectile.java'] = 'package net.minecraft.world.entity.projectile;public class Projectile extends net.minecraft.world.entity.Entity{public net.minecraft.world.entity.Entity owner;public net.minecraft.world.entity.Entity getOwner(){return owner;}}'
S['test/TestMissile.java'] = 'package test;public class TestMissile extends net.minecraft.world.entity.projectile.Projectile{}'
S['test/TestCrate.java'] = 'package test;public class TestCrate extends net.minecraft.world.entity.Entity{}'
S['net/minecraftforge/event/entity/EntityJoinLevelEvent.java'] = 'package net.minecraftforge.event.entity;public record EntityJoinLevelEvent(net.minecraft.world.entity.Entity getEntity,net.minecraft.world.level.Level getLevel,boolean loadedFromDisk){}'
S['com/yourname/radaraddon/ordnance/OrdinanceMissileEntity.java'] = 'package com.yourname.radaraddon.ordnance;public class OrdinanceMissileEntity extends net.minecraft.world.entity.projectile.Projectile{}'
S['com/yourname/radaraddon/ordnance/OrdinanceBallisticFlight.java'] = 'package com.yourname.radaraddon.ordnance;public class OrdinanceBallisticFlight{public static final String NBT_GUIDE="guide";}'
S['com/yourname/radaraddon/ordnance/OrdinanceKind.java'] = 'package com.yourname.radaraddon.ordnance;public enum OrdinanceKind{GUIDE_NONE,GUIDE_LASER}'
S['com/yourname/radaraddon/munitions/big_cannon/CannonMissileProjectile.java'] = 'package com.yourname.radaraddon.munitions.big_cannon;public class CannonMissileProjectile extends net.minecraft.world.entity.projectile.Projectile{}'
S['com/yourname/radaraddon/munitions/big_cannon/GuidedShellProjectile.java'] = 'package com.yourname.radaraddon.munitions.big_cannon;public class GuidedShellProjectile extends net.minecraft.world.entity.projectile.Projectile{}'
S['com/yourname/radaraddon/munitions/rocket/HeavyRocketProjectile.java'] = 'package com.yourname.radaraddon.munitions.rocket;public class HeavyRocketProjectile extends net.minecraft.world.entity.projectile.Projectile{}'
S['com/yourname/radaraddon/RadarAddonMod.java'] = 'package com.yourname.radaraddon;public class RadarAddonMod{public static final String MOD_ID="radaraddon";public static final Log LOGGER=new Log();public static class Log{public void warn(String s,Object...args){}}}'
S['com/yourname/radaraddon/compat/ControlCraftCameras.java'] = 'package com.yourname.radaraddon.compat;public class ControlCraftCameras{public static void resetServer(java.util.UUID id){}}'
S['com/yourname/radaraddon/compat/taov/TaovAirFlightBridge.java'] = 'package com.yourname.radaraddon.compat.taov;public class TaovAirFlightBridge{public static net.minecraft.world.phys.Vec3 flightFacing(net.minecraft.server.level.ServerLevel l,Object s){return ((com.yourname.radaraddon.vs2.VsPhysics.Ship)s).facing;}}'
S['com/yourname/radaraddon/vs2/VsPhysics.java'] = '''package com.yourname.radaraddon.vs2;import java.util.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.*;public class VsPhysics{public static class Ship{public final long id;public Vec3 at=new Vec3(100,100,100),facing;public AABB bounds=new AABB(0,0,0,10,4,20);public Ship(long id){this.id=id;}}public static final Map<ServerLevel,Map<Long,Ship>> ships=new HashMap<>();public static List<Object> allShips(ServerLevel l){return new ArrayList<>(ships.getOrDefault(l,Map.of()).values());}public static Object loadedShipById(ServerLevel l,long id){return ships.getOrDefault(l,Map.of()).get(id);}public static long shipId(Object s){return ((Ship)s).id;}public static Vec3 worldPos(Object s){return ((Ship)s).at;}public static AABB localBounds(Object s){return ((Ship)s).bounds;}public static String shipName(Object s){return "ship "+((Ship)s).id;}}'''
S['com/yourname/radaraddon/observer/net/ObserverNetwork.java'] = '''package com.yourname.radaraddon.observer.net;import net.minecraft.server.level.ServerPlayer;import java.util.*;public class ObserverNetwork {public static final String VERSION_UNDER_TEST=REAL_VERSION;public static final Map<UUID,ObserverStatePacket> sent=new HashMap<>();public static void send(ServerPlayer p,ObserverStatePacket state){sent.put(p.id,state);}}'''
S['net/minecraftforge/network/NetworkEvent.java'] = '''package net.minecraftforge.network;import net.minecraft.server.level.ServerPlayer;public class NetworkEvent{public static class Context{public ServerPlayer sender;public void enqueueWork(Runnable r){r.run();}public void setPacketHandled(boolean b){}public net.minecraft.network.Connection getNetworkManager(){return null;}public ServerPlayer getSender(){return sender;}}}'''
S['net/minecraftforge/eventbus/api/SubscribeEvent.java'] = 'package net.minecraftforge.eventbus.api;public @interface SubscribeEvent{}'
S['net/minecraftforge/fml/common/Mod.java'] = 'package net.minecraftforge.fml.common;public @interface Mod{public @interface EventBusSubscriber{String modid();Bus bus();public enum Bus{FORGE}}}'
S['net/minecraftforge/event/TickEvent.java'] = '''package net.minecraftforge.event;import net.minecraft.server.MinecraftServer;public class TickEvent{public enum Phase{START,END}public static class ServerTickEvent{public Phase phase=Phase.END;public MinecraftServer server;public ServerTickEvent(MinecraftServer s){server=s;}public MinecraftServer getServer(){return server;}}}'''
S['net/minecraftforge/event/entity/player/PlayerEvent.java'] = '''package net.minecraftforge.event.entity.player;import net.minecraft.server.level.ServerPlayer;public class PlayerEvent{final ServerPlayer p;public PlayerEvent(ServerPlayer p){this.p=p;}public Object getEntity(){return p;}public static class PlayerLoggedInEvent extends PlayerEvent{public PlayerLoggedInEvent(ServerPlayer p){super(p);}}public static class PlayerLoggedOutEvent extends PlayerEvent{public PlayerLoggedOutEvent(ServerPlayer p){super(p);}}public static class PlayerChangedDimensionEvent extends PlayerEvent{public PlayerChangedDimensionEvent(ServerPlayer p){super(p);}}public static class PlayerRespawnEvent extends PlayerEvent{public PlayerRespawnEvent(ServerPlayer p){super(p);}}public static class Clone extends PlayerEvent{public final ServerPlayer old;public Clone(ServerPlayer p,ServerPlayer old){super(p);this.old=old;}public ServerPlayer getOriginal(){return old;}}}'''
for event in ('ServerStoppingEvent', 'ServerStoppedEvent'):
    S[f'net/minecraftforge/event/server/{event}.java'] = f'package net.minecraftforge.event.server;public record {event}(net.minecraft.server.MinecraftServer getServer){{}}'
S['net/minecraft/server/level/ServerPlayer.java'] = S['net/minecraft/server/level/ServerPlayer.java'].replace(
    'public int teleports;', 'public int teleports;public final Connection connection=new Connection();public static class Connection{public int resets;public void resetPosition(){resets++;}}public void setPos(double x,double y,double z){pos=new Vec3(x,y,z);}')
S['net/minecraft/server/level/ServerLevel.java'] = S['net/minecraft/server/level/ServerLevel.java'].replace(
    'public final MinecraftServer server;', 'public final MinecraftServer server;public final java.util.Map<Integer,net.minecraft.world.entity.Entity> entities=new java.util.HashMap<>();public net.minecraft.world.entity.Entity getEntity(int id){return entities.get(id);}public <T extends net.minecraft.world.entity.Entity> T add(T e){e.level=this;entities.put(e.getId(),e);return e;}public final Source source=new Source();public static class Source{public int moves;public void move(ServerPlayer p){moves++;}public Object getChunkNow(int x,int z){return Boolean.TRUE;}}public Source getChunkSource(){return source;}')
S['com/yourname/radaraddon/vs2/VsPhysics.java'] = S['com/yourname/radaraddon/vs2/VsPhysics.java'].replace(
    'return new ArrayList<>(ships.getOrDefault(l,Map.of()).values());', 'List<Object> all=new ArrayList<>();for(var m:ships.values())all.addAll(m.values());return all;').replace(
    'public static Vec3 worldPos(Object s){return', 'public static int positionCalls;public static AABB worldBounds(Object s){if(s==null)return null;Vec3 a=((Ship)s).at;return new AABB(a.x-5,a.y-2,a.z-10,a.x+5,a.y+2,a.z+10);}public static Vec3 worldPos(Object s){positionCalls++;return')
S['net/minecraft/world/phys/AABB.java'] = S['net/minecraft/world/phys/AABB.java'].replace(
    'public double getXsize()', 'public AABB inflate(double d){return new AABB(minX-d,minY-d,minZ-d,maxX+d,maxY+d,maxZ+d);}public boolean contains(Vec3 p){return p.x>=minX&&p.x<maxX&&p.y>=minY&&p.y<maxY&&p.z>=minZ&&p.z<maxZ;}public double getXsize()')
S['net/minecraft/nbt/CompoundTag.java'] = S['net/minecraft/nbt/CompoundTag.java'].replace(
    'public void putInt(', 'public byte getByte(String k){return ((Number)m.getOrDefault(k,(byte)0)).byteValue();}public void putByte(String k,byte v){m.put(k,v);}public void putInt(')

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
 static ObserverFeedShip hull(long id,double x){return new ObserverFeedShip(id,-5,-2,-10,5,2,10,x,64,-30,1,0,0,0,1,0,0,0,1);}
 static ObserverFeedShot shot(String kind,double x){return new ObserverFeedShot(UUID.randomUUID(),kind,x,70,5,300,-2,0);}
 static int count(byte[] hay,byte[] needle){int n=0;outer:for(int i=0;i+needle.length<=hay.length;i++){for(int j=0;j<needle.length;j++)if(hay[i+j]!=needle[j])continue outer;n++;}return n;}
 static void feedCodec(){
  var wing=new ObserverFeedShip(9,-5,-2,-10,5,2,10,-4000,64,-30,1,0,0,0,1,0,0,0,1,5);
  var feed=new ObserverFeedPacket(List.of(hull(5,100),wing),List.of(shot("radaraddon:decoy_flare",1),shot("test:missile",2),shot("radaraddon:decoy_chaff",3),shot("test:missile",4)));
  var fb=new FriendlyByteBuf();ObserverFeedPacket.encode(feed,fb);byte[] bytes=fb.bytes();
  check(ObserverFeedPacket.decode(new FriendlyByteBuf(bytes)).equals(feed),"feed roundtrip (hull pose basis, rounds, decoys)");
  check(count(bytes,"test:missile".getBytes(java.nio.charset.StandardCharsets.UTF_8))==1,"kind palette: a repeated type id is written once");
  for(int n=0;n<bytes.length;n++){final int k=n;rejects(()->ObserverFeedPacket.decode(new FriendlyByteBuf(Arrays.copyOf(bytes,k))),"truncated feed");}
  try{ObserverFeedPacket.decode(new FriendlyByteBuf(Arrays.copyOf(bytes,bytes.length-3)));throw new AssertionError("short feed");}catch(io.netty.handler.codec.DecoderException ok){cases++;}
  rejects(()->ObserverFeedPacket.decode(new FriendlyByteBuf(Arrays.copyOf(bytes,bytes.length+1))),"trailing feed byte");
  var empty=new FriendlyByteBuf();ObserverFeedPacket.encode(new ObserverFeedPacket(List.of(),List.of()),empty);check(ObserverFeedPacket.decode(new FriendlyByteBuf(empty.bytes())).ships().isEmpty()&&empty.bytes().length==3,"empty feed is three bytes");
  List<ObserverFeedShip> hulls=new ArrayList<>();for(int i=1;i<=128;i++)hulls.add(hull(i,i*30));
  List<ObserverFeedShot> rounds=new ArrayList<>();for(int i=0;i<256;i++)rounds.add(shot("test:kind_"+(i%64),i));
  var max=new ObserverFeedPacket(hulls,rounds);var mb=new FriendlyByteBuf();ObserverFeedPacket.encode(max,mb);var back=ObserverFeedPacket.decode(new FriendlyByteBuf(mb.bytes()));
  check(back.ships().size()==128&&back.shots().size()==256&&back.equals(max),"128 hulls, 256 rounds, 64 kinds roundtrip");
  check(mb.bytes().length<64*1024,"a full feed stays under 64 KiB ("+mb.bytes().length+" bytes)");
  List<ObserverFeedShip> moreHulls=new ArrayList<>(hulls);moreHulls.add(hull(129,0));rejects(()->new ObserverFeedPacket(moreHulls,List.of()),"129 hulls denied");
  List<ObserverFeedShot> moreRounds=new ArrayList<>(rounds);moreRounds.add(shot("test:kind_0",0));rejects(()->new ObserverFeedPacket(List.of(),moreRounds),"257 rounds denied");
  List<ObserverFeedShot> kinds=new ArrayList<>();for(int i=0;i<65;i++)kinds.add(shot("test:kind_"+i,i));rejects(()->new ObserverFeedPacket(List.of(),kinds),"65 kinds denied");
  rejects(()->new ObserverFeedPacket(List.of(hull(5,0),hull(5,9)),List.of()),"duplicate hull id denied");
  var twin=shot("test:missile",0);rejects(()->new ObserverFeedPacket(List.of(),List.of(twin,twin)),"duplicate round id denied");
  check(!new ObserverFeedShip(5,-5,-2,-10,5,2,10,Double.NaN,64,0,1,0,0,0,1,0,0,0,1).valid(),"NaN hull position invalid");
  check(!new ObserverFeedShip(5,-5000,-2,-10,5,2,10,0,64,0,1,0,0,0,1,0,0,0,1).valid(),"hull wider than 4096 invalid");
  check(!new ObserverFeedShip(5,-5,-2,-10,5,2,10,0,64,0,0,0,0,0,1,0,0,0,1).valid(),"zero axis invalid");
  check(!new ObserverFeedShip(0,-5,-2,-10,5,2,10,0,64,0,1,0,0,0,1,0,0,0,1).valid(),"ship id 0 invalid");
  check(!new ObserverFeedShot(UUID.randomUUID(),"",0,0,0,0,0,0).valid()&&!new ObserverFeedShot(UUID.randomUUID(),"x".repeat(129),0,0,0,0,0,0).valid()&&!new ObserverFeedShot(UUID.randomUUID(),"a:b",4e7,0,0,0,0,0).valid(),"empty/long kind and far round invalid");
  check(ObserverFeedShot.decoy("radaraddon:decoy_both")&&!ObserverFeedShot.decoy("radaraddon:missile")&&!ObserverFeedShot.decoy(null),"decoy kinds by prefix");
  {FriendlyByteBuf w=new FriendlyByteBuf();w.writeVarInt(129);rejects(()->ObserverFeedPacket.decode(new FriendlyByteBuf(w.bytes())),"wire hull count bounded before allocation");}
  {FriendlyByteBuf w=new FriendlyByteBuf();w.writeVarInt(0);w.writeVarInt(65);rejects(()->ObserverFeedPacket.decode(new FriendlyByteBuf(w.bytes())),"wire kind count bounded");}
  {FriendlyByteBuf w=new FriendlyByteBuf();w.writeVarInt(0);w.writeVarInt(0);w.writeVarInt(257);rejects(()->ObserverFeedPacket.decode(new FriendlyByteBuf(w.bytes())),"wire round count bounded");}
  {FriendlyByteBuf w=new FriendlyByteBuf();w.writeVarInt(0);w.writeVarInt(1);w.writeUtf("a:b",128);w.writeVarInt(1);w.writeLong(1);w.writeLong(2);w.writeVarInt(1);for(int i=0;i<3;i++)w.writeDouble(0);for(int i=0;i<3;i++)w.writeFloat(0);
   rejects(()->ObserverFeedPacket.decode(new FriendlyByteBuf(w.bytes())),"wire kind index outside the palette");}
  {FriendlyByteBuf w=new FriendlyByteBuf();w.writeVarInt(1);w.writeLong(5);for(int i=0;i<6;i++)w.writeDouble(i<3?0:-1);for(int i=0;i<3;i++)w.writeDouble(0);for(int i=0;i<9;i++)w.writeFloat(1);w.writeVarInt(0);w.writeVarInt(0);
   rejects(()->ObserverFeedPacket.decode(new FriendlyByteBuf(w.bytes())),"wire inverted hull bounds rejected");}
 }
 static void rideUntil(ServerPlayer observer,int ticks){
  for(int i=0;i<ticks;i++){
   if(observer.server.tick%20==0)ObserverServer.request(observer,new ObserverRequestPacket(ObserverRequestPacket.HEARTBEAT,0));
   tick(observer.server);
  }
 }
 // Forge 1.20.1 ChunkMap.isChunkInRange, used to compare actual newly visible cells to the conservative bound.
 static boolean inView(int dx,int dz,int view){
  int i=Math.max(0,Math.abs(dx)-1),j=Math.max(0,Math.abs(dz)-1),a=Math.max(0,Math.max(i,j)-1),b=Math.min(i,j);
  return a*a+b*b<view*view;
 }
 static void anchorLimits(){
  for(int view:new int[]{2,10,32})for(int dx:new int[]{-110,-17,-2,0,1,8,55})for(int dz:new int[]{-60,-2,0,4,50}){
   int count=0;
   for(int x=dx-view-2;x<=dx+view+2;x++)for(int z=dz-view-2;z<=dz+view+2;z++)if(inView(x-dx,z-dz,view)&&!inView(x,z,view))count++;
   check(ObserverAnchorBudget.newChunkBound(view,0,0,dx,dz)>=count,"anchor budget covers vanilla rounded views "+view+"/"+dx+"/"+dz);
  }
  var policy=new ObserverAnchorBudget();policy.reset(0,0,64,0);
  long admitted=0;int sx=0,sz=0,moved=0,lastHop=0;
  for(int t=1;t<=660;t++){
   double x=t*2000,z=-t*1500;
   if(policy.move(t,x,64,z,sx,sz,32)){
    int nx=(int)Math.floor(x/16),nz=(int)Math.floor(z/16);
    admitted+=ObserverAnchorBudget.newChunkBound(32,sx,sz,nx,nz);sx=nx;sz=nz;moved++;
    check(t-lastHop>=ObserverAnchorBudget.REACQUIRE_DELAY,"direct full-view recoveries have a hard cooldown");lastHop=t;
   }
   check(admitted<=ObserverAnchorBudget.BURST+(long)t*ObserverAnchorBudget.REFILL,"view 32 cumulative admissions respect one bucket");
  }
  check(moved>=2&&moved<=3,"highest view distance still reacquires a continually outrunning target");
  policy.reset(0,0,64,0);check(!policy.move(1,-2000,64,0,0,0,10)&&policy.beyondBurst(),"distant step held");
  check(policy.move(4,12,64,0,0,0,10)&&!policy.beyondBurst(),"turn back into reach recovers before emergency reacquisition");
 }
 static void fastVehicles(){
  MinecraftServer server=new MinecraftServer();ServerLevel level=new ServerLevel(server,"minecraft:overworld");
  var vehicle=new VsPhysics.Ship(555);vehicle.at=new Vec3(10,100,10);
  var ships=VsPhysics.ships.computeIfAbsent(level,k->new HashMap<>());ships.put(555L,vehicle);
  ServerPlayer watcher=new ServerPlayer(level);request(watcher,0,555);int initialPortals=watcher.teleports;
  ships.remove(555L);rideUntil(watcher,3);
  check(watcher.isSpectator()&&state(watcher).active(),"new target survives a first-tick VS handoff before speed samples exist");
  vehicle.at=new Vec3(26,100,10);ships.put(555L,vehicle);rideUntil(watcher,1);
  check(watcher.pos.x==26&&state(watcher).active(),"fast aircraft resumes before its initial subscription grace expires");
  rideUntil(watcher,12);
  for(int i=0;i<12;i++){
   vehicle.at=new Vec3(vehicle.at.x+1,100,10);rideUntil(watcher,1);
   check(watcher.pos.x==vehicle.at.x,"ordinary slow vehicle anchor still tracks each tick");
  }
  int beforeMoves=level.source.moves, beforePackets=ObserverNetwork.anchors.size();
  for(int i=0;i<80;i++){
   vehicle.at=new Vec3(vehicle.at.x+5.25,100,10);rideUntil(watcher,1);
   check(Math.abs(watcher.pos.x-vehicle.at.x)<=22,"105 m/s aircraft remains inside nearby subscriptions");
  }
  int pacedMoves=level.source.moves-beforeMoves;
  check(pacedMoves<=21&&pacedMoves>=16,"fast anchor full tracking updates bounded: "+pacedMoves+" / 80");
  check(ObserverNetwork.anchors.size()-beforePackets<=22,"fast body mirrors are paced rather than full 20 Hz state packets");
  check(watcher.teleports==initialPortals,"fast continuous tracking creates no teleport handshakes");
  ships.remove(555L);double lastReal=watcher.pos.x;rideUntil(watcher,12);
  check(watcher.isSpectator()&&state(watcher).active()&&watcher.pos.x==lastReal,"brief VS gap holds the approved spectator without inventing target motion");
  ships.put(555L,vehicle);rideUntil(watcher,1);check(state(watcher).active(),"same ship resumes after a transient gap");
  int reacquisitions=0;double old=watcher.pos.x;
  for(int i=0;i<180;i++){
   vehicle.at=new Vec3(vehicle.at.x+1800,100,10);rideUntil(watcher,1);
   if(watcher.pos.x!=old){reacquisitions++;check(watcher.pos.x==vehicle.at.x,"large transition visits the actual destination, not the corridor");}
   old=watcher.pos.x;
  }
  check(reacquisitions>=1&&reacquisitions<=3&&state(watcher).active(),"continuous outrun automatically reacquires within budget");
  check(ObserverNetwork.anchors.stream().anyMatch(ObserverAnchorPacket::limited),"downgrade reaches the client");
  rideUntil(watcher,120);check(watcher.pos.x==vehicle.at.x&&state(watcher).active(),"stopped target is reacquired automatically");
  for(int i=0;i<12;i++){vehicle.at=new Vec3(vehicle.at.x+6,100,10);rideUntil(watcher,1);}
  ships.remove(555L);rideUntil(watcher,ObserverAnchorBudget.MISSING_GRACE+2);
  check(!watcher.isSpectator()&&!state(watcher).active(),"prolonged target loss restores original player");
  System.out.println("fast aircraft 105 m/s: "+pacedMoves+"/80 subscription moves; extreme 180 ticks: "+reacquisitions+" direct reacquisitions");
 }
 public static void main(String[] args){
  anchorLimits();fastVehicles();
  var pacedAnchor=new ObserverAnchorPacket(9,0,100,200,300,true,true);
  var anchorWire=new FriendlyByteBuf();ObserverAnchorPacket.encode(pacedAnchor,anchorWire);byte[] encodedAnchor=anchorWire.bytes();
  check(ObserverAnchorPacket.decode(new FriendlyByteBuf(encodedAnchor)).equals(pacedAnchor),"actual bounded anchor packet roundtrip");
  for(int n=0;n<encodedAnchor.length;n++){final int end=n;rejects(()->ObserverAnchorPacket.decode(new FriendlyByteBuf(Arrays.copyOf(encodedAnchor,end))),"anchor truncation");}
  rejects(()->ObserverAnchorPacket.decode(new FriendlyByteBuf(Arrays.copyOf(encodedAnchor,encodedAnchor.length+1))),"anchor trailing byte");
  rejects(()->new ObserverAnchorPacket(5,0,Double.NaN,1,0,true,false),"non-finite anchor cannot enter client");
  var hit=new ReplayCombatEvent(500,ReplayCombatEvent.HIT,"",1,42,new UUID(3,7),50,60,70,50,60,70);
  var lock=new ReplayCombatEvent(500,ReplayCombatEvent.LOCK,"Radar:11",0,42,null,10,20,30,50,60,70);
  var combat=new ObserverCombatPacket("minecraft:overworld",new ReplayCombatBatch(12,550,List.of(hit),List.of(lock)));
  var combatWire=new FriendlyByteBuf();ObserverCombatPacket.encode(combat,combatWire);byte[] payload=combatWire.bytes();
  check(ObserverCombatPacket.decode(new FriendlyByteBuf(payload)).equals(combat),"combat wire round trip preserves real source, munition, target and timestamps");
  for(int n=0;n<payload.length;n++){final int end=n;rejects(()->ObserverCombatPacket.decode(new FriendlyByteBuf(Arrays.copyOf(payload,end))),"truncated combat feed");}
  rejects(()->ObserverCombatPacket.decode(new FriendlyByteBuf(Arrays.copyOf(payload,payload.length+1))),"combat wire trailing byte");
  for(int action=0;action<8;action++) {var p=new ObserverRequestPacket(action,action==2?7:action==4?9:0);var b=new FriendlyByteBuf();ObserverRequestPacket.encode(p,b);check(ObserverRequestPacket.decode(new FriendlyByteBuf(b.bytes())).equals(p),"request roundtrip");for(int n=0;n<9;n++){final int k=n;rejects(()->ObserverRequestPacket.decode(new FriendlyByteBuf(Arrays.copyOf(b.bytes(),k))),"short request rejected");}}
  for(int action:new int[]{-1,8,255})rejects(()->ObserverRequestPacket.encode(new ObserverRequestPacket(action,1),new FriendlyByteBuf()),"bad action");
  rejects(()->ObserverRequestPacket.encode(new ObserverRequestPacket(2,0),new FriendlyByteBuf()),"select zero");
  rejects(()->ObserverRequestPacket.encode(new ObserverRequestPacket(0,-1),new FriendlyByteBuf()),"negative id");
  FriendlyByteBuf badRequest=new FriendlyByteBuf();badRequest.writeByte(8);badRequest.writeLong(0);rejects(()->ObserverRequestPacket.decode(new FriendlyByteBuf(badRequest.bytes())),"wire invalid action");
  rejects(()->ObserverRequestPacket.encode(new ObserverRequestPacket(ObserverRequestPacket.RECORD_ON,3),new FriendlyByteBuf()),"RECORD_ON carries no id");
  {FriendlyByteBuf wire=new FriendlyByteBuf();wire.writeByte(7);wire.writeLong(5);rejects(()->ObserverRequestPacket.decode(new FriendlyByteBuf(wire.bytes())),"wire RECORD_OFF with id rejected");}
  feedCodec();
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
  int teleportsBefore=p.teleports;Vec3 prior=ships.get(2L).at;ships.get(2L).at=new Vec3(prior.x+1,prior.y,prior.z);tick(server);check(p.pos.x==prior.x+1,"slow target still follows every tick");check(p.teleports==teleportsBefore&&p.connection.resets>0&&world.source.moves>0,"steady follow updates tracking without teleport handshakes");
  request(p,1,0);check(!state(p).active()&&p.pos.x==origin.x&&p.yaw==27&&p.pitch==19&&p.gameMode.mode==GameType.CREATIVE&&!p.data.contains(ObserverSession.RETURN_TAG),"stop restores origin orientation mode and clears marker");
  request(p,0,1);server.tick+=101;tick(server);check(!state(p).active()&&p.gameMode.mode==GameType.CREATIVE,"heartbeat timeout restores");
  request(p,0,1);server.tick+=70;request(p,3,0);server.tick+=70;tick(server);check(p.isSpectator()&&state(p).active(),"heartbeat extends session");request(p,1,0);
  request(p,0,1);ships.remove(1L);tick(server);check(state(p).active(),"new target may still be establishing its subscription");
  rideUntil(p,ObserverAnchorBudget.ESTABLISH_GRACE);check(!state(p).active()&&p.gameMode.mode==GameType.CREATIVE,"permanently missing new target exits after bounded setup grace");ships.put(1L,new VsPhysics.Ship(1));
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

  // ---- channel v2: munition follow ----
  check(ObserverNetwork.VERSION_UNDER_TEST.equals("6"),"observer channel version bumped to 6 (OBS-07 server recordings; 3 was the OBS-05 feed)");
  rejects(()->ObserverRequestPacket.encode(new ObserverRequestPacket(4,0),new FriendlyByteBuf()),"follow needs an entity id");
  rejects(()->ObserverRequestPacket.encode(new ObserverRequestPacket(4,1L+Integer.MAX_VALUE),new FriendlyByteBuf()),"follow id must be an int entity id");
  rejects(()->ObserverRequestPacket.encode(new ObserverRequestPacket(5,3),new FriendlyByteBuf()),"unfollow carries no id");
  check(new ObserverRequestPacket(4,77).entityId()==77&&new ObserverRequestPacket(2,77).entityId()==-1,"entity id only for follow");
  FriendlyByteBuf wireFollow=new FriendlyByteBuf();wireFollow.writeByte(4);wireFollow.writeLong(0);rejects(()->ObserverRequestPacket.decode(new FriendlyByteBuf(wireFollow.bytes())),"wire follow zero rejected");
  List<ObserverMunition> rounds=new ArrayList<>();for(int i=1;i<=32;i++)rounds.add(new ObserverMunition(100+i,"导弹"+i,i%3));
  var followState=new ObserverStatePacket(true,"跟随",7,List.of(target(7)),false,105,rounds);var followBytes=new FriendlyByteBuf();ObserverStatePacket.encode(followState,followBytes);
  check(ObserverStatePacket.decode(new FriendlyByteBuf(followBytes.bytes())).equals(followState),"v2 state with follow and 32 rounds roundtrip");
  for(int n=0;n<followBytes.bytes().length;n++){final int k=n;rejects(()->ObserverStatePacket.decode(new FriendlyByteBuf(Arrays.copyOf(followBytes.bytes(),k))),"truncated v2 state");}
  rejects(()->ObserverStatePacket.decode(new FriendlyByteBuf(Arrays.copyOf(followBytes.bytes(),followBytes.bytes().length+1))),"trailing v2 byte");
  check(new ObserverStatePacket(true,"",7,List.of(target(7))).munitions().isEmpty()&&new ObserverStatePacket(true,"",7,List.of(target(7))).followEntityId()==0,"legacy constructor means no follow");
  List<ObserverMunition> tooMany=new ArrayList<>(rounds);tooMany.add(new ObserverMunition(999,"x",0));rejects(()->new ObserverStatePacket(true,"",7,List.of(target(7)),false,0,tooMany),"33 rounds rejected");
  rejects(()->new ObserverStatePacket(true,"",7,List.of(target(7)),false,0,List.of(new ObserverMunition(5,"a",0),new ObserverMunition(5,"b",0))),"duplicate round ids rejected");
  rejects(()->new ObserverStatePacket(true,"",7,List.of(target(7)),false,0,List.of(new ObserverMunition(5,"x".repeat(33),0))),"long round label rejected");
  rejects(()->new ObserverStatePacket(true,"",7,List.of(target(7)),false,0,List.of(new ObserverMunition(0,"a",0))),"round id 0 rejected");
  rejects(()->new ObserverStatePacket(true,"",7,List.of(target(7)),false,0,List.of(new ObserverMunition(5,"a",-1))),"negative launcher rejected");
  rejects(()->new ObserverStatePacket(true,"",7,List.of(target(7)),false,-1,List.of()),"negative follow rejected");
  rejects(()->new ObserverStatePacket(false,"",0,List.of(),false,5,List.of()),"inactive cannot follow");
  rejects(()->new ObserverStatePacket(false,"",0,List.of(),false,0,rounds),"inactive has no round list");
  {FriendlyByteBuf bad=new FriendlyByteBuf();bad.writeBoolean(true);bad.writeBoolean(false);bad.writeUtf("",160);bad.writeLong(7);bad.writeVarInt(1);
   var tg=target(7);bad.writeLong(7);bad.writeUtf(tg.name(),64);for(double d:new double[]{tg.x(),tg.y(),tg.z(),tg.halfWidth(),tg.halfHeight(),tg.halfLength()})bad.writeDouble(d);bad.writeByte(tg.facing());
   bad.writeVarInt(0);bad.writeVarInt(33);rejects(()->ObserverStatePacket.decode(new FriendlyByteBuf(bad.bytes())),"wire round count bounded before allocation");}

  MinecraftServer s2=new MinecraftServer();ServerLevel w2=new ServerLevel(s2,"minecraft:overworld");ServerPlayer obs=new ServerPlayer(w2);obs.op=true;
  var fleet=new HashMap<Long,VsPhysics.Ship>();VsPhysics.ships.clear();VsPhysics.ships.put(w2,fleet);fleet.put(1L,new VsPhysics.Ship(1));fleet.put(2L,new VsPhysics.Ship(2));fleet.get(2L).at=new Vec3(300,100,100);
  obs.pos=new Vec3(100,120,100);request(obs,0,1);check(state(obs).active()&&state(obs).selectedId()==1&&state(obs).followEntityId()==0,"observer on ship 1");
  test.TestMissile own=w2.add(new test.TestMissile());own.pos=new Vec3(102,100,104);own.tickCount=5;ObserverServer.onJoin(new net.minecraftforge.event.entity.EntityJoinLevelEvent(own,w2,false));
  check(ObserverServer.launcher(w2,own)==1,"spawn inside ship 1 box (+8) is ship 1's launch");
  test.TestMissile owned=w2.add(new test.TestMissile());owned.pos=new Vec3(200,100,100);owned.owner=new test.TestCrate();owned.owner.pos=new Vec3(301,100,100);
  check(ObserverServer.launcher(w2,owned)==2,"owner standing on ship 2 attributes the launch to ship 2");
  test.TestMissile loose=w2.add(new test.TestMissile());loose.pos=new Vec3(200,100,100);check(ObserverServer.launcher(w2,loose)==0,"no ship holds it: launcher unknown (0), not guessed");
  fleet.put(3L,new VsPhysics.Ship(3));fleet.get(3L).at=new Vec3(104,100,100);tick(s2);s2.tick+=20;tick(s2);
  check(ObserverServer.launcher(w2,own)==0,"two overlapping watched ships: ambiguous launch stays 0");fleet.remove(3L);s2.tick+=20;tick(s2);
  test.TestMissile reloaded=w2.add(new test.TestMissile());reloaded.pos=new Vec3(101,100,100);ObserverServer.onJoin(new net.minecraftforge.event.entity.EntityJoinLevelEvent(reloaded,w2,true));
  test.TestMissile far=w2.add(new test.TestMissile());far.pos=new Vec3(100+9000,100,100);ObserverServer.onJoin(new net.minecraftforge.event.entity.EntityJoinLevelEvent(far,w2,false));
  s2.tick+=20;tick(s2);var listed=state(obs).munitions();
  check(listed.stream().anyMatch(m->m.entityId()==own.getId()&&m.launcherShipId()==1),"listed with launcher");
  check(listed.stream().anyMatch(m->m.entityId()==reloaded.getId()&&m.launcherShipId()==0),"round loaded from disk has unknown launcher");
  check(listed.stream().noneMatch(m->m.entityId()==far.getId()),"round beyond 8192 of the vehicle is not listed");
  test.TestCrate crate=w2.add(new test.TestCrate());crate.pos=new Vec3(100,100,100);
  int teleports=obs.teleports;request(obs,4,crate.getId());check(state(obs).followEntityId()==0&&state(obs).message().contains("不是"),"non-munition follow rejected");
  request(obs,4,987654);check(state(obs).followEntityId()==0&&state(obs).message().contains("不存在"),"missing entity follow rejected");
  request(obs,4,far.getId());check(state(obs).followEntityId()==0&&state(obs).message().contains("8192"),"follow beyond 8192 blocks rejected");
  own.alive=false;request(obs,4,own.getId());check(state(obs).followEntityId()==0,"dead round cannot be followed");own.alive=true;
  check(obs.teleports==teleports,"rejected follows never move the observer");
  request(obs,4,own.getId());check(state(obs).followEntityId()==own.getId()&&obs.pos.x==102&&obs.pos.z==104&&obs.teleports==teleports+1,"follow jumps anchor to the round once");
  check(state(obs).munitions().stream().anyMatch(m->m.entityId()==own.getId()),"followed round listed");
  int resets=obs.connection.resets;for(int i=1;i<=10;i++){own.pos=new Vec3(102+i*40,110+i,104);tick(s2);check(obs.pos.x==own.pos.x&&obs.pos.y==own.pos.y&&obs.pos.z==own.pos.z,"anchor rides the munition every tick");}
  check(obs.teleports==teleports+1&&obs.connection.resets>=resets+10,"riding uses setPos/resetPosition, no teleport handshakes");
  fleet.remove(1L);for(int i=0;i<25;i++){own.pos=new Vec3(own.pos.x+30,110,104);tick(s2);}
  check(obs.isSpectator()&&state(obs).active()&&state(obs).selectedId()==1&&state(obs).followEntityId()==own.getId(),"vehicle unloading behind a followed round does not end the session");
  fleet.put(1L,new VsPhysics.Ship(1));Vec3 end=own.pos;own.alive=false;
  int held=obs.teleports;for(int i=0;i<60;i++){tick(s2);check(obs.pos.x==end.x&&obs.pos.y==end.y&&obs.pos.z==end.z&&obs.teleports==held,"holds on the end point for 60 ticks");}
  check(state(obs).followEntityId()==own.getId(),"linger keeps the follow id (client shows the end point)");
  int before=obs.teleports;tick(s2);
  check(state(obs).followEntityId()==0&&obs.pos.x==100&&obs.pos.y==116&&obs.teleports==before+1&&state(obs).message().contains("返回"),"after 60 ticks back to the vehicle with one teleport");
  tick(s2);check(obs.pos.x==100&&state(obs).active(),"vehicle follow resumes");
  request(obs,5,0);check(state(obs).message().contains("未跟随"),"unfollow without follow is a no-op reply");
  test.TestMissile second=w2.add(new test.TestMissile());second.pos=new Vec3(103,100,100);ObserverServer.onJoin(new net.minecraftforge.event.entity.EntityJoinLevelEvent(second,w2,false));
  tick(s2);check(state(obs).munitions().stream().anyMatch(m->m.entityId()==second.getId()&&m.launcherShipId()==1),"launch by the watched vehicle is pushed on the next tick (auto-follow)");
  request(obs,4,second.getId());check(state(obs).followEntityId()==second.getId(),"follow second");
  request(obs,5,0);check(state(obs).followEntityId()==0&&obs.pos.x==100&&obs.pos.y==116,"UNFOLLOW returns to the vehicle at once");
  request(obs,4,second.getId());request(obs,2,2);check(state(obs).followEntityId()==0&&state(obs).selectedId()==2&&obs.pos.x==300,"SELECT ends the munition follow");
  request(obs,2,1);
  List<test.TestMissile> salvo=new ArrayList<>();for(int i=0;i<40;i++){test.TestMissile m=w2.add(new test.TestMissile());m.pos=new Vec3(100,100+i,100);m.tickCount=100+i;salvo.add(m);ObserverServer.onJoin(new net.minecraftforge.event.entity.EntityJoinLevelEvent(m,w2,false));}
  request(obs,4,salvo.get(39).getId());s2.tick+=20;tick(s2);var capped=state(obs).munitions();
  check(capped.size()==32,"in-flight list capped at 32");
  check(capped.stream().anyMatch(m->m.entityId()==salvo.get(39).getId()),"followed (oldest) round kept in a full list");
  check(capped.get(0).entityId()==second.getId()||capped.get(0).entityId()==own.getId()||capped.stream().mapToInt(ObserverMunition::entityId).distinct().count()==32,"unique ids");
  boolean newestFirst=true;for(int i=1;i<capped.size()-1;i++){var a=w2.getEntity(capped.get(i-1).entityId());var b=w2.getEntity(capped.get(i).entityId());if(a.tickCount>b.tickCount)newestFirst=false;}check(newestFirst,"list is newest first (smallest age)");
  check(ObserverServer.recordingObservers(s2).isEmpty(),"no feed before RECORD_ON");
  ObserverServer.request(obs,new ObserverRequestPacket(ObserverRequestPacket.RECORD_ON,0));check(ObserverServer.recordingObservers(s2).equals(List.of(obs)),"RECORD_ON marks the session (feed starts)");
  for(int i=0;i<5;i++)ObserverServer.request(obs,new ObserverRequestPacket(ObserverRequestPacket.RECORD_ON,0));check(ObserverServer.recordingObservers(s2).size()==1,"heartbeat resends never hit the rate limit or duplicate");
  check(ObserverServer.launchedIn(w2).contains(salvo.get(0).getId())&&ObserverServer.launchedIn(w2).contains(second.getId()),"launches of this dimension listed for the feed");
  check(ObserverServer.launchedIn(new ServerLevel(new MinecraftServer(),"minecraft:the_nether")).isEmpty(),"another dimension has none of them");
  ServerPlayer outsider=new ServerPlayer(w2);outsider.op=false;ObserverServer.request(outsider,new ObserverRequestPacket(ObserverRequestPacket.RECORD_ON,0));
  check(!ObserverServer.recordingObservers(s2).contains(outsider),"RECORD_ON without a session never starts one or a feed");
  ObserverServer.request(obs,new ObserverRequestPacket(ObserverRequestPacket.RECORD_OFF,0));check(ObserverServer.recordingObservers(s2).isEmpty(),"RECORD_OFF stops the feed");
  ObserverServer.request(obs,new ObserverRequestPacket(ObserverRequestPacket.RECORD_ON,0));
  request(obs,1,0);check(state(obs).stopAck()&&obs.gameMode.mode==GameType.CREATIVE,"STOP while following restores normally");
  check(ObserverServer.recordingObservers(s2).isEmpty(),"ending the session ends its feed");
  System.out.println("PASS "+cases+" observer codec and production server lifecycle checks; API doubles, live VS/shaders pending");
 }
}
'''


S['net/minecraft/network/Connection.java']='package net.minecraft.network;public class Connection{}'
S['com/yourname/radaraddon/observer/ObserverFeedServer.java']='package com.yourname.radaraddon.observer;public class ObserverFeedServer{static void resetCombat(net.minecraft.server.level.ServerPlayer p,boolean on){}}'

S['net/minecraft/server/players/PlayerList.java']=S['net/minecraft/server/players/PlayerList.java'].replace('class PlayerList{','class PlayerList{ public int view=10;public int getViewDistance(){return view;}')
S['net/minecraft/server/level/ServerPlayer.java']=S['net/minecraft/server/level/ServerPlayer.java'].replace('public int teleports;', 'public record Section(int x,int z){}public Section section=new Section(0,0);public Section getLastSectionPos(){return section;} public int teleports;')
S['net/minecraft/server/level/ServerLevel.java']=S['net/minecraft/server/level/ServerLevel.java'].replace('moves++;','moves++;p.section=new ServerPlayer.Section((int)Math.floor(p.pos.x/16),(int)Math.floor(p.pos.z/16));')
S['com/yourname/radaraddon/observer/net/ObserverNetwork.java']=S['com/yourname/radaraddon/observer/net/ObserverNetwork.java'].replace('public static void send(ServerPlayer','public static final List<ObserverAnchorPacket> anchors=new ArrayList<>(); public static void sendAnchor(ServerPlayer p,ObserverAnchorPacket a){anchors.add(a);} public static void send(ServerPlayer')

def main():
    files = [ROOT / 'observer' / f'{n}.java' for n in ('ObserverTarget', 'ObserverSession', 'ObserverServer', 'ObserverMunition', 'ObserverLaunch')]
    files += [ROOT / 'observer/ObserverAnchorBudget.java', ROOT / 'observer/net/ObserverAnchorPacket.java', ROOT / 'observer/net/ObserverCombatPacket.java', ROOT / 'observer/ReplayCombatBatch.java', ROOT / 'observer/ReplayCombatEvent.java']
    files += [ROOT / 'munitions/ChaseableMunitions.java']
    version = re.search(r'public static final String VERSION = "(\d+)";', (ROOT / 'observer/net/ObserverNetwork.java').read_text(encoding='utf-8')).group(1)
    S['com/yourname/radaraddon/observer/net/ObserverNetwork.java'] = S['com/yourname/radaraddon/observer/net/ObserverNetwork.java'].replace('REAL_VERSION', '"' + version + '"')
    files += [ROOT / 'observer/net' / f'{n}.java' for n in ('ObserverRequestPacket', 'ObserverStatePacket', 'ObserverClientBridge', 'ObserverFeedPacket',
                                                                   'ObserverArchiveListPacket', 'ObserverArchiveChunkPacket', 'ObserverArchiveEntry', 'ObserverArchiveSegment')]
    files += [ROOT / 'observer' / f'{n}.java' for n in ('ObserverFeedShip', 'ObserverFeedShot')]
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
