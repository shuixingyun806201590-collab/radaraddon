"""OBS-07 server recording glue: ReplayRecordServer / ReplayRecordArchive / observer channel v4 packets with Minecraft/Forge/VS doubles.

Compiles the production Forge-side classes against small boundary doubles (players, levels, ships, entities, events, FriendlyByteBuf)
plus the real recorder core and client codec, and checks:
  - start / stop / status semantics; the archive refuses non-operators; command permission is checked in test_replay_record.py;
  - every online player's vehicle in every dimension is in every frame (players 5 km apart, nobody observing), spectators do not make a
    hull "crewed", unloaded hulls are never sampled, uncrewed far hulls at 1 Hz and near ones every frame;
  - rounds: chaseable munitions anywhere, projectiles fired from a sampled hull, not stray arrows, not unloaded entities;
  - the 2-hour stop announces to operators only;
  - LIST and FETCH through the IO thread, CHUNKS_PER_TICK pieces per tick, reassembled bytes equal the file and decode;
  - request/list/chunk packet round trips, every truncation, trailing bytes, bounds;
  - channel v4 registers ids 0-5 on the observer channel only.
Not claimed: real VS poses, Forge event dispatch, real network flow control.
"""
from pathlib import Path
import re
import subprocess
import tempfile
from test_munition_terrain import java_tools
from test_munition_registry import S as REGISTRY_STUBS

REPO = Path(__file__).resolve().parents[2]
SRC = REPO / 'src/main/java'
PKG = SRC / 'com/yourname/radaraddon'
REAL = sorted((PKG / 'observer/record').glob('ReplayRecord*.java'))
REAL += [PKG / 'observer/record' / n for n in ('ReplayHullCapture.java', 'ReplayHullScan.java')]
REAL += [PKG / 'observer/ReplayMaterialCapture.java']
REAL += [PKG / 'observer' / (name+'.java') for name in ('ReplayCombatTape','ReplayCombatBatch','ReplayCombatEvent','ReplayCombatJournal','ReplayCombatEvents')]
REAL += [PKG / 'client/observer' / n for n in ('ServerReplayClient.java', 'ReplaySurveyPlan.java')]
REAL += [PKG / 'client/worldmap/WorldMapSurveyFocus.java']
REAL += [PKG / 'gps/GpsWorldProfile.java']
REAL += [PKG / 'observer' / n for n in ('ObserverFeedShip.java', 'ObserverFeedShot.java', 'ObserverTarget.java')]
REAL += [PKG / 'observer/net' / n for n in ('ObserverArchiveRequestPacket.java', 'ObserverArchiveListPacket.java', 'ObserverArchiveChunkPacket.java',
                                             'ObserverArchiveEntry.java', 'ObserverArchiveSegment.java')]
REAL += [PKG / 'client/observer/replay' / n for n in (
    'ReplayIO.java', 'ReplayClip.java', 'ReplayFrame.java', 'ReplayBody.java', 'ReplayProjectile.java', 'ReplayPose.java', 'ReplayLimits.java',
    'ReplayBlock.java', 'ReplayVanish.java', 'ReplayVec3.java', 'ReplayLimitedInput.java', 'ReplayReadBudget.java', 'ReplayDownload.java')]

S = {}
S['net/minecraft/network/FriendlyByteBuf.java'] = REGISTRY_STUBS['net/minecraft/network/FriendlyByteBuf.java'].replace(
    'public byte[] bytes()', 'public int readableBytes(){try{return input.available();}catch(IOException e){throw new IllegalArgumentException(e);}}'
    ' public void writeByteArray(byte[] b){writeVarInt(b.length);out.writeBytes(b);}'
    ' public byte[] readByteArray(int max){int n=readVarInt();if(n<0||n>max)throw new IllegalArgumentException("array");byte[] b=new byte[n];for(int i=0;i<n;i++)b[i]=(byte)readUnsignedByte();return b;}'
    ' public byte[] bytes()')
S['io/netty/handler/codec/DecoderException.java'] = 'package io.netty.handler.codec; public class DecoderException extends RuntimeException {public DecoderException(String s){super(s);}public DecoderException(String s,Throwable t){super(s,t);}}'
S['net/minecraft/resources/ResourceLocation.java'] = 'package net.minecraft.resources; public record ResourceLocation(String value) {public String toString(){return value;}}'
S['net/minecraft/resources/ResourceKey.java'] = 'package net.minecraft.resources; public record ResourceKey<T>(ResourceLocation location) {}'
S['net/minecraft/network/chat/Component.java'] = 'package net.minecraft.network.chat; public record Component(String text) {public static Component literal(String s){return new Component(s);}}'
S['net/minecraft/core/Direction.java'] = '''package net.minecraft.core; public enum Direction {DOWN,UP,NORTH,SOUTH,WEST,EAST;
 public int get3DDataValue(){return ordinal();}
 public static Direction getNearest(double x,double y,double z){double ax=Math.abs(x),ay=Math.abs(y),az=Math.abs(z);if(ax>=ay&&ax>=az)return x>0?EAST:WEST;if(az>=ay)return z>0?SOUTH:NORTH;return y>0?UP:DOWN;}}'''
S['net/minecraft/core/registries/BuiltInRegistries.java'] = '''package net.minecraft.core.registries; import net.minecraft.resources.ResourceLocation;
public class BuiltInRegistries { public static final Reg ENTITY_TYPE=new Reg(); public static class Reg { public ResourceLocation getKey(Object type){return new ResourceLocation(String.valueOf(type));} } }'''
S['net/minecraft/world/phys/Vec3.java'] = '''package net.minecraft.world.phys; public class Vec3 { public static final Vec3 ZERO=new Vec3(0,0,0); public final double x,y,z;
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public double distanceTo(Vec3 o){double a=x-o.x,b=y-o.y,c=z-o.z;return Math.sqrt(a*a+b*b+c*c);} public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);}
 public double lengthSqr(){return x*x+y*y+z*z;}}'''
S['net/minecraft/world/phys/AABB.java'] = '''package net.minecraft.world.phys; public class AABB { public final double minX,minY,minZ,maxX,maxY,maxZ;
 public AABB(double a,double b,double c,double d,double e,double f){minX=a;minY=b;minZ=c;maxX=d;maxY=e;maxZ=f;}
 public AABB inflate(double r){return new AABB(minX-r,minY-r,minZ-r,maxX+r,maxY+r,maxZ+r);}
 public boolean contains(Vec3 p){return p.x>=minX&&p.x<maxX&&p.y>=minY&&p.y<maxY&&p.z>=minZ&&p.z<maxZ;}}'''
S['net/minecraft/world/level/Level.java'] = 'package net.minecraft.world.level; public class Level {}'
S['net/minecraft/world/level/storage/LevelResource.java'] = 'package net.minecraft.world.level.storage; public class LevelResource { public static final LevelResource ROOT=new LevelResource(); }'
S['net/minecraft/world/entity/Entity.java'] = '''package net.minecraft.world.entity; import net.minecraft.world.phys.Vec3; import java.util.UUID;
public class Entity { static int next=1; public final int id=next++; public final UUID uuid=UUID.randomUUID(); public String type="test:entity"; public Vec3 pos=Vec3.ZERO,vel=Vec3.ZERO; public boolean alive=true,chaseable;
 public int getId(){return id;} public boolean isAlive(){return alive;} public boolean isRemoved(){return !alive;} public Object getType(){return type;} public Vec3 getDeltaMovement(){return vel;}
 public UUID getUUID(){return uuid;} public double getX(){return pos.x;} public double getY(){return pos.y;} public double getZ(){return pos.z;} public Vec3 position(){return pos;}}'''
