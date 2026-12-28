#!/usr/bin/env python3
"""Compile real road ownership boundary and section builder against a loaded-world API double; check orchestration wiring.
This is not a Forge runtime test. The pure async snapshot gate is exercised in road_checks.py.
"""
from pathlib import Path
import subprocess
import tempfile

ROOT=Path(__file__).resolve().parents[2]
PACKAGE='com.yourname.radaraddon.campaign'
STUB={
'net.minecraft.core.BlockPos':'''public class BlockPos{protected int x,y,z;public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}public long asLong(){return ((long)(x&0x3ffffff)<<38)|((long)(z&0x3ffffff)<<12)|(y&4095);}public boolean equals(Object o){return o instanceof BlockPos p&&x==p.x&&y==p.y&&z==p.z;}public int hashCode(){return java.util.Objects.hash(x,y,z);}public static class MutableBlockPos extends BlockPos{public MutableBlockPos(){super(0,0,0);}public MutableBlockPos set(BlockPos p){return set(p.x,p.y,p.z);}public MutableBlockPos set(int x,int y,int z){this.x=x;this.y=y;this.z=z;return this;}}}''',
'net.minecraft.core.Direction':'''public class Direction{public enum Axis{X,Y,Z}}''',
'net.minecraft.tags.BlockTags':'''public class BlockTags{public static final String LOGS="log",LEAVES="leaves",FLOWERS="flower",SAPLINGS="sapling",SNOW="snow",CORALS="coral",CORAL_PLANTS="coral_plant",WALL_CORALS="wall_coral";}''',
'net.minecraft.world.level.levelgen.Heightmap':'''public class Heightmap{public enum Types{MOTION_BLOCKING_NO_LEAVES}}''',
'net.minecraft.world.level.block.Property':'''public record Property<T>(T value){}''',
'net.minecraft.world.level.block.Block':'''public class Block{public final String id;public Block(String id){this.id=id;}public net.minecraft.world.level.block.state.BlockState defaultBlockState(){return new net.minecraft.world.level.block.state.BlockState(this);}}''',
'net.minecraft.world.level.block.LiquidBlock':'''public class LiquidBlock extends Block{public LiquidBlock(){super("water");}}''',
'net.minecraft.world.level.block.FallingBlock':'''public class FallingBlock extends Block{public FallingBlock(){super("gravel");}}''',
'net.minecraft.world.level.block.LeavesBlock':'''public class LeavesBlock extends Block{public LeavesBlock(){super("leaves");}public static final Property<Boolean> PERSISTENT=new Property<>(false);}''',
'net.minecraft.world.level.block.RotatedPillarBlock':'''public class RotatedPillarBlock extends Block{public RotatedPillarBlock(){super("log");}public static final Property<net.minecraft.core.Direction.Axis> AXIS=new Property<>(net.minecraft.core.Direction.Axis.Y);}''',
'net.minecraft.world.level.block.state.properties.SlabType':'''public enum SlabType {TOP,BOTTOM,DOUBLE}''',
'net.minecraft.world.level.block.SlabBlock':'''import net.minecraft.world.level.block.state.properties.SlabType;public class SlabBlock extends Block{
 public static final Property<SlabType> TYPE=new Property<>(SlabType.BOTTOM);
 public SlabBlock(String id){super(id);}
}''',
'net.minecraft.world.level.block.Blocks':'''public class Blocks{public static final Block STONE_BRICK_SLAB=new SlabBlock("wet_slab"),AIR=new Block("air"),BEE_NEST=new Block("bee_nest"),DIRT=new Block("dirt"),COARSE_DIRT=new Block("coarse_dirt"),OAK_LOG=new RotatedPillarBlock(),GRAVEL=new FallingBlock(),SEAGRASS=new Block("seagrass"),TALL_SEAGRASS=new Block("tall_seagrass"),KELP=new Block("kelp"),KELP_PLANT=new Block("kelp_plant"),SEA_PICKLE=new Block("sea_pickle"),BAMBOO=new Block("bamboo"),BAMBOO_SAPLING=new Block("bamboo_sapling"),SUGAR_CANE=new Block("sugar_cane"),CACTUS=new Block("cactus"),VINE=new Block("vine"),COCOA=new Block("cocoa");}''',
'net.minecraft.world.level.block.state.BlockState':'''import net.minecraft.world.level.block.*;public record BlockState(Block block){public boolean is(Block b){return block==b;}public boolean is(String tag){return block.id.contains(tag);}public boolean isAir(){return block==Blocks.AIR;}public boolean canBeReplaced(){return isAir();}public Fluid getFluidState(){return new Fluid(!(block instanceof LiquidBlock) && !block.id.startsWith("wet_"));}public Block getBlock(){return block;}public boolean hasProperty(Object p){return false;}public <T>T getValue(Property<T> p){return p.value();}public record Fluid(boolean empty){public boolean isEmpty(){return empty;}}}''',
'net.minecraft.world.level.chunk.LevelChunk':'''import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;public class LevelChunk{final ServerLevel level;public LevelChunk(ServerLevel l){level=l;}public net.minecraft.world.level.block.state.BlockState getBlockState(BlockPos p){level.reads++;return level.world.getOrDefault(p,p.getY()<65?net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState():net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());}public int getHeight(Object t,int x,int z){int top=64;if(level.heightFromWorld)for(var e:level.world.entrySet())if(e.getKey().getX()==x&&e.getKey().getZ()==z&&!e.getValue().isAir())top=Math.max(top,e.getKey().getY());return top;}}''',
'net.minecraft.server.level.ServerLevel':'''import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.state.BlockState;public class ServerLevel{public boolean isOutsideBuildHeight(BlockPos p){return p.getY()>=320||p.getY()<-64;}public boolean heightFromWorld;public Map<BlockPos,BlockState> world=new HashMap<>();public Set<Long> owned=new HashSet<>();public int reads;public boolean loaded=true;public int getMinBuildHeight(){return 0;}public int getMaxBuildHeight(){return 320;}public Source getChunkSource(){return new Source(this);}public record Source(ServerLevel level){public net.minecraft.world.level.chunk.LevelChunk getChunkNow(int x,int z){return level.loaded?new net.minecraft.world.level.chunk.LevelChunk(level):null;}}}''',
'com.yourname.radaraddon.vs2.VS2ReflectionHelper':'''public class VS2ReflectionHelper{public static boolean isShipyardClaimChunk(net.minecraft.server.level.ServerLevel l,int x,int z){return false;}}''',
PACKAGE+'.CampaignVillages':'''public class CampaignVillages{public static boolean owns(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.owned.contains(p.asLong());}}''',
PACKAGE+'.CampaignProtection':'''public class CampaignProtection{public static boolean locked(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return false;}}''',
PACKAGE+'.CampaignBases':'''public class CampaignBases{public static boolean clearable(net.minecraft.world.level.block.state.BlockState s){return !s.getBlock().id.contains(":");}}''',
PACKAGE+'.CampaignRoads':'''public class CampaignRoads{public static boolean placedByRoads(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){return false;}}''',
PACKAGE+'.CampaignRoadStyle':'''public class CampaignRoadStyle{public static String name(net.minecraft.world.level.block.state.BlockState s){return s.getBlock().id;}}'''
}
STUB.update({
'com.yourname.radaraddon.RadarAddonMod':'''public class RadarAddonMod{public static final Log LOGGER=new Log();public static class Log{public void info(String s,Object... args){}}}''',
'it.unimi.dsi.fastutil.ints.IntArrayList':'''public class IntArrayList extends java.util.ArrayList<Integer>{public int getInt(int i){return get(i);}public int removeInt(int i){return remove(i);}}''',
'it.unimi.dsi.fastutil.longs.LongOpenHashSet':'''public class LongOpenHashSet extends java.util.HashSet<Long>{}''',
'net.minecraft.world.level.ChunkPos':'''public class ChunkPos{public static long asLong(int x,int z){return ((long)x<<32)^(z&0xffffffffL);}}''',
PACKAGE+'.CampaignRoadJournal':'''public class CampaignRoadJournal{
 public final java.util.Map<Long,net.minecraft.world.level.block.state.BlockState> placed=new java.util.HashMap<>(), prior=new java.util.HashMap<>();
 public void keep(net.minecraft.core.BlockPos p){}public void note(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState before,net.minecraft.world.level.block.state.BlockState after){prior.putIfAbsent(p.asLong(),before);placed.put(p.asLong(),after);}}''',
PACKAGE+'.CampaignRoads':'''public class CampaignRoads{public static int obstacles;public static void obstacle(net.minecraft.server.level.ServerLevel l,int zone,int x,int z){obstacles++;}public static boolean placedByRoads(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){return false;}}''',
PACKAGE+'.CampaignRoadStyle':'''public class CampaignRoadStyle{static final net.minecraft.world.level.block.Block PAVEMENT=new net.minecraft.world.level.block.Block("road");public static String name(net.minecraft.world.level.block.state.BlockState s){return s.getBlock().id;}public static int style(net.minecraft.server.level.ServerLevel l,int x,int y,int z){return 0;}public static net.minecraft.world.level.block.state.BlockState block(int style,int kind,int x,int y,int z,int lateral,int sea){return kind==5?net.minecraft.world.level.block.Blocks.AIR.defaultBlockState():PAVEMENT.defaultBlockState();}}'''
})
# RD-3 rounds 7-9 (leaf ticks, modded tree parts, road signs): the API the real ground probe and builder use beyond the CNV-1 ones
STUB['net.minecraft.tags.BlockTags']=STUB['net.minecraft.tags.BlockTags'].replace('WALL_CORALS="wall_coral";','WALL_CORALS="wall_coral",MOSS_REPLACEABLE="#moss_replaceable",LUSH_GROUND_REPLACEABLE="#lush_ground",AZALEA_ROOT_REPLACEABLE="#azalea_root",DRIPSTONE_REPLACEABLE="#dripstone_replaceable",STONE_ORE_REPLACEABLES="#stone_ore",DEEPSLATE_ORE_REPLACEABLES="#deepslate_ore",BASE_STONE_NETHER="#base_stone_nether",PLANKS="planks",WOOL="wool",STAIRS="stairs",SLABS="slab",WALLS="wall",FENCES="fence",DOORS="door",TRAPDOORS="trapdoor",BEDS="bed";')
STUB['net.minecraft.world.level.levelgen.Heightmap']='''public class Heightmap{public enum Types{MOTION_BLOCKING_NO_LEAVES,WORLD_SURFACE}}'''
STUB['net.minecraft.core.BlockPos']=STUB['net.minecraft.core.BlockPos'].replace('public boolean equals(','public static long asLong(int x,int y,int z){return new BlockPos(x,y,z).asLong();}public BlockPos immutable(){return new BlockPos(x,y,z);}public boolean equals(')
# N-1 (unbreakable blocks are kept) and CITY-15 (felling reads packed positions): the probe asks a state's destroy speed, the fellers
# unpack positions and chunks
STUB['net.minecraft.world.level.block.state.BlockState']=STUB['net.minecraft.world.level.block.state.BlockState'].replace('public Block getBlock(){return block;}','public Block getBlock(){return block;}public float getDestroySpeed(Object level,Object pos){return block.id.equals("bedrock")?-1:1;}')
STUB['net.minecraft.core.BlockPos']=STUB['net.minecraft.core.BlockPos'].replace('public boolean equals(','public static int getX(long k){return (int)(k>>38);}public static int getY(long k){return (int)(k<<52>>52);}public static int getZ(long k){return (int)(k<<26>>38);}public boolean equals(')
STUB['net.minecraft.world.level.ChunkPos']='''public class ChunkPos{public static long asLong(int x,int z){return (x&0xffffffffL)|((long)z<<32);}public static int getX(long k){return (int)k;}public static int getZ(long k){return (int)(k>>>32);}}'''
STUB['net.minecraft.world.level.block.state.BlockState']=STUB['net.minecraft.world.level.block.state.BlockState'].replace('public boolean hasProperty(Object p){return false;}','public boolean hasProperty(Object p){return false;}public boolean hasBlockEntity(){return false;}public boolean isCollisionShapeFullBlock(Object level,Object pos){return block!=Blocks.AIR;}')
STUB.update({
'net.minecraftforge.common.Tags':'''public class Tags{public static class Blocks{public static final String GLASS="glass",CHESTS="chest",STONE="#forge_stone";}}''',
'net.minecraft.world.level.block.BushBlock':'''public class BushBlock extends Block{public BushBlock(String id){super(id);}}''',
'net.minecraft.world.level.block.GrowingPlantBlock':'''public class GrowingPlantBlock extends Block{public GrowingPlantBlock(String id){super(id);}}''',
'net.minecraft.world.level.block.VineBlock':'''public class VineBlock extends Block{public VineBlock(String id){super(id);}}''',
'net.minecraft.world.level.block.MultifaceBlock':'''public class MultifaceBlock extends Block{public MultifaceBlock(String id){super(id);}}''',
'net.minecraft.world.level.block.SnowLayerBlock':'''public class SnowLayerBlock extends Block{public SnowLayerBlock(String id){super(id);}}''',
'net.minecraft.world.level.block.HugeMushroomBlock':'''public class HugeMushroomBlock extends Block{public HugeMushroomBlock(String id){super(id);}}''',   # RD-11: a column the road reads through
'net.minecraft.resources.ResourceLocation':'''public record ResourceLocation(String path){public String getPath(){return path;}@Override public String toString(){return path;}}''',   # toString as the real one: "namespace:path"
'net.minecraft.core.registries.BuiltInRegistries':'''public class BuiltInRegistries{public static final Reg BLOCK=new Reg();public static class Reg{public net.minecraft.resources.ResourceLocation getKey(net.minecraft.world.level.block.Block b){return new net.minecraft.resources.ResourceLocation(b.id);}}}''',
'net.minecraft.network.chat.Component':'''public record Component(String text){public static Component literal(String s){return new Component(s);}}''',
'net.minecraft.world.level.block.entity.SignText':'''public class SignText{public SignText setMessage(int line,net.minecraft.network.chat.Component c){return this;}}''',
'net.minecraft.world.level.block.entity.SignBlockEntity':'''public class SignBlockEntity{public boolean setText(SignText t,boolean front){return true;}public boolean setWaxed(boolean w){return true;}public void setChanged(){}}''',
})
STUB[PACKAGE+'.CampaignRoads']=STUB[PACKAGE+'.CampaignRoads'].replace('public static boolean placedByRoads(','public static String label(net.minecraft.server.level.ServerLevel l,int zone,int vertex){return "#"+vertex;}public static boolean placedByRoads(')
STUB['net.minecraft.world.level.block.Block']=STUB['net.minecraft.world.level.block.Block'].replace('public final String id;', 'public static final int UPDATE_CLIENTS=2,UPDATE_KNOWN_SHAPE=16,UPDATE_SUPPRESS_DROPS=32,UPDATE_ALL=3;public final String id;')
STUB['net.minecraft.server.level.ServerLevel']=STUB['net.minecraft.server.level.ServerLevel'].replace('public int reads;', 'public int reads,writes,ownedWrites;public int getSeaLevel(){return 63;}public int ticks;public void scheduleTick(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.Block b,int d){ticks++;}public Object getBlockEntity(net.minecraft.core.BlockPos p){return null;}public void sendBlockUpdated(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState a,net.minecraft.world.level.block.state.BlockState b,int f){}public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p){return getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4).getBlockState(p);}public boolean setBlock(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s,int flags){if(owned.contains(p.asLong()))ownedWrites++;world.put(new net.minecraft.core.BlockPos(p.getX(),p.getY(),p.getZ()),s);writes++;return true;}')
# Runtime doubles for an already-loaded road without a nearby convoy.
STUB['com.yourname.radaraddon.worldgen.continent.TerraceBlock']='public class TerraceBlock extends net.minecraft.world.level.block.Block{public TerraceBlock(){super("terrace");}}'
STUB['net.minecraft.world.phys.Vec3']='public class Vec3 {public double x,y,z;}'
STUB['net.minecraft.server.level.ServerLevel']=STUB['net.minecraft.server.level.ServerLevel'].replace('public class ServerLevel{','public class ServerLevel{public long getGameTime(){return 1;} public List<ServerLevel> players(){return List.of(this);} public boolean isSpectator(){return false;}')
STUB[PACKAGE+'.CampaignRoads']=STUB[PACKAGE+'.CampaignRoads'].replace('public class CampaignRoads{','public class CampaignRoads{static boolean retained(int z,int e){return true;}')
STUB['com.yourname.radaraddon.RadarAddonMod']=STUB['com.yourname.radaraddon.RadarAddonMod'].replace('public void info','public void warn(String s,Object... a){}public void info')
STUB['it.unimi.dsi.fastutil.ints.IntArrayList']=STUB['it.unimi.dsi.fastutil.ints.IntArrayList'].replace('public int getInt','public IntArrayList(){} public IntArrayList(int n){super(n);} public int[] elements(){return stream().mapToInt(i->i).toArray();} public int getInt')
STUB['it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap']='public class Long2IntOpenHashMap extends java.util.HashMap<Long,Integer>{}'
STUB['it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap']='public class Long2LongOpenHashMap extends java.util.HashMap<Long,Long>{ public long get(long k){return getOrDefault(k,0L);} }'
STUB[PACKAGE+'.CampaignConstruction']="""
import net.minecraft.server.level.ServerLevel;
class CampaignConstruction {
 static boolean valid(ServerLevel l,int x,int z){return true;}
 static boolean hasFocus(ServerLevel l){return false;}
 static boolean work(ServerLevel l){return true;}
 static boolean localTurn(ServerLevel l){return true;}
 static boolean turn(ServerLevel l,int lane){return true;}
 static boolean prepareRoad(ServerLevel l,java.util.UUID owner,int... bounds){return false;}
 static void release(ServerLevel l,java.util.UUID owner){}
 static double priority(ServerLevel l,int x,int z){return 0;}
}
class CampaignSavedData {}
class CampaignRoadVerify {static boolean settled(CampaignSavedData d,int i){return true;}}
class CampaignIntel {static net.minecraft.world.phys.Vec3 playerPos(Object p){return new net.minecraft.world.phys.Vec3();}}
class CampaignConvoyData {
 static CampaignConvoyData get(ServerLevel l){return new CampaignConvoyData();}
 java.util.List<CampaignConvoyData> convoys=java.util.List.of();
 int zone,edge; int alive(){return 0;}
}
class RoadsideSettlements {}
class CampaignRailBlocks {static boolean track(net.minecraft.world.level.block.state.BlockState s){return false;}}
class CampaignConvoys {static int priorityEdge(ServerLevel l,int z){return -1;}}
class CampaignConvoyRules {
 static boolean matches(Object line,Object c){return false;}
 static int firstSection(Object c){return -1;}
 static int lastSection(Object c){return -1;}
}
class CampaignCityData {
 static final int SLOTS=0, BUILT=1;
 int[] x,z,state,radius;
 static CampaignCityData get(ServerLevel l){return new CampaignCityData();}
}
class CampaignFarPreparation {
 static boolean setBlock(ServerLevel l,net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s,int flags){return l.setBlock(p,s,flags);}
}
"""
HARNESS='''package com.yourname.radaraddon.campaign;
import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.block.*;import com.yourname.radaraddon.campaign.road.*;
public final class RoadRuntimeCheck{
 static int count;static void check(boolean value,String why){count++;if(!value)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  ServerLevel l=new ServerLevel();BlockPos at=new BlockPos(0,64,0);l.owned.add(at.asLong());l.world.put(at,Blocks.COARSE_DIRT.defaultBlockState());CampaignRoadGround g=new CampaignRoadGround(l);
  check(g.classify(0,64,0)==RoadGroundProbe.KEEP,"owned natural dirt is protected");
  l.world.put(at,Blocks.AIR.defaultBlockState());check(g.classify(0,64,0)==RoadGroundProbe.KEEP,"demolished owned AIR remains a tombstone");
  check(g.lastKeep().startsWith("kept")&&g.lastKeepX()==0&&g.lastKeepZ()==0,"owned block feeds exact obstacle coordinate");
  check(g.classify(1,64,0)==RoadGroundProbe.NATURAL,"unowned natural ground remains buildable");check(g.classify(1,65,0)==RoadGroundProbe.AIR,"unowned air remains buildable");
  // round 11 (log: create:limestone, kaleidoscope_tavern:wild_grapevine, vintagedelight:salt stopped sections as "buildings")
  BlockPos wild=new BlockPos(2,64,0);   // unowned
  l.world.put(wild,new Block("create:limestone#moss_replaceable").defaultBlockState());check(g.classify(2,64,0)==RoadGroundProbe.NATURAL,"another mod's natural stone is ground");
  l.world.put(wild,new GrowingPlantBlock("kaleidoscope_tavern:wild_grapevine").defaultBlockState());check(g.classify(2,64,0)==RoadGroundProbe.PLANT,"a modded vine hung from a tree is a plant");
  l.world.put(wild,new SnowLayerBlock("vintagedelight:salt").defaultBlockState());check(g.classify(2,64,0)==RoadGroundProbe.PLANT,"a modded layer lying on the ground is a plant");
  l.world.put(wild,new Block("othermod:machine").defaultBlockState());check(g.classify(2,64,0)==RoadGroundProbe.NATURAL,"CITY-15: another mod's block is cleared like the ground (roads and towns go where nobody built)");
  l.world.put(wild,new Block("bedrock").defaultBlockState());check(g.classify(2,64,0)==RoadGroundProbe.KEEP,"a block nothing can break stays");
  l.world.put(wild,Blocks.AIR.defaultBlockState());
  // RD-11 (user 11-06 screenshot: a grass or dirt block on top of every bamboo stalk beside a road): bamboo, sugar cane and cactus
  // stand on the ground; the road's ground is under them, and they are cleared like plants
  l.heightFromWorld=true;   // the heightmap as the world stands (the other checks keep the flat 64)
  for(int y=65;y<=70;y++)l.world.put(new BlockPos(5,y,5),Blocks.BAMBOO.defaultBlockState());
  check(g.floor(5,5)==65,"RD-11 the ground under a bamboo stalk, not its top ("+g.floor(5,5)+")");
  check(g.classify(5,68,5)==RoadGroundProbe.PLANT,"RD-11 bamboo is a plant, not ground");
  l.world.put(new BlockPos(6,65,5),Blocks.SUGAR_CANE.defaultBlockState());l.world.put(new BlockPos(6,66,5),Blocks.SUGAR_CANE.defaultBlockState());l.world.put(new BlockPos(7,65,5),Blocks.CACTUS.defaultBlockState());
  check(g.classify(6,66,5)==RoadGroundProbe.PLANT&&g.classify(7,65,5)==RoadGroundProbe.PLANT,"RD-11 sugar cane and cactus are plants");
  check(g.floor(6,5)==65&&g.floor(7,5)==65,"RD-11 the ground under sugar cane and cactus ("+g.floor(6,5)+", "+g.floor(7,5)+")");
  for(int y=65;y<=70;y++)l.world.remove(new BlockPos(5,y,5));
  l.world.remove(new BlockPos(6,65,5));l.world.remove(new BlockPos(6,66,5));l.world.remove(new BlockPos(7,65,5));l.heightFromWorld=false;
  int reads=l.reads;l.loaded=false;check(g.classify(0,64,0)==RoadGroundProbe.KEEP&&l.reads==reads,"unloaded chunks are never read");l.loaded=true;
  l.world.put(at,Blocks.OAK_LOG.defaultBlockState());check(!g.tree(0,64,0),"owned tree cannot be felled");l.owned.clear();check(g.tree(0,64,0),"natural unowned tree can be felled");
  l.world.put(at,Blocks.GRAVEL.defaultBlockState());l.owned.add(at.asLong());check(!g.falls(0,64,0),"owned falling material cannot be replaced");l.owned.clear();check(g.falls(0,64,0),"natural gravel still supported");
  l.world.put(at,Blocks.AIR.defaultBlockState());l.owned.add(at.asLong());RoadLine line=new RoadLine();line.n=1;line.x=new int[]{0};line.y=new int[]{65};line.z=new int[]{0};line.kind=new byte[]{0};line.dx=new float[]{1};line.dz=new float[]{0};int[] writes={0};
  check(!RoadSection.ops(line,0,new RoadParams(),g,1,(x,y,z,k,lat)->writes[0]++),"actual section rejects owned AIR tombstone");check(writes[0]==0,"owned section emits no partial overwrite");
  ServerLevel late=new ServerLevel();RoadGraph graph=new RoadGraph();RoadEdge e=new RoadEdge();e.id=1;e.a=0;e.b=1;e.state=RoadEdge.PLANNED;e.px=new int[]{0,24};e.pz=new int[]{0,0};e.py=new int[]{65,65};e.kind=new byte[]{0,0};graph.edges.add(e);
  CampaignRoadBuilder builder=new CampaignRoadBuilder(0,new RoadParams());builder.reset(graph);CampaignRoadJournal journal=new CampaignRoadJournal();CampaignRoadGround lateGround=new CampaignRoadGround(late);boolean[] dirty={false};
  // RD-4: an edge that has not passed its virtual run (and was never started) gets no block, however much budget
  check(builder.tick(late,graph,journal,lateGround,1000,dirty,x->false)==0&&!dirty[0]&&!RoadVerifier.started(e),"actual builder writes nothing on an edge not verified");
  check(builder.tick(late,graph,journal,lateGround,1,dirty)==1,"first tick constructs exactly its one-block budget");
  var opsField=CampaignRoadBuilder.class.getDeclaredField("curOps");opsField.setAccessible(true);int[] ops=(int[])opsField.get(builder);var indexField=CampaignRoadBuilder.class.getDeclaredField("curIndex");indexField.setAccessible(true);int start=indexField.getInt(builder);BlockPos newlyOwned=null;
  for(int i=start;i<ops.length/5;i++)if(ops[i*5+3]!=RoadKind.OP_CLEAR){newlyOwned=new BlockPos(ops[i*5],ops[i*5+1],ops[i*5+2]);break;}
  check(newlyOwned!=null,"actual builder retains queued section operations across ticks");late.world.put(newlyOwned,Blocks.AIR.defaultBlockState());late.owned.add(newlyOwned.asLong());
  builder.tick(late,graph,journal,lateGround,1000,dirty);
  check(late.ownedWrites==0&&late.getBlockState(newlyOwned).isAir(),"actual builder protects ownership acquired after section preflight");
  check(CampaignRoads.obstacles>0&&e.blockedSections>0,"actual builder feeds late owner back to bounded rerouting");
  ServerLevel farm=new ServerLevel();farm.heightFromWorld=true;
  var wet=Blocks.STONE_BRICK_SLAB.defaultBlockState();
  var low=new BlockPos(3,66,0);var high=new BlockPos(6,70,0);
  farm.world.put(low,wet);farm.world.put(high,wet);
  var farmGround=new CampaignRoadGround(farm);
  check(farmGround.floor(6,0)==71,"irrigation slab counts towards cut height");
  var fixtures=new BlockPos(4,66,0);var wetOther=new Block("wet_fixture").defaultBlockState();
  farm.world.put(fixtures,wetOther);
  var newBuilder=new CampaignRoadBuilder(0,new RoadParams());e.done=new long[0];e.state=RoadEdge.PLANNED;e.blockedSections=0;
  newBuilder.reset(graph);var writesLog=new CampaignRoadJournal();
  for(int i=0;i<12;i++)newBuilder.tick(farm,graph,writesLog,farmGround,2000,dirty);
  check(farm.getBlockState(low).isAir() && farm.getBlockState(high).isAir(),"clear waterlogged slab including upper cuts");
  check(writesLog.prior.get(low.asLong())==wet && writesLog.prior.get(high.asLong())==wet,"record wet slab for road undo");
  check(farm.getBlockState(fixtures)==wetOther,"keep other wet fixtures");
  var old=new ServerLevel();var history=new CampaignRoadJournal();
  for(int x=0;x<=5;x++){
   old.world.put(new BlockPos(x,67,0),wet);
   if(x!=4)history.placed.put(BlockPos.asLong(x,66,0),Blocks.AIR.defaultBlockState());
  }
  for(int z:new int[]{-1,1}){
   old.world.put(new BlockPos(1,67,z),wet);
   history.placed.put(BlockPos.asLong(1,66,z),Blocks.AIR.defaultBlockState());
  }
  old.owned.add(BlockPos.asLong(2,67,0));history.placed.put(BlockPos.asLong(3,67,0),wet);
  for(int i=0;i<50;i++)newBuilder.clearOldBranches(old,graph,history,1);
  for(int z:new int[]{-1,1})check(old.getBlockState(new BlockPos(1,67,z)).isAir(),"resume same section "+z);
  for(int x=0;x<=5;x++)check(old.getBlockState(new BlockPos(x,67,0)).isAir()==(x==0||x==1||x==5),"old cut protection "+x);
  System.out.println("real RoadGround + RoadSection + RoadBuilder checks="+count+" PASS");
 }
}'''

