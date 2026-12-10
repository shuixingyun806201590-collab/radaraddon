"""Explicit boundaries for production server tests, never substituted in the mod.

The behavior run models Minecraft futures/tickets and Forge events/config. The
second compiler pass excludes every net.minecraft fixture and uses the actual
1.20.1 Mojmap API. VS adapters and the mod entry/logger remain project fixtures.
"""

COMMON = {
"com/yourname/radaraddon/RadarAddonMod.java": """package com.yourname.radaraddon;
public final class RadarAddonMod {
 public static final String MOD_ID="radaraddon";
 public static final TestLogger LOGGER=new TestLogger();
 public static final class TestLogger {
  public int warnings;
  public void warn(String text,Throwable failure){warnings++;}
 }
}
""",
"net/minecraftforge/common/ForgeConfigSpec.java": """package net.minecraftforge.common;
public final class ForgeConfigSpec {
 public static final class BooleanValue {
  private boolean value; public boolean unavailable;
  BooleanValue(boolean value){this.value=value;}
  public Boolean get(){if(unavailable)throw new IllegalStateException();return value;}
  public void set(boolean value){this.value=value;}
 }
 public static final class IntValue {
  private int value; public boolean unavailable;
  IntValue(int value){this.value=value;}
  public Integer get(){if(unavailable)throw new IllegalStateException();return value;}
  public void set(int value){this.value=value;}
 }
 public static final class Builder {
  public Builder push(String text){return this;}
  public Builder pop(){return this;}
  public Builder comment(String... text){return this;}
  public BooleanValue define(String name,boolean value){return new BooleanValue(value);}
  public IntValue defineInRange(String name,int value,int low,int high){return new IntValue(value);}
  public ForgeConfigSpec build(){return new ForgeConfigSpec();}
 }
}
""",
"net/minecraftforge/eventbus/api/SubscribeEvent.java": """package net.minecraftforge.eventbus.api;
@java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
public @interface SubscribeEvent {}
""",
"net/minecraftforge/fml/common/Mod.java": """package net.minecraftforge.fml.common;
public @interface Mod {
 public @interface EventBusSubscriber {
  String modid(); Bus bus(); enum Bus { FORGE, MOD }
 }
}
""",
"net/minecraftforge/event/TickEvent.java": """package net.minecraftforge.event;
public class TickEvent {
 public enum Phase {START, END}
 public static class ServerTickEvent {public final Phase phase; public ServerTickEvent(Phase p){phase=p;}}
}
""",
"net/minecraftforge/event/entity/player/PlayerEvent.java": """package net.minecraftforge.event.entity.player;
public class PlayerEvent {
 private final Object player; public PlayerEvent(Object p){player=p;}
 public Object getEntity(){return player;}
 public static class PlayerLoggedOutEvent extends PlayerEvent {public PlayerLoggedOutEvent(Object p){super(p);}}
}
""",
"net/minecraftforge/event/level/LevelEvent.java": """package net.minecraftforge.event.level;
public class LevelEvent {
 private final Object level; public LevelEvent(Object level){this.level=level;}
 public Object getLevel(){return level;}
 public static class Unload extends LevelEvent {public Unload(Object level){super(level);}}
}
""",
"net/minecraftforge/event/server/ServerStoppedEvent.java": """package net.minecraftforge.event.server;
public class ServerStoppedEvent {}
""",
"net/minecraftforge/event/RegisterCommandsEvent.java": """package net.minecraftforge.event;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
public class RegisterCommandsEvent {
 private final CommandDispatcher<CommandSourceStack> dispatcher=new CommandDispatcher<>();
 public CommandDispatcher<CommandSourceStack> getDispatcher(){return dispatcher;}
}
""",
}

