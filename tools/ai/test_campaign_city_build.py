#!/usr/bin/env python3
"""CITY-3 build loop against a loaded-world API double (not a Forge runtime test): the real CampaignCityWork.write, the real
CampaignRoadJournal, the real CampaignRoadGround and a real CityPlan from the planner. Checks: every block written is journaled;
a block someone placed after the virtual run is skipped, never overwritten; a restart (new work, same plan, chunk cursors lost)
writes nothing twice; the journal survives save/load; undo restores the ground. Mutants must fail. Needs VILLAGE_TEST_CLASSPATH
(fastutil, as the other campaign harnesses)."""
import importlib.util, os, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PACKAGE = 'com.yourname.radaraddon.campaign'
spec = importlib.util.spec_from_file_location('road_runtime', ROOT / 'tools/ai/test_campaign_road_runtime.py')
rr = importlib.util.module_from_spec(spec)
spec.loader.exec_module(rr)
STUB = dict(rr.STUB)
for k in ('it.unimi.dsi.fastutil.longs.LongOpenHashSet', 'it.unimi.dsi.fastutil.ints.IntArrayList', PACKAGE + '.CampaignRoadJournal'):
    STUB.pop(k, None)                                     # the real fastutil and the real journal
STUB['net.minecraft.world.level.block.Block'] = STUB['net.minecraft.world.level.block.Block'].replace(
    'public final String id;',
    'public final String id;static final java.util.List<net.minecraft.world.level.block.state.BlockState> IDS=new java.util.ArrayList<>();'
    'public static int getId(net.minecraft.world.level.block.state.BlockState s){int i=IDS.indexOf(s);if(i<0){IDS.add(s);i=IDS.size()-1;}return i;}'
    'public static net.minecraft.world.level.block.state.BlockState stateById(int i){return i>=0&&i<IDS.size()?IDS.get(i):null;}')
# block states are singletons in Minecraft (== compares them); the road double made a new one per call
assert 'public net.minecraft.world.level.block.state.BlockState defaultBlockState(){return new net.minecraft.world.level.block.state.BlockState(this);}' in STUB['net.minecraft.world.level.block.Block']
STUB['net.minecraft.world.level.block.Block'] = STUB['net.minecraft.world.level.block.Block'].replace(
    'public net.minecraft.world.level.block.state.BlockState defaultBlockState(){return new net.minecraft.world.level.block.state.BlockState(this);}',
    'private net.minecraft.world.level.block.state.BlockState def;public net.minecraft.world.level.block.state.BlockState defaultBlockState(){if(def==null)def=new net.minecraft.world.level.block.state.BlockState(this);return def;}')
STUB['net.minecraft.core.BlockPos'] = STUB['net.minecraft.core.BlockPos'].replace(
    'public MutableBlockPos set(int x,int y,int z){',
    'public MutableBlockPos set(long k){return set((int)(k>>38),(int)(k<<52>>52),(int)(k<<26>>38));}public MutableBlockPos set(int x,int y,int z){')
STUB['net.minecraft.server.level.ServerLevel'] = STUB['net.minecraft.server.level.ServerLevel'].replace(
    'public int reads,', 'public net.minecraft.server.MinecraftServer server=new net.minecraft.server.MinecraftServer();public net.minecraft.server.MinecraftServer getServer(){return server;}public int reads,')
STUB['com.yourname.radaraddon.RadarAddonMod'] = '''public class RadarAddonMod{public static final Log LOGGER=new Log();public static class Log{public void info(String s,Object... a){}public void warn(String s,Object... a){}}}'''
# CITY-15 reshape (neighbour shapes of panes, walls, stairs): the classes it asks for, and a Block that keeps a state as it is
for k in ('CrossCollisionBlock', 'WallBlock', 'StairBlock'):
    STUB['net.minecraft.world.level.block.' + k] = 'public class ' + k + ' extends Block{public ' + k + '(){super("' + k.lower() + '");}}'