S['net/minecraft/world/entity/projectile/Projectile.java'] = '''package net.minecraft.world.entity.projectile; import net.minecraft.world.entity.Entity;
public class Projectile extends Entity { public Entity owner; public Entity getOwner(){return owner;} }'''
S['net/minecraft/server/level/ServerLevel.java'] = '''package net.minecraft.server.level; import net.minecraft.resources.*; import net.minecraft.world.entity.Entity; import java.util.*;
public class ServerLevel extends net.minecraft.world.level.Level { final ResourceKey<net.minecraft.world.level.Level> key; public final List<ServerPlayer> players=new ArrayList<>(); public final Map<Integer,Entity> entities=new HashMap<>();
 public net.minecraft.server.MinecraftServer host; public net.minecraft.server.MinecraftServer getServer(){return host;} public ServerLevel(String dim){key=new ResourceKey<>(new ResourceLocation(dim));}
 public ResourceKey<net.minecraft.world.level.Level> dimension(){return key;} public List<ServerPlayer> players(){return players;} public Entity getEntity(int id){return entities.get(id);}}'''
S['net/minecraft/server/level/ServerPlayer.java'] = '''package net.minecraft.server.level; import net.minecraft.network.chat.Component; import java.util.*;
public class ServerPlayer extends net.minecraft.world.entity.Entity { public net.minecraft.server.MinecraftServer server; public boolean spectator,op; public final List<String> chat=new ArrayList<>();
 public ServerPlayer(net.minecraft.server.MinecraftServer s){server=s;} public boolean isSpectator(){return spectator;} public boolean hasPermissions(int n){return op;}
 public void sendSystemMessage(Component c){chat.add(c.text());}}'''
S['net/minecraft/server/MinecraftServer.java'] = '''package net.minecraft.server; import net.minecraft.server.level.*; import java.util.*; import java.nio.file.Path;
public class MinecraftServer { public int tick; public Path world; public final List<ServerLevel> levels=new ArrayList<>(); public final PlayerList list=new PlayerList();
 public boolean dedicated; public boolean isDedicatedServer(){return dedicated;}
 public int getTickCount(){return tick;} public Iterable<ServerLevel> getAllLevels(){return levels;} public PlayerList getPlayerList(){return list;}
 public Path getWorldPath(net.minecraft.world.level.storage.LevelResource r){return world;}
 public ServerLevel getLevel(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> k){for(ServerLevel l:levels)if(l.dimension().equals(k))return l;return null;}
 public static class PlayerList { public final List<ServerPlayer> players=new ArrayList<>(); public List<ServerPlayer> getPlayers(){return players;}
  public ServerPlayer getPlayer(UUID id){for(ServerPlayer p:players)if(p.getUUID().equals(id))return p;return null;}}}'''
S['net/minecraftforge/eventbus/api/SubscribeEvent.java'] = 'package net.minecraftforge.eventbus.api; public @interface SubscribeEvent {}'
S['net/minecraftforge/fml/common/Mod.java'] = 'package net.minecraftforge.fml.common; public @interface Mod { @interface EventBusSubscriber { String modid(); Bus bus(); enum Bus {FORGE,MOD} } }'
S['net/minecraftforge/event/TickEvent.java'] = '''package net.minecraftforge.event; public class TickEvent { public enum Phase {START,END} public Phase phase=Phase.END;
 public static class ServerTickEvent extends TickEvent { final net.minecraft.server.MinecraftServer s; public ServerTickEvent(net.minecraft.server.MinecraftServer s){this.s=s;} public net.minecraft.server.MinecraftServer getServer(){return s;} } }'''
S['net/minecraftforge/event/entity/EntityJoinLevelEvent.java'] = '''package net.minecraftforge.event.entity; public class EntityJoinLevelEvent { final net.minecraft.world.entity.Entity e; final net.minecraft.world.level.Level l;
 public EntityJoinLevelEvent(net.minecraft.world.entity.Entity e,net.minecraft.world.level.Level l){this.e=e;this.l=l;} public net.minecraft.world.entity.Entity getEntity(){return e;} public net.minecraft.world.level.Level getLevel(){return l;} }'''
S['net/minecraftforge/event/server/ServerStoppingEvent.java'] = '''package net.minecraftforge.event.server; public class ServerStoppingEvent { final net.minecraft.server.MinecraftServer s; public ServerStoppingEvent(net.minecraft.server.MinecraftServer s){this.s=s;} public net.minecraft.server.MinecraftServer getServer(){return s;} }'''
S['net/minecraftforge/network/NetworkEvent.java'] = '''package net.minecraftforge.network; public class NetworkEvent { public static class Context { public net.minecraft.server.level.ServerPlayer sender;
 public void enqueueWork(Runnable r){r.run();} public void setPacketHandled(boolean b){} public net.minecraft.server.level.ServerPlayer getSender(){return sender;} } }'''
S['com/yourname/radaraddon/RadarAddonMod.java'] = '''package com.yourname.radaraddon; public class RadarAddonMod { public static final String MOD_ID="radaraddon"; public static final Log LOGGER=new Log();
 public static class Log { public final java.util.List<String> lines=new java.util.ArrayList<>(); public void info(String f,Object... a){lines.add(f);} public void warn(String f,Object... a){lines.add("WARN "+f);if(a.length>0&&a[a.length-1] instanceof Throwable t)t.printStackTrace();} } }'''
S['com/yourname/radaraddon/campaign/CampaignPlayerShip.java'] = '''package com.yourname.radaraddon.campaign; import java.util.*;
public class CampaignPlayerShip { public static final Map<net.minecraft.server.level.ServerPlayer,Long> ON=new HashMap<>(); public static long of(net.minecraft.server.level.ServerPlayer p){return ON.getOrDefault(p,0L);} }'''
S['com/yourname/radaraddon/compat/taov/TaovAirFlightBridge.java'] = '''package com.yourname.radaraddon.compat.taov; public class TaovAirFlightBridge { public static net.minecraft.world.phys.Vec3 flightFacing(net.minecraft.server.level.ServerLevel l,Object ship){return null;} }'''
S['com/yourname/radaraddon/guidance/aam/DecoySim.java'] = '''package com.yourname.radaraddon.guidance.aam; import net.minecraft.world.phys.Vec3; import java.util.UUID;
public final class DecoySim { public final UUID id=UUID.randomUUID(); public Vec3 pos,vel; public final String type; public DecoySim(Vec3 p,String t){pos=p;vel=Vec3.ZERO;type=t;} }'''
S['com/yourname/radaraddon/guidance/aam/DecoyCloudIndex.java'] = '''package com.yourname.radaraddon.guidance.aam; import java.util.*;
public class DecoyCloudIndex { public static final Map<net.minecraft.server.level.ServerLevel,List<DecoySim>> ALL=new HashMap<>();
 public static List<DecoySim> query(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 c,double r,String only){return new ArrayList<>(ALL.getOrDefault(l,List.of()));} }'''
