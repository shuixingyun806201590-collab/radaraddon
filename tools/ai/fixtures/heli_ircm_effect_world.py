"""Execute the production IRCM world scanner against instrumented Java worlds.

The fake world provides stored blocks and rigid VS poses only. Chunk loading,
block-entity creation, and any live-world access from a preview level throw;
those boundary failures cannot be hidden behind a source-text assertion.
"""
from pathlib import Path
import re
import subprocess
import tempfile


STUBS = {
'javax/annotation/Nullable.java': 'package javax.annotation; public @interface Nullable {}',
'org/jetbrains/annotations/Nullable.java': 'package org.jetbrains.annotations; public @interface Nullable {}',
'net/minecraft/core/BlockPos.java': '''package net.minecraft.core;
public class BlockPos {
 public static final BlockPos ZERO=new BlockPos(0,0,0); protected int x,y,z;
 public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
 public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}
 public BlockPos immutable(){return new BlockPos(x,y,z);}public BlockPos offset(int a,int b,int c){return new BlockPos(x+a,y+b,z+c);}
 public long asLong(){return ((long)x&0x3ffffffL)<<38|((long)z&0x3ffffffL)<<12|((long)y&0xfffL);}
 public static BlockPos of(long v){return new BlockPos((int)(v>>38),(int)(v<<52>>52),(int)(v<<26>>38));}
 public static BlockPos containing(double x,double y,double z){return new BlockPos((int)Math.floor(x),(int)Math.floor(y),(int)Math.floor(z));}
 public static BlockPos containing(net.minecraft.world.phys.Vec3 v){return containing(v.x,v.y,v.z);}
 public boolean equals(Object o){return o instanceof BlockPos p&&p.x==x&&p.y==y&&p.z==z;}public int hashCode(){return java.util.Objects.hash(x,y,z);}
 public String toString(){return x+","+y+","+z;}
 public static class MutableBlockPos extends BlockPos {public MutableBlockPos(){super(0,0,0);}public MutableBlockPos set(int a,int b,int c){x=a;y=b;z=c;return this;}}
}''',
'net/minecraft/core/Direction.java': '''package net.minecraft.core;
public enum Direction {DOWN(0,-1,0,0),UP(0,1,0,0),NORTH(0,0,-1,180),SOUTH(0,0,1,0),WEST(-1,0,0,90),EAST(1,0,0,270);
 private final int x,y,z,yaw;Direction(int a,int b,int c,int d){x=a;y=b;z=c;yaw=d;}
 public int getStepX(){return x;}public int getStepY(){return y;}public int getStepZ(){return z;}public float toYRot(){return yaw;}
 public BlockPos getNormal(){return new BlockPos(x,y,z);}public Direction getOpposite(){return switch(this){case NORTH->SOUTH;case SOUTH->NORTH;case EAST->WEST;case WEST->EAST;case UP->DOWN;case DOWN->UP;};}
 public enum Axis {X,Y,Z;}public Axis getAxis(){return x!=0?Axis.X:y!=0?Axis.Y:Axis.Z;}
}''',
'net/minecraft/resources/ResourceLocation.java': '''package net.minecraft.resources;
public record ResourceLocation(String text){public ResourceLocation(String namespace,String path){this(namespace+":"+path);}public String toString(){return text;}}''',
'net/minecraft/resources/ResourceKey.java': '''package net.minecraft.resources;
public record ResourceKey<T>(ResourceLocation location){}''',
'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
public class Vec3 {
 public static final Vec3 ZERO=new Vec3(0,0,0);public final double x,y,z;
 public Vec3(double a,double b,double c){x=a;y=b;z=c;}
 public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}public Vec3 add(Vec3 b){return add(b.x,b.y,b.z);}
 public Vec3 subtract(Vec3 b){return new Vec3(x-b.x,y-b.y,z-b.z);}public Vec3 scale(double k){return new Vec3(x*k,y*k,z*k);}
 public double dot(Vec3 b){return x*b.x+y*b.y+z*b.z;}public Vec3 cross(Vec3 b){return new Vec3(y*b.z-z*b.y,z*b.x-x*b.z,x*b.y-y*b.x);}
 public double lengthSqr(){return dot(this);}public double length(){return Math.sqrt(lengthSqr());}public Vec3 normalize(){double n=length();return n<1e-12?ZERO:scale(1/n);}
 public double distanceToSqr(Vec3 b){return subtract(b).lengthSqr();}public double distanceTo(Vec3 b){return Math.sqrt(distanceToSqr(b));}
 public Vec3 yRot(float a){return new Vec3(x*Math.cos(a)+z*Math.sin(a),y,z*Math.cos(a)-x*Math.sin(a));}
 public Vec3 xRot(float a){return new Vec3(x,y*Math.cos(a)+z*Math.sin(a),z*Math.cos(a)-y*Math.sin(a));}
 public static Vec3 atCenterOf(net.minecraft.core.BlockPos p){return new Vec3(p.getX()+.5,p.getY()+.5,p.getZ()+.5);}
 public static Vec3 atLowerCornerOf(net.minecraft.core.BlockPos p){return new Vec3(p.getX(),p.getY(),p.getZ());}
 public String toString(){return "("+x+","+y+","+z+")";}
}''',
'net/minecraft/world/phys/AABB.java': '''package net.minecraft.world.phys;
public class AABB {
 public final double minX,minY,minZ,maxX,maxY,maxZ;
 public AABB(double a,double b,double c,double d,double e,double f){minX=a;minY=b;minZ=c;maxX=d;maxY=e;maxZ=f;}
 public AABB(net.minecraft.core.BlockPos p){this(p.getX(),p.getY(),p.getZ(),p.getX()+1,p.getY()+1,p.getZ()+1);}
 public Vec3 getCenter(){return new Vec3((minX+maxX)/2,(minY+maxY)/2,(minZ+maxZ)/2);}
 public boolean contains(double x,double y,double z){return x>=minX&&x<maxX&&y>=minY&&y<maxY&&z>=minZ&&z<maxZ;}
 public boolean contains(Vec3 p){return contains(p.x,p.y,p.z);}public AABB inflate(double a){return new AABB(minX-a,minY-a,minZ-a,maxX+a,maxY+a,maxZ+a);}
}''',
'net/minecraft/world/level/ChunkPos.java': '''package net.minecraft.world.level;
public class ChunkPos {public final int x,z;public ChunkPos(int a,int b){x=a;z=b;}public int getMinBlockX(){return x<<4;}public int getMinBlockZ(){return z<<4;}public static long asLong(int x,int z){return ((long)x&0xffffffffL)|((long)z<<32);}}''',
'net/minecraft/world/level/block/Block.java': '''package net.minecraft.world.level.block;
public class Block {public final String id;public Block(String id){this.id=id;}public net.minecraft.world.level.block.state.BlockState defaultBlockState(){return new net.minecraft.world.level.block.state.BlockState(this,net.minecraft.core.Direction.NORTH);}}''',
'net/minecraft/world/level/block/Blocks.java': '''package net.minecraft.world.level.block;
public class Blocks {public static final Block AIR=new Block("air"),STONE=new Block("stone");}''',
'net/minecraft/world/level/block/HorizontalDirectionalBlock.java': '''package net.minecraft.world.level.block; public class HorizontalDirectionalBlock {public static final Object FACING=new Object();}''',
'net/minecraft/world/level/block/state/BlockState.java': '''package net.minecraft.world.level.block.state;
public class BlockState {private final net.minecraft.world.level.block.Block block;private final net.minecraft.core.Direction facing;
 public Shape getCollisionShape(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){throw new AssertionError("unexpected collision query");}
 public static class Shape {public boolean isEmpty(){return true;}}
 public BlockState(net.minecraft.world.level.block.Block b,net.minecraft.core.Direction f){block=b;facing=f;}
 public net.minecraft.world.level.block.Block getBlock(){return block;}public boolean isAir(){return block==net.minecraft.world.level.block.Blocks.AIR;}
 public boolean is(net.minecraft.world.level.block.Block b){return block==b;}public boolean hasProperty(Object p){return true;}
 public net.minecraft.core.Direction getValue(Object p){return facing;}public BlockState setValue(Object p,net.minecraft.core.Direction f){return new BlockState(block,f);}
}''',
'net/minecraft/world/level/block/entity/BlockEntity.java': '''package net.minecraft.world.level.block.entity; public class BlockEntity {}''',
'net/minecraft/world/level/chunk/ChunkAccess.java': '''package net.minecraft.world.level.chunk; public class ChunkAccess {}''',
'net/minecraft/world/level/chunk/LevelChunkSection.java': '''package net.minecraft.world.level.chunk;
import java.util.*;import java.util.function.Predicate;import net.minecraft.world.level.block.state.BlockState;
public class LevelChunkSection {
 public final Map<Integer,BlockState> blocks=new HashMap<>();public int paletteReads,stateReads;public boolean forbidScan;
 public boolean hasOnlyAir(){return blocks.values().stream().allMatch(BlockState::isAir);}
 public boolean maybeHas(Predicate<BlockState> p){paletteReads++;return blocks.values().stream().anyMatch(p);}
 public LevelChunkSection getStates(){return this;}
 public BlockState getBlockState(int x,int y,int z){stateReads++;if(forbidScan)throw new AssertionError("irrelevant section was scanned");return blocks.getOrDefault((y<<8)|(z<<4)|x,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());}
 public void put(int x,int y,int z,BlockState s){blocks.put((y<<8)|(z<<4)|x,s);}
}''',
'net/minecraft/world/level/chunk/LevelChunk.java': '''package net.minecraft.world.level.chunk;
import net.minecraft.core.BlockPos;import net.minecraft.world.level.ChunkPos;import net.minecraft.world.level.block.state.BlockState;
public class LevelChunk extends ChunkAccess {
 public final net.minecraft.world.level.Level level;public final int cx,cz;public final java.util.Map<Integer,LevelChunkSection> sections=new java.util.HashMap<>();
 public LevelChunk(net.minecraft.world.level.Level l,int x,int z){level=l;cx=x;cz=z;}
 public ChunkPos getPos(){level.touch("chunk position");return new ChunkPos(cx,cz);}public int getMinSection(){level.touch("min section");return level.minSection;}public int getMaxSection(){return level.maxSection;}
 public int getSectionIndexFromSectionY(int y){return y-level.minSection;}public int getSectionIndex(int y){return (y>>4)-level.minSection;}
 public LevelChunkSection getSection(int index){level.touch("section");return sections.get(index+level.minSection);}
 public LevelChunkSection[] getSections(){LevelChunkSection[] a=new LevelChunkSection[level.maxSection-level.minSection];for(int y=level.minSection;y<level.maxSection;y++)a[y-level.minSection]=sections.get(y);return a;}
 public BlockState getBlockState(BlockPos p){level.touch("chunk block state");level.directReads++;LevelChunkSection s=sections.get(p.getY()>>4);return s==null?net.minecraft.world.level.block.Blocks.AIR.defaultBlockState():s.getBlockState(p.getX()&15,p.getY()&15,p.getZ()&15);}
 public void put(BlockPos p,BlockState s){sections.computeIfAbsent(p.getY()>>4,k->new LevelChunkSection()).put(p.getX()&15,p.getY()&15,p.getZ()&15,s);}
 public java.util.Map<BlockPos,net.minecraft.world.level.block.entity.BlockEntity> getBlockEntities(){level.touch("existing BE map");return java.util.Map.of();}
 public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(BlockPos p){throw new AssertionError("block entity creation forbidden");}
}''',
'net/minecraft/server/level/ServerChunkCache.java': '''package net.minecraft.server.level;
import net.minecraft.world.level.chunk.*;
public class ServerChunkCache {
 public final net.minecraft.world.level.Level level;public ServerChunkCache(net.minecraft.world.level.Level l){level=l;}
 public LevelChunk getChunkNow(int x,int z){level.touch("getChunkNow");if(++level.chunkReads>level.chunkReadLimit)throw new AssertionError("empty-chunk rectangle scan exceeded loaded-only budget");return level.chunks.get(net.minecraft.world.level.ChunkPos.asLong(x,z));}
 public LevelChunk getChunk(int x,int z){throw new AssertionError("chunk loading forbidden");}
}''',
'net/minecraft/world/level/Level.java': '''package net.minecraft.world.level;
import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.resources.*;import net.minecraft.world.level.chunk.*;import net.minecraft.world.level.block.state.BlockState;
public class Level {
 public final boolean live;public boolean isClientSide;public final String dim;public long time;public int minSection=-4,maxSection=8,chunkReads,directReads,worldReads,vsReads,enumerations,chunkReadLimit=Integer.MAX_VALUE;public boolean scanAvailable=true;
 public final Map<Long,LevelChunk> chunks=new HashMap<>();public final Map<Long,Object> ships=new HashMap<>();public final Map<BlockPos,Object> owners=new HashMap<>();
 private final net.minecraft.server.level.ServerChunkCache cache=new net.minecraft.server.level.ServerChunkCache(this);
 public Level(String dimension,boolean live){dim=dimension;this.live=live;}
 public void touch(String what){if(!live)throw new AssertionError("FakeLevel accessed before live guard: "+what);worldReads++;}
 public ResourceKey<Level> dimension(){touch("dimension");return new ResourceKey<>(new ResourceLocation(dim));}
 public String getDimensionId(){touch("dimension ID");return dim;}public long getGameTime(){touch("clock");return time;}
 public net.minecraft.server.level.ServerChunkCache getChunkSource(){touch("chunk source");return cache;}
 public LevelChunk getChunk(int x,int z){throw new AssertionError("Level#getChunk loads chunks");}
 public BlockState getBlockState(BlockPos p){throw new AssertionError("Level#getBlockState can load chunks");}
 public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(BlockPos p){throw new AssertionError("Level#getBlockEntity creates block entities");}
 public boolean isOutsideBuildHeight(BlockPos p){touch("height");return p.getY()<(minSection<<4)||p.getY()>=(maxSection<<4);}
 public int getMinBuildHeight(){touch("min height");return minSection<<4;}public int getMaxBuildHeight(){touch("max height");return maxSection<<4;}
 public int getMinSection(){return minSection;}public int getMaxSection(){return maxSection;}public int getSectionYFromSectionIndex(int i){return minSection+i;}
 public boolean hasChunkAt(BlockPos p){touch("hasChunkAt");return chunks.containsKey(ChunkPos.asLong(p.getX()>>4,p.getZ()>>4));}
 public LevelChunk addChunk(int x,int z){LevelChunk c=new LevelChunk(this,x,z);chunks.put(ChunkPos.asLong(x,z),c);return c;}
 public void put(BlockPos p,BlockState s,Object ship){LevelChunk c=chunks.computeIfAbsent(ChunkPos.asLong(p.getX()>>4,p.getZ()>>4),k->new LevelChunk(this,p.getX()>>4,p.getZ()>>4));c.put(p,s);owners.put(p.immutable(),ship);}
}''',
'net/minecraft/server/level/ServerLevel.java': '''package net.minecraft.server.level;
public class ServerLevel extends net.minecraft.world.level.Level {public ServerLevel(String d,boolean live){super(d,live);}
 public boolean isLoaded(net.minecraft.core.BlockPos p){return false;}
 public static class RandomSource {public double triangle(double a,double b){return a;}public double nextGaussian(){return 0;}}
 public RandomSource random=new RandomSource();
 public static class Player {public double distanceToSqr(double x,double y,double z){return 0;}}
 public java.util.List<Player> players(){return java.util.List.of();}
 public void sendParticles(Object... args){throw new AssertionError("unexpected particles");}}''',
'com/yourname/radaraddon/heliircm/HeliIrcmMountBlock.java': '''package com.yourname.radaraddon.heliircm; public class HeliIrcmMountBlock {public static final Object FACING=new Object();}''',
'com/yourname/radaraddon/heliircm/HeliIrcmRegistry.java': '''package com.yourname.radaraddon.heliircm;
public class HeliIrcmRegistry {public record Entry(net.minecraft.world.level.block.Block get){}
 public static final Entry POD=new Entry(new net.minecraft.world.level.block.Block("pod")),WINGTIP_LEFT=new Entry(new net.minecraft.world.level.block.Block("left")),WINGTIP_RIGHT=new Entry(new net.minecraft.world.level.block.Block("right"));}''',
'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java': '''package com.yourname.radaraddon.vs2;
public class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(net.minecraft.world.level.Level l){return l!=null&&l.live;}}''',
'com/yourname/radaraddon/vs2/LoadedChunkScan.java': '''package com.yourname.radaraddon.vs2;
public class LoadedChunkScan {public static boolean forEachLoadedChunk(net.minecraft.server.level.ServerLevel level,java.util.function.Consumer<net.minecraft.world.level.chunk.LevelChunk> consumer){
 level.touch("loaded chunk index");level.enumerations++;if(!level.scanAvailable)return false;
 for(var key:new java.util.ArrayList<>(level.chunks.keySet())){var chunk=level.getChunkSource().getChunkNow((int)(long)key,(int)(key>>32));if(chunk!=null)consumer.accept(chunk);}return true;}}