def run(mutant=None):
    with tempfile.TemporaryDirectory(prefix='campaign-road-runtime-') as tmp:
        tmp=Path(tmp)
        files=[]
        for name,body in STUB.items():
            p=tmp/Path(name.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True);p.write_text('package '+name.rsplit('.',1)[0]+';'+body);files.append(p)
        base=ROOT/'src/main/java/com/yourname/radaraddon/campaign'
        ground=(base/'CampaignRoadGround.java').read_text()
        if mutant=='ground':ground=ground.replace('if (CampaignVillages.owns(level, pos)) return keep("kept campaign owned", s);','')
        if mutant=='floor-plant':
            assert '|| tallPlant(b)) y--;' in ground;ground=ground.replace('|| tallPlant(b)) y--;',') y--;')
        if mutant=='classify-plant':
            assert 'if (CampaignNatural.plant(s) || tallPlant(s)) return PLANT;' in ground;ground=ground.replace('if (CampaignNatural.plant(s) || tallPlant(s)) return PLANT;','if (CampaignNatural.plant(s)) return PLANT;')
        p=tmp/'CampaignRoadGround.java';p.write_text(ground);files.append(p)
        p=tmp/'CampaignNatural.java';p.write_text((base/'CampaignNatural.java').read_text());files.append(p)
        builder=(base/'CampaignRoadBuilder.java').read_text()
        if mutant=='builder':builder=builder.replace('if (CampaignVillages.owns(l, pos)) {','if (false) {')
        p=tmp/'CampaignRoadBuilder.java';p.write_text(builder);files.append(p)
        p=tmp/'RoadRuntimeCheck.java';p.write_text(HARNESS);files.append(p)
        files+=sorted((base/'road').glob('*.java'))
        subprocess.run(['javac','-encoding','UTF-8','-d',str(tmp/'classes'),*map(str,files)],check=True)
        return subprocess.run(['java','-cp',str(tmp/'classes'),PACKAGE+'.RoadRuntimeCheck'],capture_output=True,text=True)