S['com/yourname/radaraddon/munitions/ChaseableMunitions.java'] = '''package com.yourname.radaraddon.munitions; public class ChaseableMunitions { public static boolean isChaseable(net.minecraft.world.entity.Entity e){return e!=null&&e.chaseable&&e.isAlive();} }'''
S['com/yourname/radaraddon/vs2/VsPhysics.java'] = '''package com.yourname.radaraddon.vs2; import net.minecraft.world.phys.*; import java.util.*;
public class VsPhysics { public static class Ship { public final long id; public double x,y,z; public boolean loaded=true; public Ship(long id,double x,double y,double z){this.id=id;this.x=x;this.y=y;this.z=z;} }
 public static final Map<net.minecraft.world.level.Level,List<Ship>> SHIPS=new HashMap<>(); public static int lookups;
 public static List<Object> allShips(net.minecraft.world.level.Level l){return new ArrayList<>(SHIPS.getOrDefault(l,List.of()));}
 public static Object loadedShipById(net.minecraft.world.level.Level l,long id){lookups++;for(Ship s:SHIPS.getOrDefault(l,List.of()))if(s.id==id&&s.loaded)return s;return null;}
 public static long shipId(Object s){return ((Ship)s).id;} public static Vec3 worldPos(Object s){Ship k=(Ship)s;return new Vec3(k.x,k.y,k.z);}
 public static AABB worldBounds(Object s){Ship k=(Ship)s;return k==null?null:new AABB(k.x-5,k.y-2,k.z-10,k.x+5,k.y+2,k.z+10);} public static String shipName(Object s){return "ship"+((Ship)s).id;} }'''
S['com/yourname/radaraddon/observer/ObserverFeedServer.java'] = '''package com.yourname.radaraddon.observer; import com.yourname.radaraddon.vs2.VsPhysics;
public class ObserverFeedServer { public static ObserverFeedShip ship(net.minecraft.server.level.ServerLevel level,Object o){VsPhysics.Ship s=(VsPhysics.Ship)o;return new ObserverFeedShip(s.id,-5,-2,-10,5,2,10,s.x,s.y,s.z,1,0,0,0,1,0,0,0,1,Math.min(7,s.id));} }'''
S['com/yourname/radaraddon/observer/ObserverServer.java'] = 'package com.yourname.radaraddon.observer;public class ObserverServer{static boolean recordingIn(net.minecraft.server.level.ServerLevel l){return true;}}'
S['net/minecraft/client/Minecraft.java'] = '''package net.minecraft.client;
 public class Minecraft{private static final Minecraft mc=new Minecraft();public static Minecraft getInstance(){return mc;}
 public java.io.File gameDirectory;public String profile="";public Object connection=new Object(); public Object getSingleplayerServer(){return null;}
 public Object getConnection(){return connection;}
 public final java.util.concurrent.LinkedBlockingQueue<Runnable> tasks=new java.util.concurrent.LinkedBlockingQueue<>();
 public void execute(Runnable task){tasks.add(task);} }'''
S['com/yourname/radaraddon/client/worldmap/WorldMapEngine.java'] = '''package com.yourname.radaraddon.client.worldmap;public class WorldMapEngine {
 public static final WorldMapEngine INSTANCE=new WorldMapEngine();public static int routeCalls;
 public static java.util.List<Long> requested=java.util.List.of();public static String source,dimension;
 public boolean surveyRecording(net.minecraft.client.Minecraft mc,String key,String dim,java.util.List<Long> areas){routeCalls++;source=key;dimension=dim;requested=areas;return key.equals(mc.profile)&&!areas.isEmpty();}
 public static String replayMapKey(net.minecraft.client.Minecraft mc){return mc.profile;} }'''
S['com/yourname/radaraddon/client/worldmap/GpsClientWorldKey.java'] = '''package com.yourname.radaraddon.client.worldmap;public class GpsClientWorldKey {
 public static String get(net.minecraft.client.Minecraft mc){return mc.profile;} }'''
S['com/yourname/radaraddon/gps/ReplayMapWorldKey.java'] = '''package com.yourname.radaraddon.gps;public class ReplayMapWorldKey {
 public static String forServer(net.minecraft.server.MinecraftServer server){return "world_stub";} }'''
S['com/yourname/radaraddon/observer/net/ObserverClientBridge.java'] = '''package com.yourname.radaraddon.observer.net; public class ObserverClientBridge { public static int lists,chunks;
 static java.util.function.Consumer<ObserverArchiveChunkPacket> receiver;
 public static void installArchive(java.util.function.Consumer<ObserverArchiveListPacket> l,java.util.function.Consumer<ObserverArchiveChunkPacket> c){receiver=c;}
 public static void acceptArchive(ObserverArchiveListPacket p){lists++;} public static void acceptChunk(ObserverArchiveChunkPacket p){chunks++;if(receiver!=null)receiver.accept(p);} }'''
S['com/yourname/radaraddon/observer/net/ObserverNetwork.java'] = '''package com.yourname.radaraddon.observer.net; import net.minecraft.server.level.ServerPlayer; import java.util.*;
public class ObserverNetwork { public static final Map<ServerPlayer,List<ObserverArchiveListPacket>> LISTS=new HashMap<>(); public static final Map<ServerPlayer,List<ObserverArchiveChunkPacket>> CHUNKS=new HashMap<>();
 public static void send(ObserverArchiveRequestPacket p){}
 public static void sendArchive(ServerPlayer p,ObserverArchiveListPacket l){LISTS.computeIfAbsent(p,k->new ArrayList<>()).add(l);}
 public static void sendChunk(ServerPlayer p,ObserverArchiveChunkPacket c){var b=new net.minecraft.network.FriendlyByteBuf();ObserverArchiveChunkPacket.encode(c,b);
  CHUNKS.computeIfAbsent(p,k->new ArrayList<>()).add(ObserverArchiveChunkPacket.decode(new net.minecraft.network.FriendlyByteBuf(b.bytes())));} }'''

S['com/mojang/brigadier/Command.java'] = 'package com.mojang.brigadier; public interface Command<S> { int run(com.mojang.brigadier.context.CommandContext<S> c); }'
S['com/mojang/brigadier/context/CommandContext.java'] = '''package com.mojang.brigadier.context; import java.util.*;
public class CommandContext<S> { final S s; public final Map<String,String> args=new HashMap<>(); public CommandContext(S s){this.s=s;} public S getSource(){return s;} }'''
S['com/mojang/brigadier/builder/ArgumentBuilder.java'] = '''package com.mojang.brigadier.builder; import java.util.*; import java.util.function.Predicate;
@SuppressWarnings("unchecked") public class ArgumentBuilder<S,T extends ArgumentBuilder<S,T>> { public final String name; public Predicate<S> req=s->true; public final List<ArgumentBuilder<S,?>> kids=new ArrayList<>(); public com.mojang.brigadier.Command<S> cmd;
 public ArgumentBuilder(String n){name=n;} public T requires(Predicate<S> p){req=p;return (T)this;} public T then(ArgumentBuilder<S,?> c){kids.add(c);return (T)this;} public T executes(com.mojang.brigadier.Command<S> c){cmd=c;return (T)this;}
 public ArgumentBuilder<S,?> child(String n){for(ArgumentBuilder<S,?> k:kids)if(k.name.equals(n))return k;return null;} }'''
