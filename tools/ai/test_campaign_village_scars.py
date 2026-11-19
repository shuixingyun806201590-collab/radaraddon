#!/usr/bin/env python3
"""Real CampaignScars restore paths with a village-ownership boundary and two mutation guards."""
from pathlib import Path
import tempfile, subprocess, os
ROOT=Path(__file__).resolve().parents[2]
from campaign_village_test_support import java_environment
JDK,CP=java_environment([('it.unimi.dsi','fastutil')])
STUB={
'net.minecraft.core.BlockPos':'''public class BlockPos {protected int x,y,z;public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}public long asLong(){return ((long)(x&0x3ffffff)<<38)|((long)(z&0x3ffffff)<<12)|(y&4095);}public static int getX(long p){return (int)(p>>38);}public static int getY(long p){return (int)(p<<52>>52);}public static int getZ(long p){return (int)(p<<26>>38);}public static class MutableBlockPos extends BlockPos{public MutableBlockPos(){super(0,0,0);}public MutableBlockPos set(long p){x=getX(p);y=getY(p);z=getZ(p);return this;}}}''',
'net.minecraft.world.level.ChunkPos':'''public class ChunkPos {public static long asLong(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}public static int getX(long p){return (int)(p>>32);}public static int getZ(long p){return (int)p;}}''',
'net.minecraft.world.level.Level':'''public class Level {public static final Object OVERWORLD=new Object();}''',
'net.minecraft.world.phys.Vec3':'''public record Vec3(double x,double y,double z){}'''.replace('record Vec3(double x,double y,double z){}','class Vec3 {public final double x,y,z;public Vec3(double a,double b,double c){x=a;y=b;z=c;}}'),
'net.minecraft.tags.BlockTags':'''public class BlockTags {public static final String FIRE="fire";}''',
'net.minecraft.world.level.block.Block':'''import java.util.*;import net.minecraft.world.level.block.state.BlockState;public class Block {public static final int UPDATE_CLIENTS=2;public final String name;public Block(){this("unknown");}public Block(String n){name=n;}private static final Map<String,Block> blocks=new HashMap<>();private static final List<BlockState> states=new ArrayList<>();public static Block of(String n){return blocks.computeIfAbsent(n,Block::new);}public static int getId(BlockState s){int i=states.indexOf(s);if(i<0){i=states.size();states.add(s);}return i;}public static BlockState stateById(int i){return states.get(i);}}''',
'net.minecraft.world.level.block.state.BlockState':'''public record BlockState(String name){public boolean isAir(){return name.equals("air");}public boolean is(String s){return name.contains(s);}public net.minecraft.world.level.block.Block getBlock(){return net.minecraft.world.level.block.Block.of(name);}public Fluid getFluidState(){return new Fluid(!name.equals("water"));}public record Fluid(boolean isEmpty){}}''',
'net.minecraft.world.level.storage.LevelResource':'''public class LevelResource {public static final Object ROOT=new Object();}''',
'net.minecraft.server.MinecraftServer':'''public class MinecraftServer {public java.nio.file.Path getWorldPath(Object o){return java.nio.file.Path.of(System.getProperty("world"));}}''',
'net.minecraft.server.level.ServerLevel':'''import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.state.BlockState;public class ServerLevel extends net.minecraft.world.level.Level {public final Map<Long,BlockState> states=new HashMap<>();public final Set<Long> owned=new HashSet<>();public final com.yourname.radaraddon.campaign.CampaignSavedData data=new com.yourname.radaraddon.campaign.CampaignSavedData();public long time=40;public Object dimension(){return OVERWORLD;}public net.minecraft.server.MinecraftServer getServer(){return new net.minecraft.server.MinecraftServer();}public long getGameTime(){return time;}public Source getChunkSource(){return new Source();}public static class Source{public Object getChunkNow(int x,int z){return new Object();}}public BlockState getBlockState(BlockPos p){return states.getOrDefault(p.asLong(),new BlockState("air"));}public boolean setBlock(BlockPos p,BlockState b,int f){states.put(p.asLong(),b);return true;}}''',
'net.minecraftforge.event.TickEvent':'''public class TickEvent {public enum Phase {END,START}public static class LevelTickEvent {public Phase phase=Phase.END;public Object level;public LevelTickEvent(Object l){level=l;}}}''',
'net.minecraftforge.event.level.LevelEvent':'''public class LevelEvent {public static class Save {public Object getLevel(){return null;}}}''',
'net.minecraftforge.event.server.ServerStoppedEvent':'''public class ServerStoppedEvent{}''',
'net.minecraftforge.eventbus.api.SubscribeEvent':'''public @interface SubscribeEvent {}''',
'net.minecraftforge.fml.common.Mod':'''public @interface Mod {public @interface EventBusSubscriber {String modid();}}''',
'com.yourname.radaraddon.RadarAddonMod':'''public class RadarAddonMod {public static final Log LOGGER=new Log();public static class Log{public void warn(String s,Object...o){throw new AssertionError(s);}}}''',
'com.yourname.radaraddon.campaign.CampaignProtection':'''public class CampaignProtection {public static boolean active(net.minecraft.server.level.ServerLevel l){return true;}}''',
'com.yourname.radaraddon.campaign.CampaignVillages':'''public class CampaignVillages {public static boolean owns(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.owned.contains(p.asLong());}}''',
'com.yourname.radaraddon.campaign.CampaignKind':'''public enum CampaignKind {RADAR,COMMAND;public boolean mobile(){return false;}}''',
'com.yourname.radaraddon.campaign.CampaignNode':'''public class CampaignNode {public int id;public boolean placed=true;}''',
'com.yourname.radaraddon.campaign.CampaignUnit':'''public class CampaignUnit {public int node=1;public CampaignKind kind=CampaignKind.COMMAND;public boolean retired;public net.minecraft.world.phys.Vec3 pos=new net.minecraft.world.phys.Vec3(0,64,0);public boolean alive(){return true;}}''',
'com.yourname.radaraddon.campaign.CampaignSavedData':'''public class CampaignSavedData {public final java.util.Map<Integer,CampaignNode> nodes=new java.util.HashMap<>();public final java.util.Map<Integer,CampaignUnit> units=new java.util.HashMap<>();public static CampaignSavedData get(net.minecraft.server.level.ServerLevel l){return l.data;}}''',
'com.yourname.radaraddon.campaign.CampaignVehicleBlock':'''public class CampaignVehicleBlock extends net.minecraft.world.level.block.Block{}''',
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
  (src/pkg/'ScarHarness.java').write_text(HARNESS)
  production=(src/pkg/'CampaignScars.java').read_text()
  for case,remove in [('production',None),('mutation_noteBreak','if (CampaignVillages.owns(l,p)) return;'),('mutation_apply','if (CampaignVillages.owns(l,p)) continue;')]:
   (src/pkg/'CampaignScars.java').write_text(production if remove is None else production.replace(remove,''))
   r=subprocess.run([str(JDK/'bin/javac'),'-proc:none','-encoding','UTF-8','-cp',CP,'-d',str(out),*map(str,src.rglob('*.java'))],text=True,capture_output=True)
   if r.returncode:print(r.stderr);raise SystemExit(r.returncode)
   r=subprocess.run([str(JDK/'bin/java'),'-Dworld='+str(tmp/'world'),'-cp',str(out)+os.pathsep+CP,'com.yourname.radaraddon.campaign.ScarHarness'],text=True,capture_output=True)
   print(case,r.returncode,r.stdout.strip(),r.stderr.strip())
   assert (r.returncode==0)==(remove is None),case
if __name__=='__main__':run()
