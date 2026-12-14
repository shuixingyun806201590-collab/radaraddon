"""Actual construction code; controlled asynchronous chunk boundary, not live Forge."""
from pathlib import Path
import subprocess,tempfile
ROOT=Path(__file__).resolve().parents[3]; P='com/yourname/radaraddon/'
stubs={
'net/minecraft/world/level/Level.java':'package net.minecraft.world.level; public class Level {public static final Object OVERWORLD=new Object();}',
'net/minecraft/world/level/ChunkPos.java':'package net.minecraft.world.level; public record ChunkPos(int x,int z){public static long asLong(int x,int z){return (x&0xffffffffL)|((long)z<<32);}public static int getX(long p){return (int)p;}public static int getZ(long p){return (int)(p>>32);}}',
'net/minecraft/world/level/chunk/ChunkStatus.java':'package net.minecraft.world.level.chunk;public enum ChunkStatus{FULL}',
'net/minecraft/server/level/TicketType.java':'package net.minecraft.server.level;public class TicketType<T>{public static <T> TicketType<T> create(String n,java.util.Comparator<T> c){return new TicketType<>();}}',
'net/minecraft/server/level/ServerLevel.java':'''package net.minecraft.server.level;
import java.util.*;import java.util.concurrent.*;import net.minecraft.world.level.*;import net.minecraft.world.level.chunk.*;
public class ServerLevel {
 public boolean live=true;public final Server server=new Server();public final Cache cache=new Cache();
 public Server getServer(){return server;}public Object dimension(){return Level.OVERWORLD;}
 public List<Object> players(){return List.of(this);}public Border getWorldBorder(){return new Border();}public Cache getChunkSource(){return cache;}
 public static class Server {public float mspt=10;public int tick;public boolean isSameThread(){return !Thread.currentThread().getName().contains("construction-chunks");}public float getAverageTickTime(){return mspt;}public int getTickCount(){return tick;}}
 public static class Border {public boolean isWithinBounds(ChunkPos p){return Math.abs(p.x())<10000&&Math.abs(p.z())<10000;}}
 public static class Answer {public Optional<Object> left(){return Optional.of(this);}}
 public static class Cache {
 public final Map<Long,CompletableFuture<Answer>> futures=new ConcurrentHashMap<>();public final Set<Long> loaded=ConcurrentHashMap.newKeySet();public final Set<Long> tickets=new HashSet<>();public int peak;public volatile int issued;
 public void addRegionTicket(TicketType<Long> t,ChunkPos p,int radius,long id){if(radius!=0)throw new AssertionError("ticking ticket");tickets.add(id);peak=Math.max(peak,tickets.size());}
 public void removeRegionTicket(TicketType<Long> t,ChunkPos p,int radius,long id){tickets.remove(id);}
 public CompletableFuture<Answer> getChunkFuture(int x,int z,ChunkStatus s,boolean create){if(!Thread.currentThread().getName().contains("construction-chunks"))throw new AssertionError("main thread generation");CompletableFuture<Answer> f=new CompletableFuture<>();futures.put(ChunkPos.asLong(x,z),f);issued++;return f;}
 public Object getChunkNow(int x,int z){return loaded.contains(ChunkPos.asLong(x,z))?this:null;}
 public void finish(){for(var e:futures.entrySet())if(!e.getValue().isDone()){loaded.add(e.getKey());e.getValue().complete(new Answer());}}
 }}''',
'net/minecraft/network/chat/Component.java':'package net.minecraft.network.chat;public class Component{public static Component literal(String s){return new Component();}}',
'net/minecraft/commands/Commands.java':'''package net.minecraft.commands;public class Commands {public static Node literal(String s){return new Node();}public static class Node{public Node requires(java.util.function.Predicate<Source> p){return this;}public Node then(Node n){return this;}public Node executes(java.util.function.ToIntFunction<Context> f){return this;}}public static class Source{public boolean hasPermission(int n){return true;}public void sendSuccess(java.util.function.Supplier<net.minecraft.network.chat.Component> c,boolean b){}}public static class Context{public Source getSource(){return new Source();}}}''',
'net/minecraftforge/event/RegisterCommandsEvent.java':'package net.minecraftforge.event;public class RegisterCommandsEvent{public Dispatcher getDispatcher(){return new Dispatcher();}public static class Dispatcher{public void register(net.minecraft.commands.Commands.Node n){}}}',
'net/minecraftforge/event/TickEvent.java':'package net.minecraftforge.event;public class TickEvent{public enum Phase{START,END}public static class ServerTickEvent{public Phase phase=Phase.END;}}',
'net/minecraftforge/event/level/LevelEvent.java':'package net.minecraftforge.event.level;public class LevelEvent{public static class Unload{private Object l;public Unload(Object l){this.l=l;}public Object getLevel(){return l;}}}',
'net/minecraftforge/event/server/ServerStoppedEvent.java':'package net.minecraftforge.event.server;public class ServerStoppedEvent{}',
'net/minecraftforge/eventbus/api/SubscribeEvent.java':'package net.minecraftforge.eventbus.api;public @interface SubscribeEvent{}',
'net/minecraftforge/fml/common/Mod.java':'package net.minecraftforge.fml.common;public class Mod{public @interface EventBusSubscriber{String modid();}}',
P+'RadarAddonMod.java':'package com.yourname.radaraddon;public class RadarAddonMod{public static final String MOD_ID="radaraddon";public static final Log LOGGER=new Log();public static class Log{public void warn(String s,Object...o){}}}',
P+'vs2/VS2ReflectionHelper.java':'package com.yourname.radaraddon.vs2;import net.minecraft.server.level.ServerLevel;public class VS2ReflectionHelper{public static boolean isLiveMinecraftLevel(ServerLevel l){return l!=null&&l.live;}public static boolean isShipyardClaimChunk(ServerLevel l,int x,int z){return x==999;}}',
P+'campaign/CampaignSavedData.java':'package com.yourname.radaraddon.campaign;import net.minecraft.server.level.ServerLevel;public class CampaignSavedData{public int zoneCount(){return 1;}static final CampaignSavedData INSTANCE=new CampaignSavedData();public boolean enabled=true,initialized=true,paused=false;public static CampaignSavedData get(ServerLevel l){return INSTANCE;}}',
P+'world/FlightFramePressure.java':'package com.yourname.radaraddon.world;public class FlightFramePressure{public static int recent(long n){return 0;}}',
P+'world/FlightWorkPressure.java':'package com.yourname.radaraddon.world;public class FlightWorkPressure{public static boolean active(){return false;}}',
}
files=['campaign/CityDispatch','campaign/MainlandBudget','campaign/CampaignConstruction','campaign/CampaignConstructionBatch','campaign/CampaignConstructionFocus','campaign/CampaignConstructionRequest','campaign/CampaignConstructionBackend','world/FlightVisualBudget','dhground/DhGroundObjectPrepareQueue','dhground/DhGroundObjectPrepareEntry','dhground/DhGroundObjectPrepareKey','dhground/DhGroundObjectPrepareBackend']
if __name__ == "__main__":
    with tempfile.TemporaryDirectory(prefix='construction-checks-') as temp:
     t=Path(temp)
     for name,src in stubs.items():
      f=t/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(src,encoding='utf-8')
     sources=[str(ROOT/'src/main/java'/P/(n+'.java')) for n in files]+[str(f) for f in t.rglob('*.java')]+[str(Path(__file__).with_name('ConstructionChecks.java'))]
     subprocess.run(['javac','-encoding','UTF-8','--release','17','-d',str(t),*sources],check=True)
     subprocess.run(['java','-cp',str(t),'com.yourname.radaraddon.campaign.ConstructionChecks'],check=True)