S['com/mojang/brigadier/builder/LiteralArgumentBuilder.java'] = 'package com.mojang.brigadier.builder; public class LiteralArgumentBuilder<S> extends ArgumentBuilder<S,LiteralArgumentBuilder<S>> { public LiteralArgumentBuilder(String n){super(n);} }'
S['com/mojang/brigadier/builder/RequiredArgumentBuilder.java'] = 'package com.mojang.brigadier.builder; public class RequiredArgumentBuilder<S,T> extends ArgumentBuilder<S,RequiredArgumentBuilder<S,T>> { public RequiredArgumentBuilder(String n){super(n);} }'
S['com/mojang/brigadier/arguments/StringArgumentType.java'] = '''package com.mojang.brigadier.arguments; public class StringArgumentType { public static StringArgumentType greedyString(){return new StringArgumentType();}
 public static String getString(com.mojang.brigadier.context.CommandContext<?> c,String n){return c.args.get(n);} }'''
S['com/mojang/brigadier/CommandDispatcher.java'] = '''package com.mojang.brigadier; public class CommandDispatcher<S> { public com.mojang.brigadier.builder.LiteralArgumentBuilder<S> root; public void register(com.mojang.brigadier.builder.LiteralArgumentBuilder<S> b){root=b;} }'''
S['net/minecraft/commands/CommandSourceStack.java'] = '''package net.minecraft.commands; import net.minecraft.network.chat.Component; import java.util.*;
public class CommandSourceStack { public int level; public net.minecraft.server.MinecraftServer server; public final List<String> ok=new ArrayList<>(),fail=new ArrayList<>();
 public CommandSourceStack(net.minecraft.server.MinecraftServer s,int l){server=s;level=l;} public boolean hasPermission(int n){return level>=n;} public net.minecraft.server.MinecraftServer getServer(){return server;}
 public String getTextName(){return "op"+level;} public void sendSuccess(java.util.function.Supplier<Component> c,boolean b){ok.add(c.get().text());} public void sendFailure(Component c){fail.add(c.text());} }'''
S['net/minecraft/commands/Commands.java'] = '''package net.minecraft.commands; import com.mojang.brigadier.builder.*;
public class Commands { public static LiteralArgumentBuilder<CommandSourceStack> literal(String n){return new LiteralArgumentBuilder<>(n);}
 public static <T> RequiredArgumentBuilder<CommandSourceStack,T> argument(String n,T type){return new RequiredArgumentBuilder<>(n);} }'''
S['net/minecraftforge/event/RegisterCommandsEvent.java'] = '''package net.minecraftforge.event; public class RegisterCommandsEvent { public final com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack> d=new com.mojang.brigadier.CommandDispatcher<>();
 public com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack> getDispatcher(){return d;} }'''

from test_observer_recorder import STUBS as MODEL_STUBS
for _name in ('net/minecraft/core/BlockPos.java', 'net/minecraft/world/level/block/state/BlockState.java',
              'net/minecraft/world/level/block/entity/BlockEntity.java', 'net/minecraft/nbt/NbtUtils.java',
              'net/minecraft/world/level/chunk/LevelChunk.java'):
    S[_name] = MODEL_STUBS[_name]
S['net/minecraft/resources/ResourceLocation.java'] = S['net/minecraft/resources/ResourceLocation.java'].replace('public String toString()', 'public String getNamespace(){return value.split(":")[0];}public String getPath(){return value.split(":")[1];}public String toString()')
S['net/minecraft/core/registries/BuiltInRegistries.java'] = S['net/minecraft/core/registries/BuiltInRegistries.java'].replace('ENTITY_TYPE=new Reg()', 'ENTITY_TYPE=new Reg(), BLOCK=new Reg()')
S['net/minecraft/server/level/ServerLevel.java'] = S['net/minecraft/server/level/ServerLevel.java'].replace('public ServerLevel(String dim)',
    'public boolean live=true; public final Chunks chunks=new Chunks(); public Chunks getChunkSource(){return chunks;} '
    'public boolean isOutsideBuildHeight(net.minecraft.core.BlockPos p){return p.getY() < -64 || p.getY() >= 320;} '
    'public static class Chunks { public boolean available=true; public long reads,loads; public final net.minecraft.world.level.chunk.LevelChunk chunk=new net.minecraft.world.level.chunk.LevelChunk(); '
    'public net.minecraft.world.level.chunk.LevelChunk getChunkNow(int x,int z){reads++;return available?chunk:null;} '
    'public Object getChunk(int x,int z){loads++;throw new AssertionError("loaded a chunk");}} public ServerLevel(String dim)')
S['com/yourname/radaraddon/vs2/VsPhysics.java'] = S['com/yourname/radaraddon/vs2/VsPhysics.java'].replace('public class VsPhysics {', 'public class VsPhysics { public static boolean isLiveLevel(net.minecraft.server.level.ServerLevel level){return level!=null&&level.live;}')