STUB['net.minecraft.world.level.block.Block'] = STUB['net.minecraft.world.level.block.Block'].replace('public final String id;', 'public final String id;public static net.minecraft.world.level.block.state.BlockState updateFromNeighbourShapes(net.minecraft.world.level.block.state.BlockState s,Object level,Object pos){return s;}', 1)
STUB[PACKAGE + '.CampaignRailBlocks'] = '''final class CampaignRailBlocks{static void bind(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s,com.yourname.radaraddon.campaign.city.CityPlan plan){}static boolean curve(net.minecraft.server.level.ServerLevel l,double[] c){return true;}}'''
# JRN-1: the journal's file names its states (CampaignStateNames, tested by test_campaign_state_names.py); here a stand-in
STUB[PACKAGE + '.CampaignStateNames'] = '''final class CampaignStateNames{static final class Out{private final java.util.Map<Integer,Integer> m=new java.util.HashMap<>();private final java.util.List<Integer> ids=new java.util.ArrayList<>();int index(int id){if(id<0)return -1;return m.computeIfAbsent(id,k->{ids.add(k);return ids.size()-1;});}void write(java.io.DataOutputStream o)throws java.io.IOException{o.writeInt(ids.size());for(int i:ids)o.writeUTF("#"+i);}}static int[] read(java.io.DataInputStream in)throws java.io.IOException{int n=in.readInt();int[] r=new int[n];for(int i=0;i<n;i++)r[i]=Integer.parseInt(in.readUTF().substring(1));return r;}static int at(int[] p,int i)throws java.io.IOException{return i<0?-1:p[i];}}'''
STUB['net.minecraft.server.MinecraftServer'] = '''public class MinecraftServer{public static java.nio.file.Path root;public java.nio.file.Path getWorldPath(Object r){return root;}}'''
STUB['net.minecraft.world.level.storage.LevelResource'] = '''public class LevelResource{public static final Object ROOT=new Object();}'''