''',
'com/yourname/radaraddon/vs2/VsPhysics.java': '''package com.yourname.radaraddon.vs2;
import net.minecraft.world.level.Level;import net.minecraft.core.BlockPos;import net.minecraft.world.phys.*;
public class VsPhysics {
 public static class Ship {public final long id;public String dimension;public boolean loaded=true,transformFails,worldFails,localFails,nonFinite;public Level yard;public double scale=1;public AABB box;public Vec3 translation=Vec3.ZERO,anchor=Vec3.ZERO,velocity=Vec3.ZERO;public boolean sampleCenter;public double[][] rotation={{1,0,0},{0,1,0},{0,0,1}};public int pointCalls,directionCalls,localCalls;
  public Ship(long id,String dimension,AABB box){this.id=id;this.dimension=dimension;this.box=box;}
  public Vec3 rotate(Vec3 p){return new Vec3(rotation[0][0]*p.x+rotation[0][1]*p.y+rotation[0][2]*p.z,rotation[1][0]*p.x+rotation[1][1]*p.y+rotation[1][2]*p.z,rotation[2][0]*p.x+rotation[2][1]*p.y+rotation[2][2]*p.z);}
 }
 private static void read(Level l,String what){l.touch("VS "+what);l.vsReads++;}
 public static boolean isLiveLevel(Level l){return l!=null&&l.live;}
 public static Object loadedShipById(Level l,long id){read(l,"loaded ship");Object o=l.ships.get(id);return o instanceof Ship s&&s.loaded&&s.dimension.equals(l.dim)?s:null;}
 public static Object shipById(Level l,long id){throw new AssertionError("unloaded ship lookup forbidden");}
 public static Object shipAt(Level l,BlockPos p){read(l,"owner");return l.owners.get(p);}
 public static long shipId(Object o){return o instanceof Ship s?s.id:0;}
 public static boolean isShipInDimension(Level l,Object o){read(l,"ship dimension");return o instanceof Ship s&&s.dimension.equals(l.dim);}
 public static String levelDimension(Level l){read(l,"level dimension");return l.dim;}
 public static AABB localBounds(Object o){return o instanceof Ship s?s.box:null;}
 public static Vec3 linearVelocity(Object o){return ((Ship)o).velocity;}
 public static Vec3 worldPos(Object o){if(((Ship)o).sampleCenter)return ((Ship)o).translation;throw new AssertionError("fallback to ship center forbidden");}
 public static Level shipLevel(Level l,Object ship){return ship instanceof Ship s&&s.yard!=null?s.yard:l;}
 public static Vec3 pointToWorld(Object o,Vec3 p,boolean render){Ship s=(Ship)o;s.pointCalls++;if(render)throw new AssertionError("render pose used on server");return s.transformFails||s.worldFails?null:s.nonFinite?new Vec3(Double.NaN,0,0):s.rotate(p.subtract(s.anchor)).scale(s.scale).add(s.translation);}
 public static Vec3 pointToLocal(Object o,Vec3 p,boolean render){Ship s=(Ship)o;s.localCalls++;if(render)throw new AssertionError("render inverse used on server");if(s.transformFails||s.localFails)return null;Vec3 v=p.subtract(s.translation).scale(1/s.scale);return new Vec3(s.rotation[0][0]*v.x+s.rotation[1][0]*v.y+s.rotation[2][0]*v.z,s.rotation[0][1]*v.x+s.rotation[1][1]*v.y+s.rotation[2][1]*v.z,s.rotation[0][2]*v.x+s.rotation[1][2]*v.y+s.rotation[2][2]*v.z).add(s.anchor);}
 public static Vec3 directionToWorld(Object o,Vec3 p,boolean render){Ship s=(Ship)o;s.directionCalls++;if(render)throw new AssertionError("render direction used on server");return s.transformFails?null:s.rotate(p);}
}
''',
'net/minecraft/core/particles/SimpleParticleType.java': 'package net.minecraft.core.particles;public class SimpleParticleType {}',
'net/minecraft/core/particles/ParticleTypes.java': 'package net.minecraft.core.particles;public class ParticleTypes {public static SimpleParticleType FLAME;}',
'com/yourname/radaraddon/bread/init/MianbaosModernwarfareModParticleTypes.java': '''package com.yourname.radaraddon.bread.init;
public class MianbaosModernwarfareModParticleTypes {
 public static MianbaosModernwarfareModParticleTypes COUNTERMEASURE_TRAIL,COUNTERMEASURETRAIL_1,NEWSMOKE_5;
 public net.minecraft.core.particles.SimpleParticleType get(){throw new AssertionError("unexpected particles");}
}''',
'com/yourname/radaraddon/guidance/aam/CountermeasureCloud.java': '''package com.yourname.radaraddon.guidance.aam;
public class CountermeasureCloud {public static final String TYPE_BOTH="BOTH",TYPE_FLARE="FLARE";
 public static boolean matchesType(String have,String want){return want==null||want.equals(have)||TYPE_BOTH.equals(have);}}''',
'net/minecraftforge/event/TickEvent.java': '''package net.minecraftforge.event;
public class TickEvent {public enum Phase {START,END} public static class LevelTickEvent {
 public Phase phase=Phase.END;public net.minecraft.world.level.Level level;
 public LevelTickEvent(net.minecraft.world.level.Level level){this.level=level;}}}''',
'net/minecraftforge/event/entity/EntityLeaveLevelEvent.java': '''package net.minecraftforge.event.entity;
public record EntityLeaveLevelEvent(Object getLevel,net.minecraft.world.entity.Entity getEntity){}''',
'net/minecraft/world/entity/Entity.java': '''package net.minecraft.world.entity;
public record Entity(java.util.UUID getUUID,boolean managed){}''',
'com/yourname/radaraddon/munition/runtime/MunitionRuntime.java': '''package com.yourname.radaraddon.munition.runtime;
public class MunitionRuntime {public static boolean managed(net.minecraft.world.entity.Entity entity){return entity.managed();}}''',
'net/minecraftforge/eventbus/api/SubscribeEvent.java': '''package net.minecraftforge.eventbus.api; public @interface SubscribeEvent {}''',
'net/minecraftforge/fml/common/Mod.java': '''package net.minecraftforge.fml.common; public @interface Mod {public @interface EventBusSubscriber {String modid();}}''',
'net/minecraftforge/event/level/ChunkEvent.java': '''package net.minecraftforge.event.level;
public class ChunkEvent {private final Object level;public ChunkEvent(Object l){level=l;}public Object getLevel(){return level;}public static class Load extends ChunkEvent {public Load(Object l){super(l);}}public static class Unload extends ChunkEvent {public Unload(Object l){super(l);}}}''',
'net/minecraftforge/event/level/LevelEvent.java': '''package net.minecraftforge.event.level;
public class LevelEvent {private final Object level;public LevelEvent(Object l){level=l;}public Object getLevel(){return level;}public static class Unload extends LevelEvent {public Unload(Object l){super(l);}}}''',
'net/minecraftforge/event/server/ServerStoppedEvent.java': '''package net.minecraftforge.event.server; public class ServerStoppedEvent {}''',
}


def _process(command, workdir):
    return subprocess.run([str(value) for value in command], cwd=workdir, capture_output=True, text=True, encoding='utf-8', timeout=30)


HARNESS = r'''package com.yourname.radaraddon.heliircm;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.phys.*;
import com.yourname.radaraddon.vs2.VsPhysics.Ship;
import net.minecraftforge.event.level.*;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraft.world.entity.Entity;
import com.yourname.radaraddon.guidance.aam.*;