HARNESS = r'''
import com.yourname.radaraddon.observer.record.*;import com.yourname.radaraddon.observer.net.*;import com.yourname.radaraddon.observer.*;
import com.yourname.radaraddon.campaign.CampaignPlayerShip;import com.yourname.radaraddon.vs2.VsPhysics;import com.yourname.radaraddon.guidance.aam.*;
import com.yourname.radaraddon.client.observer.replay.*;
import net.minecraft.server.MinecraftServer;import net.minecraft.server.level.*;import net.minecraft.world.entity.Entity;import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;import net.minecraft.network.FriendlyByteBuf;import net.minecraftforge.event.TickEvent;import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;import java.nio.file.*;import java.util.*;
public class GlueChecks {
 static int cases;static void check(boolean b,String why){if(!b)throw new AssertionError(why);cases++;}
 static void rejects(Runnable r,String why){try{r.run();}catch(RuntimeException ok){cases++;return;}throw new AssertionError(why);}
 static MinecraftServer server;static ServerLevel over,nether;
 static void tick(){server.tick++;TickEvent.ServerTickEvent e=new TickEvent.ServerTickEvent(server);ReplayRecordServer.onTick(e);ReplayRecordArchive.onTick(e);}
 static void settle(){for(int i=0;i<400;i++){try{Thread.sleep(5);}catch(InterruptedException e){}tick();}}
 static ServerPlayer player(ServerLevel l,boolean op){ServerPlayer p=new ServerPlayer(server);p.op=op;l.players.add(p);server.list.players.add(p);return p;}
 static List<ReplayClip> clips(Path root,String dim)throws Exception{List<ReplayClip> out=new ArrayList<>();
  try(var dirs=Files.newDirectoryStream(root)){for(Path d:dirs)try(var fs=Files.newDirectoryStream(d,"*.rarpl")){List<Path> sorted=new ArrayList<>();fs.forEach(sorted::add);Collections.sort(sorted);
   for(Path f:sorted)if(f.getFileName().toString().startsWith(dim))out.add(ReplayIO.read(f));}}return out;}

 static void codecs(){
  for(var p:List.of(new ObserverArchiveRequestPacket(0,"",""),new ObserverArchiveRequestPacket(1,"20261106-120000-x-abcd","minecraft_overworld-000.rarpl"),new ObserverArchiveRequestPacket(2,"",""))){
   var b=new FriendlyByteBuf();ObserverArchiveRequestPacket.encode(p,b);byte[] bytes=b.bytes();check(ObserverArchiveRequestPacket.decode(new FriendlyByteBuf(bytes)).equals(p),"request roundtrip");
   for(int n=0;n<bytes.length;n++){int k=n;rejects(()->ObserverArchiveRequestPacket.decode(new FriendlyByteBuf(Arrays.copyOf(bytes,k))),"truncated request");}
   rejects(()->ObserverArchiveRequestPacket.decode(new FriendlyByteBuf(Arrays.copyOf(bytes,bytes.length+1))),"trailing request byte");}
  rejects(()->ObserverArchiveRequestPacket.encode(new ObserverArchiveRequestPacket(1,"",""),new FriendlyByteBuf()),"FETCH needs an id and a file");
  rejects(()->ObserverArchiveRequestPacket.encode(new ObserverArchiveRequestPacket(0,"x",""),new FriendlyByteBuf()),"LIST carries nothing");
  rejects(()->ObserverArchiveRequestPacket.encode(new ObserverArchiveRequestPacket(3,"",""),new FriendlyByteBuf()),"unknown action");
  {var w=new FriendlyByteBuf();w.writeByte(9);w.writeUtf("",64);w.writeUtf("",160);rejects(()->ObserverArchiveRequestPacket.decode(new FriendlyByteBuf(w.bytes())),"wire unknown action");}
  List<ObserverArchiveSegment> segs=new ArrayList<>();for(int i=0;i<48;i++)segs.add(new ObserverArchiveSegment("minecraft:overworld",i,"minecraft_overworld-"+String.format("%03d",i)+".rarpl",9_000_000,i*300_000L,300_000));
  List<ObserverArchiveEntry> entries=new ArrayList<>();for(int i=0;i<32;i++)entries.add(new ObserverArchiveEntry("20261106-120000-rec-"+String.format("%04x",i),"战局".repeat(32),"op".repeat(16),1_700_000_000_000L,7_200_000,i%2==0,800_000_000L,segs));
  var list=new ObserverArchiveListPacket(true,"服务器录像",entries);var lb=new FriendlyByteBuf();ObserverArchiveListPacket.encode(list,lb);byte[] lbytes=lb.bytes();
  check(ObserverArchiveListPacket.decode(new FriendlyByteBuf(lbytes)).equals(list),"full listing roundtrip");
  check(lbytes.length<256*1024,"full listing under 256 KiB ("+lbytes.length+")");
  for(int n=0;n<lbytes.length;n+=97){int k=n;rejects(()->ObserverArchiveListPacket.decode(new FriendlyByteBuf(Arrays.copyOf(lbytes,k))),"truncated listing");}
  rejects(()->ObserverArchiveListPacket.decode(new FriendlyByteBuf(Arrays.copyOf(lbytes,lbytes.length+1))),"trailing listing byte");
  List<ObserverArchiveEntry> more=new ArrayList<>(entries);more.add(entries.get(0));rejects(()->new ObserverArchiveListPacket(true,"",more),"33 entries denied");
  List<ObserverArchiveSegment> moreSegs=new ArrayList<>(segs);moreSegs.add(segs.get(0));check(!new ObserverArchiveEntry("a","b","c",0,0,true,0,moreSegs).valid(),"49 segments invalid");
  {var w=new FriendlyByteBuf();w.writeBoolean(true);w.writeUtf("",200);w.writeVarInt(33);rejects(()->ObserverArchiveListPacket.decode(new FriendlyByteBuf(w.bytes())),"wire entry count bounded");}
  byte[] data=new byte[ObserverArchiveChunkPacket.CHUNK];new Random(1).nextBytes(data);int total=ObserverArchiveChunkPacket.CHUNK*2+5;
  var c=new ObserverArchiveChunkPacket(3,"20261106-120000-x-abcd","minecraft_overworld-000.rarpl",0,3,total,data);var cb=new FriendlyByteBuf();ObserverArchiveChunkPacket.encode(c,cb);byte[] cbytes=cb.bytes();
  check(ObserverArchiveChunkPacket.decode(new FriendlyByteBuf(cbytes)).equals(c),"chunk roundtrip");check(cbytes.length<32*1024,"chunk packet under 32 KiB");
  for(int n=0;n<cbytes.length;n+=211){int k=n;rejects(()->ObserverArchiveChunkPacket.decode(new FriendlyByteBuf(Arrays.copyOf(cbytes,k))),"truncated chunk");}
  rejects(()->ObserverArchiveChunkPacket.decode(new FriendlyByteBuf(Arrays.copyOf(cbytes,cbytes.length+1))),"trailing chunk byte");
  check(!new ObserverArchiveChunkPacket(3,"a","b",2,3,total,new byte[6]).valid()&&new ObserverArchiveChunkPacket(3,"a","b",2,3,total,new byte[5]).valid(),"last piece is the remainder");
  check(!new ObserverArchiveChunkPacket(3,"a","b",0,4,total,data).valid(),"count must match total");
  check(!new ObserverArchiveChunkPacket(3,"a","b",3,3,total,new byte[5]).valid(),"index inside count");
  check(!new ObserverArchiveChunkPacket(3,"a","b",0,1,ObserverArchiveChunkPacket.MAX_TOTAL+1,new byte[0]).valid(),"total bounded by the client file limit");
 }

 static void commands(){
  var ev=new net.minecraftforge.event.RegisterCommandsEvent();ReplayRecordCommands.onRegister(ev);var root=ev.d.root;
  check(root.name.equals("radar_replay"),"root /radar_replay");
  var op=new net.minecraft.commands.CommandSourceStack(server,2);var user=new net.minecraft.commands.CommandSourceStack(server,0);var one=new net.minecraft.commands.CommandSourceStack(server,1);
  check(root.req.test(op)&&!root.req.test(user)&&!root.req.test(one),"operators (permission 2) only");
  var rec=root.child("record");check(rec!=null&&rec.req.test(user),"permission sits on the root node");
  var start=rec.child("start");var stop=rec.child("stop");var status=rec.child("status");check(start!=null&&stop!=null&&status!=null&&start.child("name")!=null,"start [name] / stop / status");
  var ctx=new com.mojang.brigadier.context.CommandContext<>(op);
  check(status.cmd.run(ctx)==0&&op.ok.get(op.ok.size()-1).contains("没有"),"status idle");
  check(stop.cmd.run(ctx)==0&&!op.fail.isEmpty(),"stop idle fails");
  ctx.args.put("name","命令 战局");check(start.child("name").cmd.run(ctx)==1&&ReplayRecordServer.recording()&&op.ok.get(op.ok.size()-1).contains("命令 战局"),"start with a name");
  check(start.cmd.run(ctx)==0&&op.fail.get(op.fail.size()-1).contains("已有录制"),"second start fails");
  check(status.cmd.run(ctx)==1,"status recording");
  check(stop.cmd.run(ctx)==1&&!ReplayRecordServer.recording()&&op.ok.get(op.ok.size()-1).contains("已停止"),"stop");
 }
 public static void main(String[] a)throws Exception{
  codecs();
  Path world=Files.createTempDirectory("glue-world");server=new MinecraftServer();server.world=world;over=new ServerLevel("minecraft:overworld");nether=new ServerLevel("minecraft:the_nether");server.levels.add(over);server.levels.add(nether);over.host=server;nether.host=server;
  List<VsPhysics.Ship> os=new ArrayList<>(),ns=new ArrayList<>();VsPhysics.SHIPS.put(over,os);VsPhysics.SHIPS.put(nether,ns);
  ServerPlayer admin=player(over,true),pleb=player(over,false);
  List<Long> crewOver=new ArrayList<>(),crewNether=new ArrayList<>();
  for(int i=1;i<=24;i++){VsPhysics.Ship s=new VsPhysics.Ship(i,i*5000,80,-i*5000);os.add(s);ServerPlayer p=player(over,false);p.pos=new Vec3(s.x,s.y,s.z);CampaignPlayerShip.ON.put(p,(long)i);crewOver.add((long)i);}
  for(int i=101;i<=106;i++){VsPhysics.Ship s=new VsPhysics.Ship(i,i*300,60,0);ns.add(s);ServerPlayer p=player(nether,false);CampaignPlayerShip.ON.put(p,(long)i);crewNether.add((long)i);}
  VsPhysics.Ship near=new VsPhysics.Ship(500,5000+100,80,-5000);os.add(near);              // AI 100 m from crewed hull 1
  VsPhysics.Ship far=new VsPhysics.Ship(501,-90000,80,0);os.add(far);                      // AI far from everyone
  VsPhysics.Ship unloaded=new VsPhysics.Ship(502,5000,80,-5000);unloaded.loaded=false;os.add(unloaded);
  VsPhysics.Ship watched=new VsPhysics.Ship(503,-50000,80,0);os.add(watched);ServerPlayer spec=player(over,false);spec.spectator=true;CampaignPlayerShip.ON.put(spec,503L);
  commands();
  over.chunks.chunk.air=false;
  check(!ReplayRecordServer.recording()&&ReplayRecordServer.status(server).contains("没有"),"status when idle");
  check(ReplayRecordServer.stop(server,"x").contains("没有"),"stop when idle");
  Vec3 radarPoint=new Vec3(10,70,12), impactPoint=new Vec3(200,80,22); UUID taggedRound=new UUID(22,33);
  ReplayCombatEvents.lock(over,"held-a",3,1,radarPoint,impactPoint,60);
  String started=ReplayRecordServer.start(server,"测试战局","admin");check(started.contains("测试战局")&&ReplayRecordServer.recording(),"start");
  check(ReplayRecordServer.start(server,"again","admin").contains("已有录制"),"second start refused");
  // rounds: a CBC-like shell fired from crewed hull 3, a chaseable missile far away, a stray arrow, an unloaded chaseable
  for(int t=0;t<8;t++)tick();
  ReplayCombatEvents.lock(over,"held-b",4,1,radarPoint,impactPoint,3);
  ReplayCombatEvents.unlock(over,"held-a");
  ReplayCombatEvents.hit(over,4,1,taggedRound,impactPoint);
  ReplayCombatEvents.hit(over,4,1,taggedRound,impactPoint);
  ReplayCombatEvents.destroyed(over,0,1,null,impactPoint);
  ReplayCombatEvents.destroyed(over,0,1,null,impactPoint);
  Projectile shell=new Projectile();shell.pos=new Vec3(15000,80,-15000);shell.vel=new Vec3(10,0,0);shell.type="createbigcannons:he_shell";over.entities.put(shell.id,shell);ReplayRecordServer.onJoin(new EntityJoinLevelEvent(shell,over));
  Projectile arrow=new Projectile();arrow.pos=new Vec3(777,64,777);over.entities.put(arrow.id,arrow);ReplayRecordServer.onJoin(new EntityJoinLevelEvent(arrow,over));
  Entity missile=new Entity();missile.chaseable=true;missile.pos=new Vec3(-70000,300,0);missile.type="radaraddon:missile";over.entities.put(missile.id,missile);ReplayRecordServer.onJoin(new EntityJoinLevelEvent(missile,over));
  Entity gone=new Entity();gone.chaseable=true;ReplayRecordServer.onJoin(new EntityJoinLevelEvent(gone,over));        // never in getEntity (unloaded)
  DecoyCloudIndex.ALL.put(over,List.of(new DecoySim(new Vec3(5000,90,-5000),"FLARE")));
  Random rnd=new Random(7);for(int t=0;t<1992;t++){tick();for(VsPhysics.Ship s:os){s.x+=0.5+rnd.nextDouble();s.y+=rnd.nextDouble()-.5;}}
  String status=ReplayRecordServer.status(server);check(status.contains("录制中")&&status.contains("玩家 30"),"status while recording: "+status);
  ReplayRecordServer.stop(server,"测试结束");check(!ReplayRecordServer.recording(),"stopped");ReplayRecordServer.onStopping(new ServerStoppingEvent(server));
  Path root=world.resolve("radaraddon").resolve("replays");
  List<ReplayClip> overClips=clips(root,"minecraft_overworld"),netherClips=clips(root,"minecraft_the_nether");
  check(overClips.size()==1&&netherClips.size()==1,"one segment per dimension");
  ReplayClip oc=overClips.get(0),nc=netherClips.get(0);
  check(oc.events().get(0).timeMillis()==0&&oc.events().get(0).sensorKey().equals("held-a")&&oc.events().get(0).kind()==ReplayCombatEvent.LOCK,"pre-existing authoritative lock initializes file at time zero");
  check(oc.events().stream().filter(e->e.kind()==ReplayCombatEvent.UNLOCK).count()==2,"physical release and observed lease expiry are independent");
  check(oc.events().stream().filter(e->e.kind()==ReplayCombatEvent.HIT&&taggedRound.equals(e.munition())&&e.targetShip()==1&&e.x()==200).count()==1,"same verified munition and hull is booked once at its world point");
  check(oc.events().stream().filter(e->e.kind()==ReplayCombatEvent.DESTROYED).count()==1&&nc.events().isEmpty(),"destruction is a separate fact, never copied across dimensions");
  String singleplayer=com.yourname.radaraddon.gps.GpsWorldProfile.singleplayer(world);
  check(oc.mapKey().equals(singleplayer)&&nc.mapKey().equals(singleplayer)&&!nc.dimension().equals(oc.dimension()),"raw integrated server files bind GPS save and segment dimension without a download");
  check(oc.frames().size()==500&&nc.frames().size()==500,"5 Hz over 2000 ticks ("+oc.frames().size()+")");
  int nearFrames=0,farFrames=0;boolean shellSeen=false,missileSeen=false,arrowSeen=false,decoySeen=false;
  for(ReplayFrame f:oc.frames()){Set<Long> ids=new HashSet<>();for(ReplayPose p:f.poses())ids.add(p.id());
   for(long id:crewOver)check(ids.contains(id),"overworld crewed hull "+id+" in every frame");
   check(!ids.contains(502L),"unloaded hull never sampled");
   if(ids.contains(500L))nearFrames++;if(ids.contains(501L))farFrames++;
   for(ReplayProjectile p:f.projectiles()){shellSeen|=p.kind().equals("createbigcannons:he_shell");missileSeen|=p.kind().equals("radaraddon:missile");arrowSeen|=p.id().equals(arrow.uuid);decoySeen|=p.kind().equals("radaraddon:decoy_flare");}}
  for(ReplayFrame f:nc.frames()){Set<Long> ids=new HashSet<>();for(ReplayPose p:f.poses())ids.add(p.id());for(long id:crewNether)check(ids.contains(id),"nether crewed hull "+id+" in every frame");}
  check(nearFrames==500,"uncrewed hull near crew every frame ("+nearFrames+")");
  check(farFrames==100,"uncrewed far hull at 1 Hz ("+farFrames+")");
  int specFrames=0;for(ReplayFrame f:oc.frames())for(ReplayPose p:f.poses())if(p.id()==503)specFrames++;
  check(specFrames==100,"a spectator does not make a hull crewed: still uncrewed 1 Hz ("+specFrames+")");
  check(shellSeen&&missileSeen&&decoySeen&&!arrowSeen,"shell from a crewed hull, far chaseable missile, decoy recorded; stray arrow not");
  check(oc.bodies().get(0).name().equals("ship1"),"body name from the hull");
  check(oc.bodies().get(0).blocks().size()==800&&oc.bodies().get(0).appearanceComplete(),"real server entry saves 800 initial hull cells, not an empty model");
  check(oc.bodies().stream().anyMatch(b->b.id()>7&&b.airframeId()==7),"server segment preserves sampled attachment grouping alongside appearance");
  check(nc.bodies().get(0).blocks().isEmpty()&&nc.bodies().get(0).appearanceComplete(),"loaded air remains honest empty geometry");
  check(over.chunks.loads==0&&nether.chunks.loads==0,"server capture never force loads chunks");
  // 2-hour stop announces to operators only
  int adminChat=admin.chat.size(),plebChat=pleb.chat.size();
  ReplayRecordServer.start(server,"","admin");int start=server.tick;server.tick=start+(int)ReplayRecordLimits.MAX_TICKS-1;tick();
  check(!ReplayRecordServer.recording()&&admin.chat.size()==adminChat+1&&admin.chat.get(adminChat).contains("2 小时")&&pleb.chat.size()==plebChat,"2 h stop announced to operators: "+admin.chat);
  ReplayRecordServer.onStopping(new ServerStoppingEvent(server));
  // archive: refuse non-operators, list, fetch, reassemble
  ReplayRecordArchive.request(pleb,new ObserverArchiveRequestPacket(0,"",""));
  check(ObserverNetwork.LISTS.containsKey(pleb)&&ObserverNetwork.LISTS.get(pleb).size()==1&&!ObserverNetwork.LISTS.get(pleb).get(0).ok(),"non-operator refused at once");
  ReplayRecordArchive.request(admin,new ObserverArchiveRequestPacket(0,"",""));settle();
  ObserverArchiveListPacket listing=ObserverNetwork.LISTS.get(admin).get(ObserverNetwork.LISTS.get(admin).size()-1);
  for(ObserverArchiveListPacket l:ObserverNetwork.LISTS.get(pleb))check(l.entries().isEmpty(),"a non-operator never receives a listing");
  check(listing.ok()&&listing.entries().size()==3,"listing: "+listing.message()+" "+listing.entries().size());
  ObserverArchiveEntry test=null;for(ObserverArchiveEntry e:listing.entries())if(e.name().equals("测试战局"))test=e;check(test!=null&&test.finished()&&test.segments().size()==2,"listed recording with both dimensions");
  ObserverArchiveSegment seg=test.segments().get(0);for(ObserverArchiveSegment s:test.segments())if(s.bytes()>seg.bytes())seg=s;server.tick+=20;
  ReplayRecordArchive.request(admin,new ObserverArchiveRequestPacket(1,test.id(),"../"+seg.file()));settle();
  check(!ObserverNetwork.LISTS.get(admin).get(ObserverNetwork.LISTS.get(admin).size()-1).ok(),"an unlisted file is refused");
  server.tick+=20;ReplayRecordArchive.request(admin,new ObserverArchiveRequestPacket(1,test.id(),seg.file()));
  server.tick+=20;ReplayRecordArchive.request(admin,new ObserverArchiveRequestPacket(1,test.id(),seg.file()));
  check(!ObserverNetwork.LISTS.get(admin).get(ObserverNetwork.LISTS.get(admin).size()-1).ok(),"one download per player");
  int perTick=0;   // pieces sent by the first tick that sends any
  for(int i=0;i<400&&perTick==0;i++){Thread.sleep(5);int sizeBefore=ObserverNetwork.CHUNKS.getOrDefault(admin,List.of()).size();tick();perTick=ObserverNetwork.CHUNKS.getOrDefault(admin,List.of()).size()-sizeBefore;}
  settle();List<ObserverArchiveChunkPacket> pieces=ObserverNetwork.CHUNKS.get(admin);check(pieces!=null&&!pieces.isEmpty(),"pieces sent");
  check(perTick==2&&pieces.size()>2,"two pieces per tick ("+perTick+" of "+pieces.size()+")");
  ReplayDownload d=new ReplayDownload(test.id(),seg.file());ReplayDownload.State st=null;for(ObserverArchiveChunkPacket c:pieces)st=d.accept(c.ticket(),c.recordingId(),c.file(),c.index(),c.count(),c.total(),c.data());
  check(st==ReplayDownload.State.DONE,"download complete");
  byte[] disk=Files.readAllBytes(root.resolve(test.id()).resolve(seg.file()));check(Arrays.equals(d.bytes(),disk),"downloaded bytes equal the server file");
  Path game=Files.createTempDirectory("glue-game");Path saved=ReplayIO.importAsync(game,d.localName(),d.bytes()).get();check(ReplayIO.read(saved).frames().size()>0,"downloaded segment decodes on the client");
  var mc=net.minecraft.client.Minecraft.getInstance();mc.gameDirectory=game.toFile();mc.profile="replayworld_12345678-1234-4234-8234-123456789abc";
  com.yourname.radaraddon.client.observer.ServerReplayClient.fetch(test,seg);
  mc.profile="other_world";for(var c:pieces)ObserverClientBridge.acceptChunk(c);
  var task=mc.tasks.poll(10,java.util.concurrent.TimeUnit.SECONDS);check(task!=null,"server download publication callback");task.run();
  ReplayClip mapped=ReplayIO.read(saved);
  check(mapped.mapKey().equals("replayworld_12345678-1234-4234-8234-123456789abc")&&mapped.dimension().equals(seg.dimension()),"actual server fetch binds requested world and recorded dimension before leaving to the title screen");
  check(com.yourname.radaraddon.client.worldmap.WorldMapEngine.routeCalls==1&&com.yourname.radaraddon.client.worldmap.WorldMapEngine.source.equals(mapped.mapKey())&&com.yourname.radaraddon.client.worldmap.WorldMapEngine.dimension.equals(mapped.dimension()),"verified download reaches GPS with the recorded source and dimension");
  check(!com.yourname.radaraddon.client.worldmap.WorldMapEngine.requested.isEmpty()&&com.yourname.radaraddon.client.worldmap.WorldMapEngine.requested.size()<=128,"real segment supplies bounded occupied areas");
  var manual=ReplayIO.readAsync(saved,clip->{
    check(Thread.currentThread().getName().equals("radaraddon-replay-io"),"survey route extraction runs on replay IO worker");
    return com.yourname.radaraddon.client.observer.ReplaySurveyPlan.from(clip);
  }).get();
  check(manual.areas().equals(com.yourname.radaraddon.client.worldmap.WorldMapEngine.requested),"saved recording and verified download resolve the same route");
  check(manual.unavailableReason(mapped.mapKey(),mapped.dimension()).isEmpty(),"saved clip eligible only in owning world and dimension");
  check(!manual.unavailableReason("different_save",mapped.dimension()).isEmpty(),"identical dimension in another world cannot backfill");
  check(!manual.unavailableReason("",mapped.dimension()).isEmpty(),"wait for verified world key");
  check(!manual.unavailableReason(mapped.mapKey(),"other:world").isEmpty(),"wrong dimension cannot backfill");
  check(!new com.yourname.radaraddon.client.observer.ReplaySurveyPlan("",mapped.dimension(),manual.areas()).unavailableReason(mapped.mapKey(),mapped.dimension()).isEmpty(),"unbound legacy recording refuses backfill");
  check(!new com.yourname.radaraddon.client.observer.ReplaySurveyPlan(mapped.mapKey(),mapped.dimension(),List.of()).unavailableReason(mapped.mapKey(),mapped.dimension()).isEmpty(),"empty recording cannot cause sampling near the player");
  com.yourname.radaraddon.client.observer.ServerReplayClient.fetch(test,seg);
  com.yourname.radaraddon.client.observer.ServerReplayClient.disconnected();
  for(var c:pieces)ObserverClientBridge.acceptChunk(c);
  check(!com.yourname.radaraddon.client.observer.ServerReplayClient.downloading()&&mc.tasks.isEmpty(),"disconnect cancels old transfer and ignores its late chunks");
  System.out.println("replay record glue checks: "+cases);
 }
}
'''