HARNESS = r'''package com.yourname.radaraddon.campaign;
import com.yourname.radaraddon.campaign.city.*;
import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.BlockState;
import java.util.*;
public class CityBuildCheck {
 static int count;static void check(boolean ok,String why){count++;if(!ok)throw new AssertionError(why);}
 static final Map<String,BlockState> STATES=new HashMap<>();
 static BlockState state(String id){return STATES.computeIfAbsent(id,k->k.equals(CityPlan.AIR)?Blocks.AIR.defaultBlockState():new Block(k).defaultBlockState());}
 static BlockState initial(BlockPos p){return p.getY()<65?Blocks.DIRT.defaultBlockState():Blocks.AIR.defaultBlockState();}
 public static void main(String[] a) throws Exception {
  CityParams p=new CityParams();p.radius=36;p.branchSteps=8;
  CityTerrain flat=new CityTerrain(){public int ground(int x,int z){return 64;}public int water(int x,int z){return Integer.MIN_VALUE;}public int seaLevel(){return 63;}};
  CityPlan plan=CityPlanner.plan(flat,p,0,0,Math.PI,5);
  check(plan.size()>1000,"a real plan to build ("+plan.size()+" blocks)");
  ServerLevel l=new ServerLevel();
  CampaignRoadGround ground=new CampaignRoadGround(l);
  CampaignRoadJournal j=new CampaignRoadJournal(100);
  CampaignCityWork w=new CampaignCityWork();w.unpack(plan);
  // someone builds on one planned position after the virtual run: a block the probe keeps (owned by a village)
  int pick=plan.size()/2;int[] at=new int[3];int[] k={0};
  plan.forEach((x,y,z,id)->{if(k[0]++==pick){at[0]=x;at[1]=y;at[2]=z;}});
  BlockPos theirs=new BlockPos(at[0],at[1],at[2]);
  BlockState theirBlock=new Block("player:crate").defaultBlockState();
  l.world.put(theirs,theirBlock);l.owned.add(theirs.asLong());
  // CITY-36: the land's own block (a rock) where a nature tree's trunk begins: the trunk is not begun, nor gone on with higher up
  check(!plan.nature.isEmpty(),"the plan has nature round the town ("+plan.nature.size()+" columns)");
  int[] foot=null;
  for(int i=0;i<w.ox.length&&foot==null;i++){String id=plan.palette.get(w.oid[i]);if(w.soft[i]&&id.contains("_log")&&!String.valueOf(plan.get(w.ox[i],w.oy[i]-1,w.oz[i])).contains("_log"))foot=new int[]{w.ox[i],w.oy[i],w.oz[i]};}
  check(foot!=null,"a nature tree's trunk in the plan");
  final int[] ft=foot;
  BlockPos footPos=new BlockPos(foot[0],foot[1],foot[2]);
  BlockState rock=new Block("land:rock").defaultBlockState();
  l.world.put(footPos,rock);
  java.util.function.Function<BlockPos,BlockState> expected=q->{
   BlockState want=state(plan.get(q.getX(),q.getY(),q.getZ()));
   if(q.getX()==ft[0]&&q.getZ()==ft[2]&&q.getY()>=ft[1]&&CampaignCityFelling.log(want))return q.getY()==ft[1]?rock:initial(q);
   if(plan.nature.contains(CityPlan.cell(q.getX(),q.getZ()))&&!CampaignCityWork.takes(initial(q),want))return initial(q);
   return want;};
  int changed=0;boolean[] done={false};
  for(long c:w.byChunk.keySet()){int n;do{n=w.write(l,j,ground,c,500,i->state(plan.palette.get(i)),done,new java.util.HashSet<>());changed+=n;}while(!done[0]);}
  int[] wrong={0},journaled={0};
  plan.forEach((x,y,z,id)->{BlockPos q=new BlockPos(x,y,z);if(q.equals(theirs))return;BlockState want=expected.apply(q),now=l.getBlockState(q);if(now!=want)wrong[0]++;if(want!=initial(q)&&want!=rock&&j.placed.get(q.asLong())!=Block.getId(want))journaled[0]++;});
  check(wrong[0]==0,"every planned block is in place ("+wrong[0]+" not)");
  int[] trunk={0},softIn={0};
  plan.forEach((x,y,z,id)->{if(x==ft[0]&&z==ft[2]&&y>ft[1]&&id.contains("_log")&&(!l.getBlockState(new BlockPos(x,y,z)).isAir()||j.placed.containsKey(new BlockPos(x,y,z).asLong())))trunk[0]++;
   if(plan.nature.contains(CityPlan.cell(x,z))&&l.getBlockState(new BlockPos(x,y,z))==state(id)&&state(id)!=initial(new BlockPos(x,y,z)))softIn[0]++;});
  check(l.getBlockState(footPos)==rock&&!j.placed.containsKey(footPos.asLong())&&trunk[0]==0,"CITY-36 nature written softly: the land's own block where a trunk begins stays, the trunk goes no higher ("+trunk[0]+" logs over it)");
  check(softIn[0]>100,"CITY-36 the nature round the town written where the land is open ("+softIn[0]+" blocks)");
  check(journaled[0]==0&&j.size()==changed,"every block written is journaled ("+journaled[0]+" missing, journal "+j.size()+" vs written "+changed+")");
  check(l.getBlockState(theirs)==theirBlock&&l.ownedWrites==0&&!j.placed.containsKey(theirs.asLong()),"a block someone placed after the virtual run is left alone and not journaled");
  int[] need={0};plan.forEach((x,y,z,id)->{BlockPos q=new BlockPos(x,y,z);if(!q.equals(theirs)&&expected.apply(q)!=initial(q)&&expected.apply(q)!=rock)need[0]++;});
  check(changed==need[0],"a block already as planned is kept, not written or journaled ("+changed+" written, "+need[0]+" needed)");
  // restart: a new work from the same plan, every chunk cursor back at 0
  int before=l.writes;CampaignCityWork again=new CampaignCityWork();again.unpack(plan);int rewrote=0;
  for(long c:again.byChunk.keySet()){do{rewrote+=again.write(l,j,ground,c,500,i->state(plan.palette.get(i)),done,new java.util.HashSet<>());}while(!done[0]);}
  check(rewrote==0&&l.writes==before,"a restart re-running every chunk writes nothing twice ("+rewrote+")");
  // the journal outlives a restart
  java.nio.file.Path dir=java.nio.file.Files.createTempDirectory("city-journal");net.minecraft.server.MinecraftServer.root=dir;
  j.dirty=true;j.save(l.getServer());CampaignRoadJournal j2=new CampaignRoadJournal(100);j2.load(l);
  check(j2.size()==j.size(),"the journal survives save and load ("+j2.size()+" of "+j.size()+")");
  // undo puts the ground back, leaves their block
  int guard=0;while(j2.size()>0&&guard++<10000)j2.undo(l,4096);
  int[] left={0};
  plan.forEach((x,y,z,id)->{BlockPos q=new BlockPos(x,y,z);if(q.equals(theirs)||q.equals(footPos))return;if(l.getBlockState(q)!=initial(q)){if(left[0]<5)System.err.println("left "+x+","+y+","+z+" now "+l.getBlockState(q).getBlock().id+" want "+id+" initial "+initial(q).getBlock().id+" journaled "+j.placed.containsKey(q.asLong()));left[0]++;}});
  check(j2.size()==0&&left[0]==0,"undo restores every changed block ("+left[0]+" left)");
  check(l.getBlockState(theirs)==theirBlock,"undo leaves the block someone placed");
  System.out.println("real CityWork + RoadJournal + RoadGround checks="+count+" PASS");
 }
}'''


