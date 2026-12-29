#!/usr/bin/env python3
"""Real CampaignScars restore paths with a village-ownership boundary and two mutation guards."""
from pathlib import Path
import tempfile, subprocess, os
ROOT=Path(__file__).resolve().parents[2]
from campaign_village_test_support import java_environment
JDK,CP=java_environment([('it.unimi.dsi','fastutil')])
STUB={
'net.minecraft.world.level.block.Blocks':'''public class Blocks{public static final Block AIR=Block.of("air"),STONE_BRICKS=Block.of("bricks");}''',
'com.yourname.radaraddon.campaign.CampaignGroundTanks':'''class CampaignGroundTanks{static boolean on;static boolean enabled(CampaignSavedData d){return on;}}''',
'com.yourname.radaraddon.campaign.CampaignBases':'''class CampaignBases{static final int FOUNDATION_DEPTH=8;}''',
'net.minecraft.core.BlockPos':'''public class BlockPos {protected int x,y,z;public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}public long asLong(){return ((long)(x&0x3ffffff)<<38)|((long)(z&0x3ffffff)<<12)|(y&4095);}public static int getX(long p){return (int)(p>>38);}public static int getY(long p){return (int)(p<<52>>52);}public static int getZ(long p){return (int)(p<<26>>38);}public static BlockPos of(long p){return new BlockPos(getX(p),getY(p),getZ(p));}
public BlockPos offset(int a,int b,int c){return new BlockPos(x+a,y+b,z+c);}
public static java.util.List<BlockPos> betweenClosed(BlockPos a,BlockPos b){
 var result=new java.util.ArrayList<BlockPos>();
 for(int x=a.x;x<=b.x;x++)for(int y=a.y;y<=b.y;y++)for(int z=a.z;z<=b.z;z++)result.add(new BlockPos(x,y,z));
 return result;
}
public static class MutableBlockPos extends BlockPos{public MutableBlockPos(){super(0,0,0);}public MutableBlockPos set(long p){x=getX(p);y=getY(p);z=getZ(p);return this;}}}''',
'net.minecraft.world.level.ChunkPos':'''public class ChunkPos {public static long asLong(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}public static int getX(long p){return (int)(p>>32);}public static int getZ(long p){return (int)p;}}''',
'net.minecraft.world.level.Level':'''public class Level {public static final Object OVERWORLD=new Object();}''',
'net.minecraft.world.phys.Vec3':'''public record Vec3(double x,double y,double z){}'''.replace('record Vec3(double x,double y,double z){}','class Vec3 {public final double x,y,z;public Vec3(double a,double b,double c){x=a;y=b;z=c;}}'),
'net.minecraft.tags.BlockTags':'''public class BlockTags {public static final String FIRE="fire";}''',
'net.minecraft.world.level.block.Block':'''import java.util.*;import net.minecraft.world.level.block.state.BlockState;public class Block {public static final int UPDATE_CLIENTS=2;public final String name;public Block(){this("unknown");}public Block(String n){name=n;}private static final Map<String,Block> blocks=new HashMap<>();private static final List<BlockState> states=new ArrayList<>();public BlockState defaultBlockState(){return new BlockState(name);}
public static Block of(String n){if(n.equals("t72"))return com.yourname.radaraddon.RadarAddonMod.CAMPAIGN_T72.get();return blocks.computeIfAbsent(n,Block::new);}public static int getId(BlockState s){int i=states.indexOf(s);if(i<0){i=states.size();states.add(s);}return i;}public static BlockState stateById(int i){return states.get(i);}}''',
'net.minecraft.world.level.block.state.BlockState':'''public record BlockState(String name){public boolean isAir(){return name.equals("air");}public boolean is(net.minecraft.world.level.block.Block b){return getBlock()==b;}public boolean is(String s){return name.contains(s);}public net.minecraft.world.level.block.Block getBlock(){return net.minecraft.world.level.block.Block.of(name);}public Fluid getFluidState(){return new Fluid(!name.equals("water"));}public record Fluid(boolean isEmpty){}}''',
'net.minecraft.world.level.storage.LevelResource':'''public class LevelResource {public static final Object ROOT=new Object();}''',
'net.minecraft.server.MinecraftServer':'''public class MinecraftServer {public java.nio.file.Path getWorldPath(Object o){return java.nio.file.Path.of(System.getProperty("world"));}}''',
'net.minecraft.server.level.ServerLevel':'''import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.state.BlockState;public class ServerLevel extends net.minecraft.world.level.Level {public final Map<Long,BlockState> states=new HashMap<>();public final Set<Long> owned=new HashSet<>();public final com.yourname.radaraddon.campaign.CampaignSavedData data=new com.yourname.radaraddon.campaign.CampaignSavedData();public boolean loaded=true;public long time=40;public Object dimension(){return OVERWORLD;}public net.minecraft.server.MinecraftServer getServer(){return new net.minecraft.server.MinecraftServer();}public long getGameTime(){return time;}public Source getChunkSource(){return new Source();}public class Source{public Object getChunkNow(int x,int z){return loaded?new Object():null;}}public BlockState getBlockState(BlockPos p){return states.getOrDefault(p.asLong(),new BlockState("air"));}public boolean setBlock(BlockPos p,BlockState b,int f){states.put(p.asLong(),b);return true;}}''',
'net.minecraftforge.event.TickEvent':'''public class TickEvent {public enum Phase {END,START}public static class LevelTickEvent {public Phase phase=Phase.END;public Object level;public LevelTickEvent(Object l){level=l;}}}''',
'net.minecraftforge.event.level.LevelEvent':'''public class LevelEvent {public record Save(Object getLevel){}}''',
'net.minecraftforge.event.server.ServerStoppedEvent':'''public class ServerStoppedEvent{}''',
'net.minecraftforge.eventbus.api.SubscribeEvent':'''public @interface SubscribeEvent {}''',
'net.minecraftforge.fml.common.Mod':'''public @interface Mod {public @interface EventBusSubscriber {String modid();}}''',
'com.yourname.radaraddon.RadarAddonMod':'''public class RadarAddonMod {
public static final java.util.function.Supplier<net.minecraft.world.level.block.Block> CAMPAIGN_T72=com.yourname.radaraddon.campaign.CampaignVehicleBlock::new;public static final Log LOGGER=new Log();public static class Log{public void warn(String s,Object...o){throw new AssertionError(s);}}}''',
'com.yourname.radaraddon.campaign.CampaignProtection':'''public class CampaignProtection {public static boolean active(net.minecraft.server.level.ServerLevel l){return true;}}''',
'com.yourname.radaraddon.campaign.CampaignVillages':'''public class CampaignVillages {public static boolean owns(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.owned.contains(p.asLong());}}''',
'com.yourname.radaraddon.campaign.CampaignKind':'''public enum CampaignKind {RADAR,COMMAND,ARMOR,T72,TOR,GEPARD;public boolean mobile(){return false;}}''',
'com.yourname.radaraddon.campaign.CampaignNode':'''public class CampaignNode {public String type="PAC";public boolean strike(){return type.equals("STRIKE");}public boolean depot(){return type.equals("DEPOT");}public final java.util.Map<net.minecraft.core.BlockPos,Integer> blocks=new java.util.HashMap<>();public int id;public boolean placed=true;}''',
'com.yourname.radaraddon.campaign.CampaignUnit':'''public class CampaignUnit {public int group;public int node=1;public CampaignKind kind=CampaignKind.COMMAND;public boolean retired;public net.minecraft.world.phys.Vec3 pos=new net.minecraft.world.phys.Vec3(0,64,0);public boolean alive(){return true;}}''',
'com.yourname.radaraddon.campaign.CampaignSavedData':'''public class CampaignSavedData {public void setDirty(){}public final java.util.Map<Integer,CampaignNode> nodes=new java.util.HashMap<>();public final java.util.Map<Integer,CampaignUnit> units=new java.util.HashMap<>();public static CampaignSavedData get(net.minecraft.server.level.ServerLevel l){return l.data;}}''',
'com.yourname.radaraddon.campaign.CampaignVehicleBlock':'''public class CampaignVehicleBlock extends net.minecraft.world.level.block.Block{public CampaignVehicleBlock(){super("t72");}public CampaignKind kind=CampaignKind.T72;}''',
'com.yourname.radaraddon.fleet.FleetPartBlock':'''public class FleetPartBlock extends net.minecraft.world.level.block.Block{}''',
'com.yourname.radaraddon.fleet.FleetLauncherBlock':'''public class FleetLauncherBlock extends net.minecraft.world.level.block.Block{}''',
}
STUB['com.yourname.radaraddon.campaign.CampaignStateNames']='''final class CampaignStateNames{static final class Out{private final java.util.Map<Integer,Integer> m=new java.util.HashMap<>();private final java.util.List<Integer> ids=new java.util.ArrayList<>();int index(int id){if(id<0)return -1;return m.computeIfAbsent(id,k->{ids.add(k);return ids.size()-1;});}void write(java.io.DataOutputStream o)throws java.io.IOException{o.writeInt(ids.size());for(int i:ids)o.writeUTF("#"+i);}}static int[] read(java.io.DataInputStream in)throws java.io.IOException{int n=in.readInt();int[] r=new int[n];for(int i=0;i<n;i++)r[i]=Integer.parseInt(in.readUTF().substring(1));return r;}static int at(int[] p,int i)throws java.io.IOException{return i<0?-1:p[i];}}'''   # JRN-1 stand-in (test_campaign_state_names.py tests the real one)
HARNESS='''package com.yourname.radaraddon.campaign;
import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.block.state.BlockState;import net.minecraftforge.event.TickEvent;
public class ScarHarness {
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 static ServerLevel level(){CampaignScars.stopped(null);ServerLevel l=new ServerLevel();CampaignNode n=new CampaignNode();n.id=1;l.data.nodes.put(1,n);l.data.units.put(1,new CampaignUnit());CampaignScars.tick(new TickEvent.LevelTickEvent(l));return l;}
 static void tick(ServerLevel l){l.time=45;CampaignScars.tick(new TickEvent.LevelTickEvent(l));}
 public static void main(String[]args){
  BlockPos p=new BlockPos(3,66,3);BlockState house=new BlockState("planks"),air=new BlockState("air"),dirt=new BlockState("dirt");
  ServerLevel l=level();l.setBlock(p,house,2);l.owned.add(p.asLong());CampaignScars.noteBreak(l,p,house);check(CampaignScars.status().startsWith("地形记录 0 格"),"village explosion not journaled");l.setBlock(p,air,2);CampaignScars.healAround(l,l.data,l.data.nodes.get(1),l.data.units.get(1));tick(l);check(l.getBlockState(p).isAir(),"owned destroyed house not healed");CampaignScars.retire(l,1);tick(l);check(l.getBlockState(p).isAir(),"owned destroyed house not restored at retirement");
  l=level();CampaignScars.noteBreak(l,p,house);l.setBlock(p,air,2);CampaignScars.retire(l,1);l.owned.add(p.asLong());tick(l);check(l.getBlockState(p).isAir(),"queued old scar cannot resurrect newer house");
  l=level();CampaignScars.noteBreak(l,p,dirt);l.setBlock(p,air,2);CampaignScars.healAround(l,l.data,l.data.nodes.get(1),l.data.units.get(1));tick(l);check(l.getBlockState(p).equals(dirt),"normal weapon crater still heals");
  l=level();CampaignScars.noteBreak(l,p,dirt);l.setBlock(p,air,2);CampaignScars.retire(l,1);tick(l);check(l.getBlockState(p).equals(dirt),"normal node retirement still restores");
  l=level();CampaignScars.noteBreak(l,p,dirt);BlockState player=new BlockState("player_build");l.setBlock(p,player,2);CampaignScars.retire(l,1);tick(l);check(l.getBlockState(p).equals(player),"player block retained");
  l=level();
  var tank=new BlockState("t72");var bricks=new BlockState("bricks");var water=new BlockState("water");
  var node=l.data.nodes.get(1);var u=l.data.units.get(1);u.kind=CampaignKind.ARMOR;
  node.blocks.put(p,1);l.setBlock(p,tank,2);
  CampaignScars.notePrior(l,1,p,air);CampaignScars.notePlaced(l,1,p,tank);
  for(int dx=-4;dx<=4;dx++)for(int dz=-3;dz<=3;dz++)for(int dy=-9;dy<0;dy++){
    var f=p.offset(dx,dy,dz);l.setBlock(f,bricks,2);
    if(dx==1 && dy==-1)continue;
    CampaignScars.notePrior(l,1,f,water);CampaignScars.notePlaced(l,1,f,bricks);
  }
  l.setBlock(p.offset(-2,-1,2),player,2);
  l.owned.add(p.offset(-2,-2,2).asLong());
  CampaignScars.removeStaticTanks(l,l.data);CampaignScars.removeStaticTanks(l,l.data);
  check(node.blocks.isEmpty() && l.getBlockState(p).equals(tank),"unbind before budgeted cleanup");
  l.loaded=false;tick(l);
  check(l.getBlockState(p).equals(tank),"do not write unloaded pad");
  CampaignScars.save(new net.minecraftforge.event.level.LevelEvent.Save(l));
  CampaignScars.stopped(null);
  l.loaded=true;
  CampaignScars.removeStaticTanks(l,l.data);tick(l);
  check(l.getBlockState(p).isAir(),"old tank deleted after queue reload");
  check(l.getBlockState(p.offset(-3,-8,3)).equals(water),"deep foundation restored");
  check(l.getBlockState(p.offset(1,-1,2)).equals(bricks),"unjournaled brick retained");
  check(l.getBlockState(p.offset(-4,-1,2)).equals(bricks) && l.getBlockState(p.offset(-2,-9,2)).equals(bricks),"pad bounds");
  check(l.getBlockState(p.offset(-2,-1,2)).equals(player) && l.getBlockState(p.offset(-2,-2,2)).equals(bricks),"newer build retained");
  CampaignScars.save(new net.minecraftforge.event.level.LevelEvent.Save(l));
  l=level();l.data.units.get(1).kind=CampaignKind.ARMOR;l.data.nodes.get(1).blocks.put(p,1);
  l.setBlock(p,tank,2);l.setBlock(p.offset(0,-1,0),bricks,2);
  CampaignScars.removeStaticTanks(l,l.data);tick(l);
  check(l.getBlockState(p).isAir() && l.getBlockState(p.offset(0,-1,0)).equals(bricks),"no journal fallback");
  l=level();l.setBlock(p,tank,2);
  CampaignScars.notePrior(l,1,p,air);CampaignScars.notePlaced(l,1,p,tank);
  CampaignScars.removeStaticTanks(l,l.data);tick(l);
  check(l.getBlockState(p).isAir(),"journal-only orphan removed");
  node=l.data.nodes.get(1);l.data.units.get(1).kind=CampaignKind.ARMOR;
  check(CampaignVehicles.missing(l.data,node)==1,"fresh node needs only anti-air");
  var aa=new CampaignUnit();aa.kind=CampaignKind.TOR;l.data.units.put(2,aa);
  check(CampaignVehicles.missing(l.data,node)==0,"no static tank backfill");
  CampaignGroundTanks.on=true;
  l.data.units.get(1).group=-60000;
  check(CampaignVehicles.missing(l.data,node)==2,"siege tank cannot fill mobile guard group");
  l.data.units.get(1).group=0;
  check(CampaignVehicles.missing(l.data,node)==0,"no duplicates");
  CampaignGroundTanks.on=false;l.data.units.clear();
  for(String type:new String[]{"DEPOT","STRIKE"}){
   node.type=type;check(CampaignVehicles.missing(l.data,node)==0,"no empty-node retries");
  }
  System.out.println("PASS T-72 removal, 7x7x8 restoration, no-journal fallback and protection");
  System.out.println("PASS real CampaignScars explosion/heal/retire/queued restore paths");
 }
}'''