def channel_checks():
    net = (PKG / 'observer/net/ObserverNetwork.java').read_text(encoding='utf-8')
    assert 'VERSION = "6"' in net, 'observer channel bumped to 4'
    ids = [int(x) for x in re.findall(r'CHANNEL\.registerMessage\((\d+),', net)]
    assert ids == list(range(8)), ids
    assert 'ObserverArchiveRequestPacket.class' in net and 'PLAY_TO_SERVER' in net.split('ObserverArchiveRequestPacket.class')[1].split(';')[0]
    for p in ('ObserverArchiveListPacket.class', 'ObserverArchiveChunkPacket.class'):
        assert 'PLAY_TO_CLIENT' in net.split(p)[1].split(';')[0], p
    for f in (PKG / 'network').rglob('*.java'):
        assert 'ObserverArchive' not in f.read_text(encoding='utf-8', errors='ignore'), 'main channel untouched: ' + f.name
    # the archive handler checks permission before touching the store
    arc = (PKG / 'observer/record/ReplayRecordArchive.java').read_text(encoding='utf-8')
    body = arc.split('public static void request(')[1]
    assert body.index('hasPermissions(2)') < body.index('writer()'), 'permission first'
    return 6


MUTATIONS = [
    ('observer/record/ReplayRecordServer.java', 'models.sample(level, hulls)', 'hulls', 'server-capture-disconnected'),
    ('observer/record/ReplayRecordStore.java', 'out.writeInt(b.blocks());', 'out.writeInt(0);', 'model-header-lost'),
    ('observer/record/ReplayRecordServer.java', 'if (p.isSpectator() || !p.isAlive()) continue;', 'if (!p.isAlive()) continue;', 'spectators are not crew'),
    ('observer/record/ReplayRecordServer.java', 'if (!far && d > ReplayRecordLimits.NEAR_CREW) continue;', '', 'far uncrewed hulls at 1 Hz'),
    ('observer/record/ReplayRecordArchive.java', 'if (!p.hasPermissions(2)) {\n            ObserverNetwork', 'if (false) {\n            ObserverNetwork', 'archive permission'),
    ('observer/record/ReplayRecordArchive.java', 'CHUNKS_PER_TICK = 2', 'CHUNKS_PER_TICK = 8', 'pieces per tick'),
    ('observer/record/ReplayRecordServer.java', 'keep = inBoxes(level, e.position()) ||', 'keep = true ||', 'stray projectiles'),
    ('observer/record/ReplayRecordCommands.java', 'PERMISSION = 2', 'PERMISSION = 0', 'command permission'),
]