public final class HeliIrcmWorldHarness {
 private static int checks;
 private static final UUID MISSILE=new UUID(0,2);
 private static final Direction[] FACINGS={Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};
 private static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);checks++;}
 private static boolean equal(Vec3 a,Vec3 b){return a!=null&&b!=null&&a.distanceToSqr(b)<1e-18;}
 private static Vec3 world(Ship s,Vec3 local){return s.rotate(local.subtract(s.anchor)).scale(s.scale).add(s.translation);}
 private static Vec3 center(BlockPos p,int kind,Direction facing){
  if(kind==0)return new Vec3(p.getX()+.5+facing.getStepX()*.52,p.getY()+.205,p.getZ()+.5+facing.getStepZ()*.52);
  int side=kind==1?-1:1;
  return new Vec3(p.getX()+.5-side*facing.getStepZ()*.34,p.getY()+.5,p.getZ()+.5+side*facing.getStepX()*.34);
 }
 private static Block block(int kind){return kind==0?HeliIrcmRegistry.POD.get():kind==1?HeliIrcmRegistry.WINGTIP_LEFT.get():HeliIrcmRegistry.WINGTIP_RIGHT.get();}
 private static final class Scene {
  final ServerLevel level;final Ship ship;final BlockPos pos;final int kind;final Direction facing;
  Scene(String dim,long id,BlockPos p,int kind,Direction facing,boolean mount){
   level=new ServerLevel(dim,true);pos=p;this.kind=kind;this.facing=facing;
   ship=new Ship(id,dim,new AABB(p.getX(),p.getY(),p.getZ(),p.getX(),p.getY(),p.getZ()));level.ships.put(id,ship);
   if(mount)level.put(p,block(kind).defaultBlockState().setValue(HeliIrcmMountBlock.FACING,facing),ship);
  }
  Vec3 origin(){return center(pos,kind,facing);}
  Vec3 aim(){return world(ship,origin()).add(31,17,23);}
  Vec3 query(Vec3 local){return HeliIrcmService.offsetAim(level,ship.id,MISSILE,world(ship,local),aim());}
  void expect(Vec3 local,boolean active,String message){Vec3 original=aim();Vec3 result=HeliIrcmService.offsetAim(level,ship.id,MISSILE,world(ship,local),original);check(active?!equal(result,original):equal(result,original),message);}
  void add(){level.put(pos,block(kind).defaultBlockState().setValue(HeliIrcmMountBlock.FACING,facing),ship);}
 }
 private static Scene scene(int kind){return new Scene("test:overworld",7,new BlockPos(1,1,1),kind,Direction.NORTH,true);}
 private static void guards(){
  HeliIrcmService.clearAll();Vec3 aim=new Vec3(0,0,20),missile=new Vec3(0,-20,0);
  check(equal(HeliIrcmService.offsetAim(null,7,MISSILE,missile,aim),aim),"null level unchanged");
  ServerLevel fake=new ServerLevel("test:fake",false);
  check(equal(HeliIrcmService.offsetAim(fake,7,MISSILE,missile,aim),aim),"FakeLevel unchanged before any world access");
  check(fake.worldReads==0&&fake.vsReads==0&&fake.chunkReads==0,"FakeLevel does not query clock, dimension, VS, or chunks");
  ServerLevel live=new ServerLevel("test:valid",true);
  check(equal(HeliIrcmService.offsetAim(live,0,MISSILE,missile,aim),aim),"invalid ship ID unchanged");
  check(equal(HeliIrcmService.offsetAim(live,7,null,missile,aim),aim),"null missile UUID unchanged");
  check(equal(HeliIrcmService.offsetAim(live,7,MISSILE,new Vec3(Double.NaN,0,0),aim),aim),"nonfinite missile position unchanged");
  Scene s=scene(0);s.ship.yard=new ServerLevel("test:preview_yard",false);
  s.expect(s.origin().add(0,-20,0),false,"preview shipyard rejected before scanning");
  check(s.ship.yard.worldReads==0,"preview shipyard not read");
 }
 private static void loadedAndPalette(){
  HeliIrcmService.clearAll();Scene s=scene(0);s.ship.box=new AABB(0,0,0,47,31,31);
  LevelChunk chunk=s.level.chunks.get(ChunkPos.asLong(0,0));
  LevelChunkSection irrelevant=new LevelChunkSection();irrelevant.put(1,1,1,Blocks.STONE.defaultBlockState());irrelevant.forbidScan=true;chunk.sections.put(1,irrelevant);
  int chunks=s.level.chunks.size();s.expect(s.origin().add(0,-20,0),true,"loaded palette finds pod without a block entity");
  check(s.level.chunks.size()==chunks,"unloaded chunks are never created");
  check(irrelevant.paletteReads>0&&irrelevant.stateReads==0,"irrelevant section rejected by palette before voxel scan");
  LevelChunkSection active=chunk.sections.get(0);int palettes=active.paletteReads,enumerations=s.level.enumerations;
  s.expect(s.origin().add(0,-25,0),true,"same-tick cached lookup still works");
  check(active.paletteReads==palettes&&s.level.enumerations==enumerations,"one loaded-section enumeration per ship per tick");
  s.level.time++;s.expect(s.origin().add(0,-25,0),true,"next tick refreshes positions");
  check(active.paletteReads>palettes,"cache positions expire each tick");
  HeliIrcmService.clearAll();Scene huge=scene(0);huge.ship.box=new AABB(-20000000,-64,-20000000,20000000,127,20000000);huge.level.chunkReadLimit=8;
  huge.expect(huge.origin().add(0,-20,0),true,"large finite bounds enumerate loaded chunks without scanning empty rectangle");
  check(huge.level.enumerations==1&&huge.level.chunkReads<=8,"large bounds cost follows loaded chunks");
  HeliIrcmService.clearAll();Scene unavailable=scene(0);unavailable.level.scanAvailable=false;
  unavailable.expect(unavailable.origin().add(0,-20,0),false,"unavailable loaded-chunk index fails closed");
  for(BlockPos p:new BlockPos[]{new BlockPos(16,0,0),new BlockPos(0,16,0),new BlockPos(0,0,16),new BlockPos(16,16,16)}){
   HeliIrcmService.clearAll();Scene edge=new Scene("test:edge",7,p,0,Direction.NORTH,true);edge.ship.box=new AABB(0,0,0,16,16,16);
   edge.expect(edge.origin().add(0,-20,0),true,"inclusive VS bound retains block at max "+p);
  }
  HeliIrcmService.clearAll();Scene outside=scene(0);outside.ship.box=new AABB(0,0,0,0,0,0);
  outside.expect(outside.origin().add(0,-20,0),false,"loaded pod outside local bounds excluded");
 }
 private static void ownershipAndInvalidation(){
  HeliIrcmService.clearAll();Scene s=scene(0);Vec3 missile=s.origin().add(0,-20,0);
  Ship neighbor=new Ship(8,s.level.dim,s.ship.box);s.level.ships.put(8L,neighbor);s.level.owners.put(s.pos,neighbor);
  s.expect(missile,false,"neighbor's same-looking pod cannot defend target ship");
  s.level.owners.put(s.pos,s.ship);HeliIrcmService.clear(s.level);
  s.level.ships.put(7L,neighbor);s.expect(missile,false,"loaded ship result must retain exact requested identity");s.level.ships.put(7L,s.ship);
  s.level.owners.put(s.pos,s.ship);HeliIrcmService.clear(s.level);s.expect(missile,true,"original owner accepted");
  s.level.owners.put(s.pos,neighbor);s.expect(missile,false,"cached position rechecks ownership in same tick");
  s.level.owners.put(s.pos,s.ship);s.expect(missile,true,"cached position can return to correct owner");
  s.level.put(s.pos,Blocks.AIR.defaultBlockState(),s.ship);s.expect(missile,false,"same-tick removal invalidates cached device");
  s.add();s.expect(missile,true,"restored cached device accepted");
  s.level.put(s.pos,Blocks.STONE.defaultBlockState(),s.ship);s.expect(missile,false,"replacement non-device block rejected");
  s.add();s.ship.loaded=false;s.expect(missile,false,"unloaded target ship rejected even with cached blocks");
  s.ship.loaded=true;s.ship.dimension="test:other";s.expect(missile,false,"ship moved to another dimension rejected");
  s.ship.dimension=s.level.dim;s.expect(missile,true,"matching dimension accepted");
  s.level.chunks.clear();s.expect(missile,false,"same-tick chunk unload rejects cached position");
  HeliIrcmService.clearAll();Scene wing=scene(2);Vec3 outward=wing.origin().add(100,0,0);wing.expect(outward,true,"right wing warm before block removal");
  wing.level.put(wing.pos,Blocks.AIR.defaultBlockState(),wing.ship);wing.expect(outward,false,"cached right wing block type must be revalidated");
  HeliIrcmService.clearAll();Scene first=scene(0);first.expect(first.origin().add(0,-20,0),true,"first ship cache warmed");
  BlockPos otherPos=new BlockPos(9,1,1);Ship second=new Ship(8,first.level.dim,new AABB(0,0,0,15,15,15));first.level.ships.put(8L,second);
  first.level.put(otherPos,block(0).defaultBlockState(),second);Vec3 otherCenter=center(otherPos,0,Direction.NORTH),otherAim=otherCenter.add(31,17,23);
  check(!equal(HeliIrcmService.offsetAim(first.level,8,MISSILE,otherCenter.add(0,-20,0),otherAim),otherAim),"different ship IDs in one world have separate cached positions");
  HeliIrcmService.clearAll();Scene a=scene(0);a.expect(a.origin().add(0,-20,0),true,"first world cache warmed");
  Scene b=new Scene("test:nether",7,new BlockPos(9,1,1),0,Direction.NORTH,true);b.ship.box=new AABB(0,0,0,15,15,15);
  b.expect(b.origin().add(0,-20,0),true,"same ship ID in another dimension has independent positions");
  Scene replacement=new Scene(a.level.dim,7,new BlockPos(12,1,1),0,Direction.NORTH,true);replacement.ship.box=new AABB(0,0,0,15,15,15);
  replacement.expect(replacement.origin().add(0,-20,0),true,"new world instance with same dimension key has independent cache");
  HeliIrcmService.clearAll();Scene empty=new Scene("test:empty",7,new BlockPos(2,2,2),0,Direction.NORTH,false);
  empty.expect(empty.origin().add(0,-20,0),false,"empty ship gives no contribution");empty.add();empty.level.time++;
  empty.expect(empty.origin().add(0,-20,0),true,"new placement found after negative cache tick expires");
 }
 private static void coordinatesAndCoverage(){
  for(int kind=0;kind<3;kind++)for(Direction facing:FACINGS){
   HeliIrcmService.clearAll();Scene s=new Scene("test:facings",7,new BlockPos(1,1,1),kind,facing,true);Vec3 origin=s.origin();
   if(kind==0){s.expect(origin.add(0,-100,0),true,"lower hemisphere follows pod "+facing);s.expect(origin.add(0,100,0),false,"upper hemisphere excluded "+facing);}
   else {int side=kind==1?-1:1;Vec3 outward=new Vec3(-side*facing.getStepZ(),0,side*facing.getStepX());
    s.expect(origin.add(outward.scale(100)),true,"wingtip outboard "+kind+" "+facing);
    s.expect(origin.subtract(outward.scale(100)),false,"wingtip inboard excluded "+kind+" "+facing);
    s.expect(origin.add(outward.scale(50)).add(0,100,0),false,"wingtip upper blind zone "+kind+" "+facing);
   }
  }
  HeliIrcmService.clearAll();Scene range=scene(0);Vec3 o=range.origin();
  range.expect(o.add(300,0,0),true,"world range boundary 300 inclusive");range.expect(o.add(300.001,0,0),false,"world range beyond 300 excluded");
  range.ship.scale=2;range.expect(o.add(149.5,0,0),true,"scaled ship inside world range");range.expect(o.add(150.5,0,0),false,"range measured in world space on scaled ship");
  HeliIrcmService.clearAll();Scene moved=new Scene("test:shipyard",7,new BlockPos(10000000,32,-10000000),0,Direction.NORTH,true);
  moved.ship.anchor=new Vec3(10000000,32,-10000000);moved.ship.translation=new Vec3(70,150,-120);
  moved.ship.rotation=new double[][]{{1,0,0},{0,-1,0},{0,0,-1}};
  moved.expect(moved.origin().add(0,-100,0),true,"upside-down ship lower local hemisphere becomes world upper hemisphere");
  moved.expect(moved.origin().add(0,100,0),false,"world lower hemisphere is not substituted for ship-local coverage");
  Vec3 oldMissile=world(moved.ship,moved.origin().add(0,-100,0));moved.ship.translation=moved.ship.translation.add(1000,0,0);
  moved.expect(moved.origin().add(0,-100,0),true,"same-tick translation uses current VS simulation pose");
  Vec3 aim=moved.aim();check(equal(HeliIrcmService.offsetAim(moved.level,7,MISSILE,oldMissile,aim),aim),"old world position does not remain in range after ship moves");
  moved.ship.rotation=new double[][]{{0,-1,0},{1,0,0},{0,0,1}};
  moved.expect(moved.origin().add(0,-100,0),true,"same-tick roll uses current VS simulation pose");
  for(int failure=0;failure<3;failure++){
   HeliIrcmService.clearAll();Scene bad=scene(0);bad.ship.localFails=failure==0;bad.ship.worldFails=failure==1;bad.ship.nonFinite=failure==2;
   bad.expect(bad.origin().add(0,-20,0),false,"failed or nonfinite VS conversion does not fall back "+failure);
  }
  HeliIrcmService.clearAll();Scene yard=scene(0);ServerLevel storage=new ServerLevel("test:shipyard_storage",true);yard.ship.yard=storage;
  yard.level.chunks.clear();yard.level.owners.clear();storage.put(yard.pos,block(0).defaultBlockState(),yard.ship);
  yard.expect(yard.origin().add(0,-20,0),true,"lookup uses the loaded shipyard storage level supplied by VS");
  check(yard.level.chunkReads==0&&storage.chunkReads>0,"world level is not used as a fallback for shipyard blocks");
  HeliIrcmService.clearAll();Scene multi=scene(0);multi.ship.box=new AABB(0,0,0,15,15,15);
  Vec3 one=multi.query(multi.origin().add(0,-20,0));multi.level.put(new BlockPos(3,1,1),block(0).defaultBlockState(),multi.ship);multi.level.time++;
  check(equal(one,multi.query(multi.origin().add(0,-20,0))),"multiple devices contribute once rather than summing offset");
 }
 private static Scene negative(String dimension){Scene s=new Scene(dimension,7,new BlockPos(3,3,3),0,Direction.NORTH,false);s.expect(s.origin().add(0,-20,0),false,"negative cache warm "+dimension);s.add();return s;}
 private static void clearing(){
  HeliIrcmService.clearAll();Scene a=negative("test:clear_a"),b=negative("test:clear_b");
  HeliIrcmService.clear(a.level);a.expect(a.origin().add(0,-20,0),true,"clear(level) refreshes same-tick negative cache");
  b.expect(b.origin().add(0,-20,0),false,"clear(level) leaves other world cache intact");
  HeliIrcmService.clearAll();b.expect(b.origin().add(0,-20,0),true,"clearAll refreshes other world cache");
  HeliIrcmService.clearAll();Scene c=negative("test:chunk_load");HeliIrcmEvents.load(new ChunkEvent.Load(c.level));c.expect(c.origin().add(0,-20,0),true,"chunk load event invalidates negative cache");
  HeliIrcmService.clearAll();Scene d=negative("test:chunk_unload");HeliIrcmEvents.unloadChunk(new ChunkEvent.Unload(d.level));d.expect(d.origin().add(0,-20,0),true,"chunk unload event clears stale lists");
  HeliIrcmService.clearAll();Scene e=negative("test:level_unload");HeliIrcmEvents.unload(new LevelEvent.Unload(e.level));e.expect(e.origin().add(0,-20,0),true,"level unload event clears session bindings");
  HeliIrcmService.clearAll();Scene f=negative("test:server_stop");HeliIrcmEvents.stop(new ServerStoppedEvent());f.expect(f.origin().add(0,-20,0),true,"server stop event clears all cached bindings");
  HeliIrcmService.clearAll();Scene g=negative("test:fake_event");ServerLevel fake=new ServerLevel("test:preview_event",false);
  HeliIrcmEvents.load(new ChunkEvent.Load(fake));g.expect(g.origin().add(0,-20,0),false,"preview chunk load does not invalidate real-world caches");
  check(fake.worldReads==0,"preview event does not read fake world");
 }
 private static Scene armed(int kind){
  Scene s=scene(kind);s.ship.sampleCenter=true;s.ship.anchor=s.origin();
  DecoyCloudIndex.clearDimension(s.level.dimension());
  return s;
 }
 private static List<DecoySim> clouds(Scene s){return DecoyCloudIndex.query(s.level,Vec3.ZERO,1000,null);}
 private static void sample(Scene s,UUID id,int tick,Vec3 relative,Vec3 worldVelocity){
  s.level.time=tick;
  HeliIrcmService.offsetAim(s.level,s.ship.id,id,s.ship.translation.add(relative),s.aim(),worldVelocity);
 }
 private static void end(Scene s,int tick){
  s.level.time=tick;HeliIrcmEvents.tick(new TickEvent.LevelTickEvent(s.level));
 }
 private static void approach(){
  Scene s=armed(2);
  Vec3 carrier=new Vec3(.5,.25,-.5);
  s.ship.velocity=carrier.scale(20);
  s.query(s.origin().add(100,0,0));check(clouds(s).isEmpty(),"legacy offset is aim-only");
  for(int tick=0;tick<=18;tick++){
   s.ship.translation=carrier.scale(tick);
   Vec3 r=new Vec3(290-10*tick,0,0);
   sample(s,MISSILE,tick,r,carrier.add(-10,0,0));
   sample(s,MISSILE,tick,r,carrier.add(-10,0,0));
   check(clouds(s).size()==1+tick/6,"right wing cadence at "+tick);
   if(tick%6==0){
    DecoySim flare=clouds(s).stream().filter(d->equal(d.pos,s.ship.translation)).findFirst().orElseThrow(()->new AssertionError("flare origin must follow wing in world space"));
    check(flare.type.equals("FLARE")&&flare.launchShip==7,"flare type and launch ship");
    Vec3 kick=flare.vel.subtract(carrier);
    check(kick.x>1&&kick.y<0&&kick.z>0&&Math.abs(kick.length()-1.2)<1e-6,"right outward kick plus carrier velocity");
   }
   end(s,tick);
  }
  s.level.put(s.pos,Blocks.AIR.defaultBlockState(),s.ship);
  sample(s,MISSILE,24,new Vec3(50,0,0),new Vec3(-1,0,0));
  check(clouds(s).size()==4,"no emission after removal");
  s.add();s.ship.loaded=false;
  sample(s,MISSILE,25,new Vec3(40,0,0),new Vec3(-1,0,0));
  check(clouds(s).size()==4,"no emission from unloaded ship");
  Scene rotated=armed(1);
  rotated.ship.rotation=new double[][]{{0,0,-1},{0,1,0},{1,0,0}};
  sample(rotated,MISSILE,0,new Vec3(0,0,-100),new Vec3(0,0,1));
  check(clouds(rotated).size()==1&&clouds(rotated).get(0).vel.z < -1,"left wing follows rotated ship");
  Scene head=armed(0);sample(head,MISSILE,0,new Vec3(0,-100,0),new Vec3(0,1,0));
  check(clouds(head).size()==1&&clouds(head).get(0).vel.y < -1,"head ejects through lower hemisphere");
 }
 private static void overlap(){
  Scene s=armed(2);s.ship.box=new AABB(1,1,1,6,1,1);
  s.level.put(new BlockPos(6,1,1),block(1).defaultBlockState(),s.ship);
  Vec3 r=new Vec3(2,0,100),v=new Vec3(0,0,-1);
  UUID second=new UUID(0,3);
  for(int t=0;t<=12;t++){
   sample(s,MISSILE,t,r,v);sample(s,second,t,r,v);end(s,t);
   check(clouds(s).size()==1+t/4,"one ship cooldown across two incoming missiles at "+t);
  }
  for(DecoySim flare:clouds(s))check(equal(flare.pos,Vec3.ZERO)&&flare.vel.x>1,"first overlapping wing supplies origin and direction");
 }
 private static void overshoot(){
  Scene edge=armed(2);
  sample(edge,MISSILE,0,new Vec3(6,0,0),new Vec3(-1,0,0));
  sample(edge,MISSILE,3,new Vec3(10,0,0),new Vec3(1,0,0));
  sample(edge,MISSILE,6,new Vec3(11,0,0),new Vec3(0,0,1));
  check(clouds(edge).size()==2,"exact squared margin and zero radial velocity do not mark passed");
  sample(edge,MISSILE,7,new Vec3(11,0,0),new Vec3(1,0,0));
  sample(edge,MISSILE,12,new Vec3(9,0,0),new Vec3(-1,0,0));
  check(clouds(edge).size()==2,"CPA on cooldown still latches before the next shot");
  Scene s=armed(2);s.ship.velocity=new Vec3(-100,0,0);
  for(int t=0;t<=24;t++){
   s.ship.translation=new Vec3(200-5*t,0,0);
   // Absolute velocity stays negative while relative velocity changes sign.
   double x=t<6?22-2*t:t<12?10+2*(t-6):Math.max(3,22-(t-12));
   sample(s,MISSILE,t,new Vec3(x,0,0),new Vec3(t<6?-7:t<12?-3:-6,0,0));end(s,t);
   check(clouds(s).size()==(t<6?1:2),"CPA latch survives later inward turn at "+t);
  }
  check(HeliIrcmAutoDispense.tracked(s.level,MISSILE),"passed heartbeat retained");
  for(int t=25;t<40;t++){
   sample(s,MISSILE,t,new Vec3(-3,0,0),new Vec3(-6,0,0));end(s,t);
  }
  sample(s,MISSILE,40,new Vec3(2,0,0),new Vec3(-6,0,0));
  check(clouds(s).size()==2,"angular blind sector inside 300 does not reset passed");
  HeliIrcmAutoDispense.release(s.level,7,MISSILE);
  check(!HeliIrcmAutoDispense.tracked(s.level,MISSILE),"explicit release removes passed entry");
 }
 private static void lifecycle(){
  Scene s=armed(2);Vec3 r=new Vec3(40,0,0),v=new Vec3(-1,0,0);
  sample(s,MISSILE,0,r,v);
  HeliIrcmEvents.leave(new EntityLeaveLevelEvent(s.level,new Entity(MISSILE,true)));
  check(HeliIrcmAutoDispense.tracked(s.level,MISSILE),"logical transfer is not termination");
  HeliIrcmEvents.leave(new EntityLeaveLevelEvent(s.level,new Entity(MISSILE,false)));
  check(!HeliIrcmAutoDispense.tracked(s.level,MISSILE),"ordinary explosion/removal releases immediately");
  sample(s,new UUID(0,3),1,r,v);check(clouds(s).size()==1,"release preserves global ship interval");
  for(int t=2;t<=10;t++)end(s,t);
  check(HeliIrcmAutoDispense.tracked(s.level,new UUID(0,3)),"alive at nine missed ticks");
  end(s,11);check(!HeliIrcmAutoDispense.tracked(s.level,new UUID(0,3)),"expired at ten missed ticks");
  check(clouds(s).size()==1,"cleanup cannot dispense without a seeker heartbeat");
  Scene a=armed(2),b=armed(2);sample(a,MISSILE,0,r,v);sample(b,MISSILE,0,r,v);
  check(clouds(a).size()==2,"same dimension and UUID in different levels do not share cooldown");
  HeliIrcmEvents.unload(new LevelEvent.Unload(a.level));
  check(!HeliIrcmAutoDispense.tracked(a.level,MISSILE)&&HeliIrcmAutoDispense.tracked(b.level,MISSILE),"unload only its level");
  HeliIrcmEvents.stop(new ServerStoppedEvent());
  check(!HeliIrcmAutoDispense.tracked(b.level,MISSILE),"server stop clears remaining levels");
 }
 public static void main(String[] arguments){approach();overlap();overshoot();lifecycle();
  System.out.println("PASS automatic flares checks="+checks+" cadence=0/6/12/18 ship=0/4/8/12 CPA release stale unload");
  guards();loadedAndPalette();ownershipAndInvalidation();coordinatesAndCoverage();clearing();System.out.println("PASS world checks="+checks);}
}
'''


SOURCE_PREFIX = 'src/main/java/com/yourname/radaraddon/heliircm/'
SOURCE_NAMES = ('HeliIrcmService.java', 'HeliIrcmLevelCache.java', 'HeliIrcmMath.java',
                'HeliIrcmGeometry.java', 'HeliIrcmEvents.java', 'HeliIrcmAutoDispense.java')


def _sources(root, source_overrides=None):
    result = {}
    overrides = source_overrides or {}
    for name in SOURCE_NAMES:
        relative = SOURCE_PREFIX + name
        text = overrides.get(relative, overrides.get(name))
        if text is None:
            text = (Path(root) / relative).read_text(encoding='utf-8')
        result[relative] = text.decode('utf-8') if isinstance(text, bytes) else text
    for name in ('DecoyCloudIndex.java', 'DecoySim.java'):
        relative = SOURCE_PREFIX.replace('heliircm/', 'guidance/aam/') + name
        result[relative] = (Path(root) / relative).read_text(encoding='utf-8')
    return result


def _execute(root, java, javac, sources):
    with tempfile.TemporaryDirectory(prefix='heli-ircm-world-') as temporary:
        work = Path(temporary)
        for relative, text in STUBS.items():
            path = work / 'src' / relative
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding='utf-8')
        for relative, text in sources.items():
            path = work / 'src' / relative.removeprefix('src/main/java/')
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding='utf-8')
        harness = work / 'src/com/yourname/radaraddon/heliircm/HeliIrcmWorldHarness.java'
        harness.write_text(HARNESS, encoding='utf-8')
        destination = work / 'classes'
        destination.mkdir()
        compile_result = _process([javac, '-encoding', 'UTF-8', '-d', destination,
                                   *sorted((work / 'src').rglob('*.java'))], root)
        if compile_result.returncode:
            raise RuntimeError('world fixture compilation failed:\n' + compile_result.stdout + compile_result.stderr)
        execution = _process([java, '-cp', destination,
                              'com.yourname.radaraddon.heliircm.HeliIrcmWorldHarness'], root)
        return execution


def run(root, java, javac, source_overrides=None):
    """Compile the unmodified production scanner/cache/math and execute boundaries."""
    sources = _sources(root, source_overrides)
    result = _execute(root, java, javac, sources)
    if result.returncode:
        raise AssertionError('production world behavior failed:\n' + result.stdout + result.stderr)
    match = re.search(r'PASS world checks=(\d+)', result.stdout)
    if not match:
        raise AssertionError('world fixture did not report its completed checks: ' + result.stdout)
    caught = []
    for label, mutated in _mutants(sources):
        outcome = _execute(root, java, javac, mutated)
        if not outcome.returncode:
            raise AssertionError('WORLD MUTANT SURVIVED: ' + label)
        assertion = next((line.strip() for line in outcome.stderr.splitlines() if 'java.lang.AssertionError:' in line), None)
        if assertion is None:
            raise AssertionError('world mutant failed without a behavior assertion: ' + label + '\n' + outcome.stdout + outcome.stderr)
        caught.append({'name': label, 'assertion': assertion})
    return {'summary': result.stdout.strip(), 'checks': int(match.group(1)), 'mutants': caught,
            'production_classes': list(SOURCE_NAMES)}


def _mutants(sources):
    """All mutations keep Java syntax/type correctness; compilation is mandatory."""
    service = SOURCE_PREFIX + 'HeliIrcmService.java'
    events = SOURCE_PREFIX + 'HeliIrcmEvents.java'
    dispense = SOURCE_PREFIX + 'HeliIrcmAutoDispense.java'
    edits = [
        ('per-missile rate lost', dispense, 'DISPENSE_INTERVAL_TICKS = 6', 'DISPENSE_INTERVAL_TICKS = 4'),
        ('shared cooldown lost', dispense, 'SHIP_MIN_INTERVAL_TICKS = 4', 'SHIP_MIN_INTERVAL_TICKS = 1'),
        ('margin is strict', dispense, 'distSqr > track.minDistSqr', 'distSqr >= track.minDistSqr'),
        ('tangent is not receding', dispense, 'subtract(shipVel)) > 0', 'subtract(shipVel)) >= 0'),
        ('absolute missile velocity used', dispense, 'r.dot(missileVel.subtract(shipVel))', 'r.dot(missileVel)'),
        ('passed latch reset', dispense, 'track.samples++;', 'track.samples++; track.passed = false;'),
        ('no heartbeat expiry', dispense, '>= STALE_TICKS', '> STALE_TICKS'),
        ('combined cloud emitted', dispense, 'CountermeasureCloud.TYPE_FLARE', 'CountermeasureCloud.TYPE_BOTH'),
        ('FakeLevel first guard removed', service, '!VsPhysics.isLiveLevel(level) ||', 'level == null ||'),
        ('loaded ship ID verification removed', service, 'ship == null || VsPhysics.shipId(ship) != targetShipId', 'ship == null'),
        ('cached device ownership recheck removed', service,
         '!isPod(state) || VsPhysics.shipId(VsPhysics.shipAt(source, pos)) != targetShipId', '!isPod(state)'),
        ('cached device block-type recheck removed', service,
         '!isPod(state) || VsPhysics.shipId(VsPhysics.shipAt(source, pos)) != targetShipId',
         'VsPhysics.shipId(VsPhysics.shipAt(source, pos)) != targetShipId'),
        ('cached lookup loads a chunk', service, '.getChunkNow(pos.getX() >> 4, pos.getZ() >> 4)', '.getChunk(pos.getX() >> 4, pos.getZ() >> 4)'),
        ('world getBlockState used instead of loaded chunk', service, 'chunk.getBlockState(pos)', 'source.getBlockState(pos)'),
        ('block entity creation introduced', service, 'BlockState state = chunk.getBlockState(pos);',
         'chunk.getBlockEntity(pos); BlockState state = chunk.getBlockState(pos);'),
        ('render inverse pose used by server', service, 'pointToLocal(ship, missileWorldPos, false)', 'pointToLocal(ship, missileWorldPos, true)'),
        ('render forward pose used by server', service, 'pointToWorld(ship, origin, false)', 'pointToWorld(ship, origin, true)'),
        ('shipyard coordinates used as world position', service, 'Vec3 worldOrigin = VsPhysics.pointToWorld(ship, origin, false);', 'Vec3 worldOrigin = origin;'),
        ('coverage evaluated using world position', service, 'origin, missileLocal, outward)', 'origin, missileWorldPos, outward)'),
        ('range evaluated in local ship scale', service, 'missileWorldPos.distanceToSqr(worldOrigin)', 'missileLocal.distanceToSqr(origin)'),
        ('nonfinite world conversion accepted', service, 'if (!finite(worldOrigin) ||', 'if (worldOrigin == null ||'),
        ('cache reused between different level instances', service, 'CACHE.computeIfAbsent(level,',
         'CACHE.computeIfAbsent(CACHE.isEmpty() ? level : CACHE.keySet().iterator().next(),'),
        ('cache reused between different ship identities', service, 'cache.positions.computeIfAbsent(targetShipId,', 'cache.positions.computeIfAbsent(1L,'),
        ('position cache never expires after first tick', service, 'if (cache.tick != tick)', 'if (cache.tick == Long.MIN_VALUE)'),
        ('shipyard storage level ignored', service, 'Level yard = VsPhysics.shipLevel(level, ship);', 'Level yard = level;'),
        ('inclusive maximum X becomes exclusive', service, '(int) Math.floor(box.maxX)', '(int) Math.ceil(box.maxX) - 1'),
        ('inclusive maximum Y becomes exclusive', service, '(int) Math.floor(box.maxY)', '(int) Math.ceil(box.maxY) - 1'),
        ('inclusive maximum Z becomes exclusive', service, '(int) Math.floor(box.maxZ)', '(int) Math.ceil(box.maxZ) - 1'),
        ('section palette prefilter removed', service, ' || !section.maybeHas(HeliIrcmService::isPod)', ''),
        ('east facing uses west rotation', service, 'case EAST -> new Vec3(-vector.z, vector.y, vector.x);',
         'case EAST -> new Vec3(vector.z, vector.y, -vector.x);'),
        ('level cache clear disabled', service, 'public static void clear(Level level) { CACHE.remove(level); }', 'public static void clear(Level level) {}'),
        ('global cache clear disabled', service, 'public static void clearAll() { CACHE.clear(); }', 'public static void clearAll() {}'),
        ('chunk load invalidation disabled', events, 'void load(ChunkEvent.Load event) { chunk(event); }', 'void load(ChunkEvent.Load event) {}'),
        ('chunk unload invalidation disabled', events, 'void unloadChunk(ChunkEvent.Unload event) { chunk(event); }', 'void unloadChunk(ChunkEvent.Unload event) {}'),
        ('level unload invalidation disabled', events, 'HeliIrcmService.clearAll();\n            HeliIrcmAutoDispense.clear(level);',
         'HeliIrcmAutoDispense.clear(level);'),
        ('server stop invalidation disabled', events, 'HeliIrcmService.clearAll();\n        HeliIrcmAutoDispense.clearAll();', 'HeliIrcmAutoDispense.clearAll();'),
    ]
    result = []
    for label, path, before, after in edits:
        if before not in sources[path]:
            raise AssertionError('world mutant anchor missing: ' + label)
        mutated = dict(sources)
        mutated[path] = sources[path].replace(before, after, 1)
        result.append((label, mutated))
    before = 'boolean complete = LoadedChunkScan.forEachLoadedChunk(level, chunk -> {'
    if before not in sources[service]:
        raise AssertionError('world mutant anchor missing: empty rectangle scan')
    helper = '''
    private static boolean loadedRectangle(ServerLevel level,AABB box,java.util.function.Consumer<LevelChunk> consumer) {
        for(int x=(int)Math.floor(box.minX)>>4;x<=((int)Math.floor(box.maxX)>>4);x++)
            for(int z=(int)Math.floor(box.minZ)>>4;z<=((int)Math.floor(box.maxZ)>>4);z++) {
                LevelChunk chunk=level.getChunkSource().getChunkNow(x,z);if(chunk!=null)consumer.accept(chunk);
            }
        return true;
    }
'''
    mutated = dict(sources)
    text = sources[service].replace(before, 'boolean complete = loadedRectangle(level, box, chunk -> {', 1)
    close = text.rfind('}')
    mutated[service] = text[:close] + helper + text[close:]
    result.append(('finite huge bounds scanned as an empty chunk rectangle', mutated))
    return result