def run():
 with tempfile.TemporaryDirectory(prefix='scars-review-') as temp:
  tmp=Path(temp);src=tmp/'src';out=tmp/'out';pkg=Path('com/yourname/radaraddon/campaign')
  for name,body in STUB.items():
   p=src/(name.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True);p.write_text('package '+name.rsplit('.',1)[0]+';\n'+body)
  for n in ['CampaignScars','CampaignScar','CampaignScarBatch']:
   (src/pkg/(n+'.java')).write_text((ROOT/'src/main/java'/pkg/(n+'.java')).read_text())
  vehicles=(ROOT/'src/main/java'/pkg/'CampaignVehicles.java').read_text(encoding='utf8')
  node=vehicles[vehicles.index('    static boolean nodeTank('):vehicles.index('    /** Reconcile')]
  roles=vehicles[vehicles.index('    private static int missing('):vehicles.index('    static void ensure(')].replace('private static int missing','static int missing')
  (src/pkg/'CampaignVehicles.java').write_text('package com.yourname.radaraddon.campaign; class CampaignVehicles{'+node+roles+'}')
  (src/pkg/'ScarHarness.java').write_text(HARNESS)
  production=(src/pkg/'CampaignScars.java').read_text()
  for case,remove in [('production',None),('mutation_noteBreak','if (CampaignVillages.owns(l,p)) return;'),('mutation_apply','if (CampaignVillages.owns(l,p)) continue;')]:
   (src/pkg/'CampaignScars.java').write_text(production if remove is None else production.replace(remove,''))
   r=subprocess.run([str(JDK/'bin/javac'),'-proc:none','-encoding','UTF-8','-cp',CP,'-d',str(out),*map(str,src.rglob('*.java'))],text=True,capture_output=True)
   if r.returncode:print(r.stderr);raise SystemExit(r.returncode)
   r=subprocess.run([str(JDK/'bin/java'),'-Dworld='+str(tmp/case),'-cp',str(out)+os.pathsep+CP,'com.yourname.radaraddon.campaign.ScarHarness'],text=True,capture_output=True)
   print(case,r.returncode,r.stdout.strip(),r.stderr.strip())
   assert (r.returncode==0)==(remove is None),case
if __name__=='__main__':run()