def main():
    import sys
    n = channel_checks()
    code, out = run([])
    print(out)
    if code:
        raise SystemExit('glue checks failed')
    print('channel/source checks:', n)
    if '--no-mutations' in sys.argv:
        return
    survived = []
    for path, old, new, what in MUTATIONS:
        code, out = run([(path, old, new)])
        why = [l for l in out.splitlines() if 'AssertionError' in l or 'error:' in l][:1]
        if code and why and 'error:' in why[0]:
            raise SystemExit('mutation ' + what + ' does not compile: ' + why[0])
        print('mutation', what + ':', 'killed' if code else 'SURVIVED', why[0][:160] if why else '')
        if not code:
            survived.append(what)
    if survived:
        raise SystemExit('mutations survived: ' + ', '.join(survived))
    print('mutations killed:', len(MUTATIONS))


def run(overrides):
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix='replay-record-glue-') as d:
        work = Path(d)
        src = work / 'src'
        for name, content in S.items():
            p = src / name
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(content, encoding='utf-8')
        for f in REAL:
            out = src / f.relative_to(SRC)
            out.parent.mkdir(parents=True, exist_ok=True)
            text = f.read_text(encoding='utf-8')
            key = str(f.relative_to(PKG)).replace('\\', '/')
            for path, old, new in overrides:
                if path == key:
                    if old not in text:
                        raise SystemExit('mutation anchor missing: ' + old)
                    text = text.replace(old, new, 1)
            out.write_text(text, encoding='utf-8')
        (src / 'GlueChecks.java').write_text(HARNESS, encoding='utf-8')
        classes = work / 'classes'
        classes.mkdir()
        r = subprocess.run([javac, '-encoding', 'UTF-8', '-d', str(classes)] + [str(p) for p in src.rglob('*.java')], capture_output=True, text=True)
        if r.returncode:
            return r.returncode, r.stdout + r.stderr
        r = subprocess.run([java, '-cp', str(classes), 'GlueChecks'], capture_output=True, text=True, timeout=600)
        return r.returncode, '\n'.join(l for l in (r.stdout + r.stderr).strip().splitlines() if 'JAVA_TOOL_OPTIONS' not in l)


if __name__ == '__main__':
    main()