def run(mutant=None):
    cp = os.environ.get('VILLAGE_TEST_CLASSPATH', '')
    if not cp:
        print('SKIP: set VILLAGE_TEST_CLASSPATH (fastutil)')
        return None
    with tempfile.TemporaryDirectory(prefix='campaign-city-build-') as tmp:
        tmp = Path(tmp)
        files = []
        for name, body in STUB.items():
            p = tmp / Path(name.replace('.', '/') + '.java'); p.parent.mkdir(parents=True, exist_ok=True); p.write_text('package ' + name.rsplit('.', 1)[0] + ';' + body); files.append(p)
        base = ROOT / 'src/main/java/com/yourname/radaraddon/campaign'
        for n in ('CampaignRoadGround', 'CampaignNatural', 'CampaignRoadJournal', 'CampaignFileWriter', 'CampaignCityFelling', 'CampaignCityFellLevel', 'CampaignCityFellWorld'):
            p = tmp / (n + '.java'); p.write_text((base / (n + '.java')).read_text()); files.append(p)
        work = (base / 'CampaignCityWork.java').read_text()
        if mutant == 'keep': work = work.replace('if (ground.classify(ox[i], oy[i], oz[i]) == RoadGroundProbe.KEEP && !CampaignRoads.placedByRoads(l, pos, l.getBlockState(pos))) continue;', '')
        if mutant == 'rewrite': work = work.replace('if (cur == want) {', 'if (false) {')
        if mutant == 'hard-nature': work = work.replace('if (soft[i] && cur != want) {', 'if (false) {')
        if mutant == 'journal': work = work.replace('            journal.note(pos.immutable(), cur, want);\n            if (l.setBlock(pos, want, FLAGS)) {', '            if (l.setBlock(pos, want, FLAGS)) {')
        assert mutant is None or work != (base / 'CampaignCityWork.java').read_text(), 'mutant ' + mutant + ' changed nothing: its pattern is stale'
        p = tmp / 'CampaignCityWork.java'; p.write_text(work); files.append(p)
        p = tmp / 'CityBuildCheck.java'; p.write_text(HARNESS); files.append(p)
        files += sorted((base / 'road').glob('*.java')) + sorted((base / 'city').glob('*.java')) + sorted((base / 'rail').glob('*.java'))
        subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-cp', cp, '-d', str(tmp / 'classes'), *map(str, files)], check=True)
        res = str(ROOT / 'src/main/resources')                   # CITY-6 on: the house templates the planner reads
        return subprocess.run(['java', '-cp', str(tmp / 'classes') + os.pathsep + res + os.pathsep + cp, PACKAGE + '.CityBuildCheck'], capture_output=True, text=True)


def main():
    r = run()
    if r is None: return 0
    sys.stdout.write(r.stdout); sys.stderr.write(r.stderr)
    if r.returncode != 0: return 1
    caught = 0
    for m, expect in (('keep', 'left alone'), ('rewrite', 'already as planned'), ('journal', 'journaled'), ('hard-nature', 'in place')):
        x = run(m)
        ok = x.returncode != 0 and expect in x.stderr
        print(('PASS' if ok else 'FAIL') + ' mutant caught: ' + m)
        caught += ok
    print('mutants caught %d/4' % caught)
    return 0 if caught == 4 else 1


if __name__ == '__main__':
    sys.exit(main())