def guard_mutation():
    with tempfile.TemporaryDirectory(prefix='campaign-road-guard-') as tmp:
        tmp=Path(tmp);core=ROOT/'src/main/java/com/yourname/radaraddon/campaign/road'
        guard=(core/'RoadPlanGuard.java').read_text().replace('return vertices == RoadGraph.signature(currentVertices) && Arrays.deepEquals(roots, sorted(currentRoots));','return true;')
        changed=tmp/'RoadPlanGuard.java';changed.write_text(guard)
        sources=[p for p in sorted(core.glob('*.java')) if p.name!='RoadPlanGuard.java']+[changed]
        sources+=sorted((ROOT/'tools/ai/road-tests').glob('*.java'))
        subprocess.run(['javac','-encoding','UTF-8','-d',str(tmp/'classes'),*map(str,sources)],check=True)
        result=subprocess.run(['java','-cp',str(tmp/'classes'),'RoadNodeBranchChecks','--check'],capture_output=True,text=True)
        assert result.returncode!=0 and 'async snapshot: unit seated while worker ran rejects stale result' in result.stdout,result.stdout+result.stderr

def main():
    base=ROOT/'src/main/java/com/yourname/radaraddon/campaign'
    roads=(base/'CampaignRoads.java').read_text();finish=roads[roads.index('private static void finishJob'):roads.index('static String rebuild')]
    assert finish.index('j.guard.accepts')<finish.index('rd.put('),'snapshot must be rechecked before result publication'
    assert 'REPLAN_REQUIRED[j.zone] = true' in finish and 'RoadPlanGuard.retryAt' in finish
    # RD-4 (user 11-02: built roads never change): a stale snapshot re-plans every unstarted edge against the new snapshot (no
    # unstarted old edge is reused); started edges stay as built
    assert 'REPLAN_REQUIRED[zone] && vs.size() >= 2) refresh' in roads,'stale snapshots re-plan every unstarted edge'
    refresh=roads[roads.index('static void refresh('):roads.index('\n    }\n',roads.index('static void refresh('))]
    assert 'RoadVerifier.retireUnstarted(previous, null, PARAMS)' in refresh,'refresh retires every unstarted edge before planning'
    builder=(base/'CampaignRoadBuilder.java').read_text();write=builder[builder.index('while (curIndex < curCount'):]
    assert write.index('CampaignVillages.owns(l, pos)')<write.index('journal.note('),'ownership recheck must precede every write'
    assert 'CampaignRoads.obstacle(l, zone, x, z)' in write and 'if (curOps == null) continue;' in write
    journal=(base/'CampaignRoadJournal.java').read_text();assert journal.count('if (CampaignVillages.owns(l, p) || mine == null')==3,'undo, teardown and RD-11 restore all preserve owned positions'
    result=run();print(result.stdout,end='');print(result.stderr,end='');assert result.returncode==0
    mutant=run('ground');assert mutant.returncode!=0 and 'owned natural dirt is protected' in mutant.stderr,mutant.stdout+mutant.stderr
    mutant=run('builder');assert mutant.returncode!=0 and 'actual builder protects ownership acquired after section preflight' in mutant.stderr,mutant.stdout+mutant.stderr
    mutant=run('floor-plant');assert mutant.returncode!=0 and 'the ground under a bamboo stalk' in mutant.stderr,mutant.stdout+mutant.stderr
    mutant=run('classify-plant');assert mutant.returncode!=0 and 'bamboo is a plant' in mutant.stderr,mutant.stdout+mutant.stderr
    guard_mutation()
    print('mutations caught: ownership-before-AIR, actual queued-write, RD-11 floor through bamboo, RD-11 bamboo a plant, async acceptance (5/5); acceptance/write/undo wiring assertions PASS')

if __name__=='__main__':main()
