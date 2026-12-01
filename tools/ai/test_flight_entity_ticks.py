"""Drive the real client entity handover code against a small host model (no Minecraft process)."""
from pathlib import Path
import subprocess, tempfile, shutil
ROOT=Path(__file__).resolve().parents[2]
P='com/yourname/radaraddon/dhground/client/'
FILES={
'com/yourname/radaraddon/RadarAddonMod.java':'''package com.yourname.radaraddon;public class RadarAddonMod {public static final String MOD_ID="radaraddon";public static final Log LOGGER=new Log();public static class Log {public void error(String s,Exception e){throw new AssertionError(s,e);}}}''',
'com/yourname/radaraddon/vs2/VsPhysics.java':'''package com.yourname.radaraddon.vs2;public class VsPhysics {public static Point viewerPosition(Object p){return new Point();}public static class Point {public double x,z;}}''',
'it/unimi/dsi/fastutil/longs/LongOpenHashSet.java':'''package it.unimi.dsi.fastutil.longs;import java.util.*;public class LongOpenHashSet {final HashSet<Long>s=new HashSet<>();public void clear(){s.clear();}public boolean isEmpty(){return s.isEmpty();}public int size(){return s.size();}public boolean add(long k){return s.add(k);}public boolean contains(long k){return s.contains(k);}public boolean remove(long k){return s.remove(k);}public It iterator(){return new It(s.iterator());}public static class It {final Iterator<Long> i;It(Iterator<Long> i){this.i=i;}public boolean hasNext(){return i.hasNext();}public long nextLong(){return i.next();}public void remove(){i.remove();}}}''',
'net/minecraft/world/level/ChunkPos.java':'''package net.minecraft.world.level;public class ChunkPos {public final int x,z;public ChunkPos(int x,int z){this.x=x;this.z=z;}public ChunkPos(long k){this((int)k,(int)(k>>>32));}public long toLong(){return (x&0xffffffffL)|((z&0xffffffffL)<<32);}}''',
'net/minecraft/world/entity/Entity.java':'''package net.minecraft.world.entity;import net.minecraft.world.level.ChunkPos;public class Entity {public ChunkPos p;public Entity(int x,int z){p=new ChunkPos(x,z);}public boolean isRemoved(){return false;}public ChunkPos chunkPosition(){return p;}}''',
'net/minecraft/world/level/entity/TransientEntitySectionManager.java':'''package net.minecraft.world.level.entity;import net.minecraft.world.level.ChunkPos;import java.util.*;public class TransientEntitySectionManager<T>{public final Set<Long> active=new HashSet<>();public int starts,stops;public void startTicking(ChunkPos p){starts++;active.add(p.toLong());}public void stopTicking(ChunkPos p){stops++;active.remove(p.toLong());}}''',
'net/minecraft/server/level/ChunkMap.java':'''package net.minecraft.server.level;public class ChunkMap{public static boolean isChunkInRange(int x,int z,int cx,int cz,int r){return Math.max(Math.abs(x-cx),Math.abs(z-cz))<=r;}}''',
'net/minecraft/client/multiplayer/ClientLevel.java':'''package net.minecraft.client.multiplayer;import java.util.*;import net.minecraft.world.entity.Entity;import net.minecraft.world.level.ChunkPos;import net.minecraft.world.level.entity.TransientEntitySectionManager;public class ClientLevel {public final TransientEntitySectionManager<Entity> entityStorage=new TransientEntitySectionManager<>();public final Set<Long> loaded=new HashSet<>();public final List<Entity> actors=new ArrayList<>();public ClientLevel getChunkSource(){return this;}public Object getChunkNow(int x,int z){return loaded.contains(new ChunkPos(x,z).toLong())?this:null;}public Iterable<Entity> entitiesForRendering(){return actors;}}''',
'net/minecraft/client/Minecraft.java':'''package net.minecraft.client;import net.minecraft.client.multiplayer.ClientLevel;public class Minecraft{public static final Minecraft INSTANCE=new Minecraft();public ClientLevel level;public Object player=new Object();public static Minecraft getInstance(){return INSTANCE;}}''',
'net/minecraftforge/api/distmarker/Dist.java':'package net.minecraftforge.api.distmarker;public enum Dist {CLIENT,DEDICATED_SERVER}',
'net/minecraftforge/event/TickEvent.java':'''package net.minecraftforge.event;public class TickEvent{public enum Phase{START,END}public static class ClientTickEvent{public Phase phase=Phase.START;}}''',
'net/minecraftforge/event/level/ChunkEvent.java':'''package net.minecraftforge.event.level;import net.minecraft.world.level.ChunkPos;public class ChunkEvent{public static class Unload{final Object level;final Chunk chunk;public Unload(Object l,ChunkPos p){level=l;chunk=new Chunk(p);}public Object getLevel(){return level;}public Chunk getChunk(){return chunk;}}public record Chunk(ChunkPos getPos){}}''',
'net/minecraftforge/eventbus/api/SubscribeEvent.java':'package net.minecraftforge.eventbus.api;public @interface SubscribeEvent {}',
'net/minecraftforge/fml/common/Mod.java':'''package net.minecraftforge.fml.common;import net.minecraftforge.api.distmarker.Dist;public class Mod{public @interface EventBusSubscriber{String modid();Dist value();}}''',
P+'DhGroundFlightRadius.java':'''package com.yourname.radaraddon.dhground.client;public class DhGroundFlightRadius{static boolean on=true;static boolean active(){return on;}static int original(){return 13;}}''',
P+'EntityTickProbe.java':'''package com.yourname.radaraddon.dhground.client;
import net.minecraft.client.Minecraft;import net.minecraft.client.multiplayer.ClientLevel;import net.minecraft.world.entity.Entity;import net.minecraft.world.level.ChunkPos;import net.minecraftforge.event.TickEvent;import net.minecraftforge.event.level.ChunkEvent;
public class EntityTickProbe {
static int checks;static void ok(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
static void tick(){DhGroundFlightEntities.tick(new TickEvent.ClientTickEvent());}
public static void main(String[]args){
var mc=Minecraft.getInstance();var w=new ClientLevel();mc.level=w;
var near=new Entity(5,0);var far=new Entity(9,0);var beyond=new Entity(25,0);var yard=new Entity(-28000000,12000000);
w.actors.add(near);w.actors.add(far);w.actors.add(beyond);w.actors.add(yard);w.loaded.add(near.p.toLong());
tick();ok(w.entityStorage.active.contains(far.p.toLong()),"tracked outer entity keeps ticking without terrain");
ok(w.entityStorage.starts==1&&DhGroundFlightEntities.keptChunks()==1,"no shipyard, beyond-range or loaded-terrain override");
for(int i=0;i<100;i++)tick();ok(w.entityStorage.starts==1,"steady ticks do not re-run stream callbacks");
w.loaded.remove(near.p.toLong());DhGroundFlightEntities.unloaded(new ChunkEvent.Unload(w,near.p));w.entityStorage.stopTicking(near.p);tick();
ok(w.entityStorage.active.contains(near.p.toLong()),"terrain unload does not freeze tracked entity");
w.loaded.add(far.p.toLong());w.entityStorage.startTicking(far.p);int stopBefore=w.entityStorage.stops;tick();
ok(w.entityStorage.stops==stopBefore&&w.entityStorage.active.contains(far.p.toLong()),"native arrival owns ticking after handover");
var old=near.p;near.p=new ChunkPos(6,0);tick();ok(!w.entityStorage.active.contains(old.toLong())&&w.entityStorage.active.contains(near.p.toLong()),"moving entity leaves no forced-chunk leak");
DhGroundFlightRadius.on=false;tick();ok(DhGroundFlightEntities.keptChunks()==0&&!w.entityStorage.active.contains(near.p.toLong()),"off restores native state");
ok(w.entityStorage.active.contains(far.p.toLong()),"off never stops a native loaded chunk");
var next=new ClientLevel();mc.level=next;next.actors.add(new Entity(9,0));DhGroundFlightRadius.on=true;tick();
ok(next.entityStorage.starts==1&&DhGroundFlightEntities.keptChunks()==1,"world change starts a fresh ownership set");
mc.level=null;DhGroundFlightRadius.on=false;tick();ok(DhGroundFlightEntities.keptChunks()==0,"disconnect clears ownership");
System.out.println("PASS "+checks+" client entity-tick handover scenarios");
}}'''
}
FILES[P+'DhGroundFlightEntities.java']=(ROOT/'src/main/java'/P/'DhGroundFlightEntities.java').read_text(encoding='utf8')
with tempfile.TemporaryDirectory(prefix='flight-entity-ticks-') as t:
    t=Path(t)
    for name,s in FILES.items():
        f=t/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(s,encoding='utf8')
    subprocess.run([shutil.which('javac'),'-encoding','UTF-8','-d',str(t/'out'),*[str(t/n) for n in FILES]],check=True)
    subprocess.run([shutil.which('java'),'-cp',str(t/'out'),'com.yourname.radaraddon.dhground.client.EntityTickProbe'],check=True)