BEHAVIOR = {
"net/minecraft/world/level/Level.java": """package net.minecraft.world.level;
public class Level {}
""",
"net/minecraft/world/level/ChunkPos.java": """package net.minecraft.world.level;
public final class ChunkPos {
 public final int x,z; public ChunkPos(int x,int z){this.x=x;this.z=z;}
 public long toLong(){return (x&0xffffffffL)|((long)z<<32);}
 public int getMinBlockX(){return x*16;} public int getMaxBlockX(){return x*16+15;}
 public int getMinBlockZ(){return z*16;} public int getMaxBlockZ(){return z*16+15;}
}
""",
"net/minecraft/world/level/border/WorldBorder.java": """package net.minecraft.world.level.border;
import net.minecraft.world.level.ChunkPos;
public final class WorldBorder {
 public double minX=-29999984,maxX=29999984,minZ=-29999984,maxZ=29999984;
 // These overloads follow actual MC1.20.1 bytecode: chunk intersection vs strict point containment.
 public boolean isWithinBounds(ChunkPos p){return p.getMaxBlockX()>minX&&p.getMinBlockX()<maxX&&p.getMaxBlockZ()>minZ&&p.getMinBlockZ()<maxZ;}
 public boolean isWithinBounds(double x,double z){return x>minX&&x<maxX&&z>minZ&&z<maxZ;}
 public double getMinX(){return minX;}public double getMaxX(){return maxX;}
 public double getMinZ(){return minZ;}public double getMaxZ(){return maxZ;}
}
""",
"net/minecraft/world/phys/Vec3.java": """package net.minecraft.world.phys;
public final class Vec3 {public final double x,y,z;public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}}
""",
"net/minecraft/server/MinecraftServer.java": """package net.minecraft.server;
public final class MinecraftServer {
 public final Thread owner=Thread.currentThread(); public float mspt=10;
 public boolean isSameThread(){return Thread.currentThread()==owner;}
 public float getAverageTickTime(){return mspt;}
}
""",
"net/minecraft/server/level/ServerLevel.java": """package net.minecraft.server.level;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;
public final class ServerLevel extends Level {
 public final String name;public boolean live=true;public int serverReads;
 public final MinecraftServer server=new MinecraftServer();
 public final ServerChunkCache chunks=new ServerChunkCache(this);
 public final WorldBorder border=new WorldBorder();
 public final java.util.Set<Long> shipyards=new java.util.HashSet<>();
 public ServerLevel(String name){this.name=name;}
 public MinecraftServer getServer(){serverReads++;return server;}
 public ServerChunkCache getChunkSource(){return chunks;}
 public WorldBorder getWorldBorder(){return border;}
}
""",
"net/minecraft/server/level/ServerPlayer.java": """package net.minecraft.server.level;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
public final class ServerPlayer {
 public Level currentLevel;public Object connection=new Object();public boolean removed;
 public double x,z;public Vec3 ship;
 public ServerPlayer(ServerLevel level){currentLevel=level;}
 public Level level(){return currentLevel;}public boolean isRemoved(){return removed;}
 public double getX(){return x;}public double getZ(){return z;}
}
""",
"net/minecraft/server/level/TicketType.java": """package net.minecraft.server.level;
public final class TicketType<T> {
 public final String name;private TicketType(String name){this.name=name;}
 public static <T> TicketType<T> create(String name,java.util.Comparator<T> compare){return new TicketType<>(name);}
}
""",
"net/minecraft/world/level/chunk/ChunkStatus.java": """package net.minecraft.world.level.chunk;
public final class ChunkStatus {public static final ChunkStatus FULL=new ChunkStatus();}
""",
"net/minecraft/world/level/chunk/ChunkAccess.java": """package net.minecraft.world.level.chunk;
public class ChunkAccess {}
""",
"net/minecraft/world/level/chunk/LevelChunk.java": """package net.minecraft.world.level.chunk;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
public final class LevelChunk extends ChunkAccess {
 public final ServerLevel level;public final ChunkPos pos;public boolean light=true;
 public LevelChunk(ServerLevel level,int x,int z){this.level=level;pos=new ChunkPos(x,z);}
 public ServerLevel getLevel(){return level;}public ChunkPos getPos(){return pos;}
 public boolean isLightCorrect(){return light;}
}
""",
"net/minecraft/server/level/ChunkHolder.java": """package net.minecraft.server.level;
public final class ChunkHolder {public interface ChunkLoadingFailure {}}
""",
"net/minecraft/server/level/ServerChunkCache.java": """package net.minecraft.server.level;
import com.mojang.datafixers.util.Either;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.*;
public final class ServerChunkCache {
 public final ServerLevel level;
 public final Map<Long,CompletableFuture<Either<ChunkAccess,ChunkHolder.ChunkLoadingFailure>>> futures=new ConcurrentHashMap<>();
 public final Map<Long,LevelChunk> loaded=new ConcurrentHashMap<>();
 public final Map<Long,ChunkPos> tickets=new LinkedHashMap<>();
 public final AtomicInteger requests=new AtomicInteger();
 public volatile Thread requestThread;public volatile ChunkStatus requestedStatus;public volatile boolean requestedCreate;
 public int added,removed,lastRadius,offThreadTicketCalls,nowProbes;
 public boolean failAdd;
 public ServerChunkCache(ServerLevel level){this.level=level;}
 public <T> void addRegionTicket(TicketType<T> type,ChunkPos pos,int radius,T key){
  if(!level.server.isSameThread())offThreadTicketCalls++;
  if(failAdd)throw new IllegalStateException("controlled ticket failure");
  if(radius!=0)throw new AssertionError("Expected non-ticking FULL ticket radius zero");
  tickets.put((Long)key,pos);lastRadius=radius;added++;
 }
 public <T> void removeRegionTicket(TicketType<T> type,ChunkPos pos,int radius,T key){
  if(!level.server.isSameThread())offThreadTicketCalls++;
  if(tickets.remove((Long)key)!=null)removed++;
 }
 public CompletableFuture<Either<ChunkAccess,ChunkHolder.ChunkLoadingFailure>> getChunkFuture(int x,int z,ChunkStatus status,boolean create){
  requestThread=Thread.currentThread();requestedStatus=status;requestedCreate=create;
  CompletableFuture<Either<ChunkAccess,ChunkHolder.ChunkLoadingFailure>> future=future(x,z);
  requests.incrementAndGet();return future;
 }
 public CompletableFuture<Either<ChunkAccess,ChunkHolder.ChunkLoadingFailure>> future(int x,int z){
  return futures.computeIfAbsent(new ChunkPos(x,z).toLong(),key->new CompletableFuture<>());
 }
 public LevelChunk getChunkNow(int x,int z){
  if(!level.server.isSameThread())throw new AssertionError("loaded-only read off server thread");
  nowProbes++;return loaded.get(new ChunkPos(x,z).toLong());
 }
 public void complete(int x,int z){
  LevelChunk chunk=new LevelChunk(level,x,z);loaded.put(chunk.pos.toLong(),chunk);future(x,z).complete(Either.left(chunk));
 }
 public void fail(int x,int z){future(x,z).completeExceptionally(new IllegalStateException("controlled FULL future failure"));}
}
""",
"net/minecraft/network/chat/Component.java": """package net.minecraft.network.chat;
public final class Component {public final String text;private Component(String s){text=s;}public static Component literal(String s){return new Component(s);}}
""",
"net/minecraft/commands/CommandSourceStack.java": """package net.minecraft.commands;
import net.minecraft.network.chat.Component;
public final class CommandSourceStack {
 public int permission=2;public String last;
 public boolean hasPermission(int level){return permission>=level;}
 public void sendSuccess(java.util.function.Supplier<Component> text,boolean broadcast){last=text.get().text;}
}
""",
"net/minecraft/commands/Commands.java": """package net.minecraft.commands;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
public final class Commands {public static LiteralArgumentBuilder<CommandSourceStack> literal(String name){return LiteralArgumentBuilder.literal(name);}}
""",
"com/yourname/radaraddon/vs2/VS2ReflectionHelper.java": """package com.yourname.radaraddon.vs2;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
public final class VS2ReflectionHelper {
 public static boolean isLiveMinecraftLevel(ServerLevel level){return level!=null&&level.live;}
 public static boolean isShipyardClaimChunk(ServerLevel level,int x,int z){return level.shipyards.contains(new ChunkPos(x,z).toLong());}
}
""",
"com/yourname/radaraddon/vs2/VsPhysics.java": """package com.yourname.radaraddon.vs2;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
public final class VsPhysics {
 public static Object entityShip(ServerPlayer player){return player.ship;}
 public static Vec3 worldPos(Object ship){return (Vec3)ship;}
}
""",
}

REAL_API_PROJECT = {
"com/yourname/radaraddon/vs2/VS2ReflectionHelper.java": """package com.yourname.radaraddon.vs2;
import net.minecraft.server.level.ServerLevel;
public final class VS2ReflectionHelper {
 public static boolean isLiveMinecraftLevel(ServerLevel level){return level!=null;}
 public static boolean isShipyardClaimChunk(ServerLevel level,int x,int z){return false;}
}
""",
"com/yourname/radaraddon/vs2/VsPhysics.java": """package com.yourname.radaraddon.vs2;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
public final class VsPhysics {
 public static Object entityShip(ServerPlayer player){return null;}
 public static Vec3 worldPos(Object ship){return null;}
}
""",
}
