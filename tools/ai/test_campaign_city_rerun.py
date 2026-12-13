#!/usr/bin/env python3
"""CITY-4 A-tier economy review (2026-11-02): what the build loop does with a block a player MINED after the city put it there.
Same double as test_campaign_city_build.py (real CampaignCityWork.write, real CampaignRoadJournal, real CampaignRoadGround, a real
plan), with small stand-ins for fastutil's Long2IntOpenHashMap so it runs on the fastutil-min jar gradle ships
(VILLAGE_TEST_CLASSPATH must hold a fastutil jar with LongOpenHashSet and IntArrayList; the full jar works too).

Checks (the invariant the review asks for is the last one; it FAILS on the code as reviewed and documents the hole):
 1. mined while the chunk's cursor has passed it (same session): not placed again;
 2. undo after mining: the mined cell is left as it is (air), nothing restored there;
 3. a restart (chunk cursors lost, chunk not yet in doneChunks) re-runs the chunk: the mined block IS placed again on the code as
    reviewed → "HOLE". The mitigation the review proposes (a write-once rule: a position the journal already holds is never written
    again) turns this into a pass.
Exit 0 when the hole is closed, 1 while it is open. fix/city4-fixtures (M2) closed it; the "once" mutant takes the rule out
and must fail check 3."""
import importlib.util, os, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PACKAGE = 'com.yourname.radaraddon.campaign'
spec = importlib.util.spec_from_file_location('city_build', ROOT / 'tools/ai/test_campaign_city_build.py')
cb = importlib.util.module_from_spec(spec)
spec.loader.exec_module(cb)
STUB = dict(cb.STUB)
# fastutil-min (gradle's) lacks Long2IntOpenHashMap: a stand-in with the journal's API (default return value, long keys, entry set)
STUB['it.unimi.dsi.fastutil.longs.Long2IntMap'] = '''public interface Long2IntMap{record Entry(long k,int v){public long getLongKey(){return k;}public int getIntValue(){return v;}}}'''
STUB['it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap'] = '''public class Long2IntOpenHashMap{public Long2IntOpenHashMap(){} public Long2IntOpenHashMap(int n){} private final java.util.LinkedHashMap<Long,Integer> m=new java.util.LinkedHashMap<>();private int def;
public void defaultReturnValue(int d){def=d;}public int get(long k){Integer v=m.get(k);return v==null?def:v;}public int put(long k,int v){Integer o=m.put(k,v);return o==null?def:o;}
public int putIfAbsent(long k,int v){Integer o=m.putIfAbsent(k,v);return o==null?def:o;}public int remove(long k){Integer o=m.remove(k);return o==null?def:o;}
public boolean containsKey(long k){return m.containsKey(k);}public int size(){return m.size();}public boolean isEmpty(){return m.isEmpty();}public KeySet keySet(){return new KeySet();}
public class KeySet extends java.util.AbstractSet<Long>{public int size(){return m.size();}public boolean contains(Object o){return m.containsKey(o);}public Iter iterator(){return new Iter();}public long[] toLongArray(){long[] a=new long[m.size()];int i=0;for(long k:m.keySet())a[i++]=k;return a;}}
public class Iter implements java.util.Iterator<Long>{final java.util.Iterator<Long> it=new java.util.ArrayList<>(m.keySet()).iterator();public boolean hasNext(){return it.hasNext();}public Long next(){return it.next();}public long nextLong(){return it.next();}}
public java.util.Set<Long2IntMap.Entry> long2IntEntrySet(){java.util.LinkedHashSet<Long2IntMap.Entry> s=new java.util.LinkedHashSet<>();for(var e:m.entrySet())s.add(new Long2IntMap.Entry(e.getKey(),e.getValue()));return s;}}'''

HARNESS = r'''package com.yourname.radaraddon.campaign;
import com.yourname.radaraddon.campaign.city.*;
import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.BlockState;
import java.util.*;
public class CityRerunCheck {
 static int count;static void check(boolean ok,String why){count++;if(!ok)throw new AssertionError(why);}
 static final Map<String,BlockState> STATES=new HashMap<>();
 static BlockState state(String id){return STATES.computeIfAbsent(id,k->k.equals(CityPlan.AIR)?Blocks.AIR.defaultBlockState():new Block(k).defaultBlockState());}
 static BlockState initial(BlockPos p){return p.getY()<65?Blocks.DIRT.defaultBlockState():Blocks.AIR.defaultBlockState();}
 static void buildAll(CampaignCityWork w,ServerLevel l,CampaignRoadJournal j,CampaignRoadGround g,CityPlan plan){boolean[] done={false};for(long c:w.byChunk.keySet()){do{w.write(l,j,g,c,500,i->state(plan.palette.get(i)),done,new java.util.HashSet<>());}while(!done[0]);}}
 public static void main(String[] a) throws Exception {
  CityParams p=new CityParams();p.radius=36;p.branchSteps=8;
  CityTerrain flat=new CityTerrain(){public int ground(int x,int z){return 64;}public int water(int x,int z){return Integer.MIN_VALUE;}public int seaLevel(){return 63;}};
  CityPlan plan=CityPlanner.plan(flat,p,0,0,Math.PI,5);
  check(plan.size()>1000,"a real plan to build ("+plan.size()+" blocks)");
  ServerLevel l=new ServerLevel();CampaignRoadGround ground=new CampaignRoadGround(l);CampaignRoadJournal j=new CampaignRoadJournal(100);
  // a planted "valuable" block (stands in for a CBC cannon part): the first lantern post the plan writes, so it is a block the plan
  // puts in the air above ground (mining it leaves air, which the probe calls free ground)
  int[] at=new int[3];boolean[] got={false};
  plan.forEach((x,y,z,id)->{if(!got[0]&&y>=66&&!id.equals(CityPlan.AIR)){at[0]=x;at[1]=y;at[2]=z;got[0]=true;}});
  check(got[0],"a planned block above ground to mine");
  BlockPos mined=new BlockPos(at[0],at[1],at[2]);BlockState want=state(plan.get(at[0],at[1],at[2]));
  long chunk=net.minecraft.world.level.ChunkPos.asLong(at[0]>>4,at[2]>>4);
  // 1. same session: the chunk is written with a small budget; once the block is down the player mines it; the chunk goes on
  CampaignCityWork w=new CampaignCityWork();w.unpack(plan);boolean[] done={false};
  int guard=0;while(l.getBlockState(mined)!=want&&guard++<100000)w.write(l,j,ground,chunk,8,i->state(plan.palette.get(i)),done,new java.util.HashSet<>());
  check(l.getBlockState(mined)==want&&j.placed.containsKey(mined.asLong()),"the block was placed and journaled");
  l.world.put(mined,Blocks.AIR.defaultBlockState());   // mined: air (a player's pickaxe leaves no block entity, nothing owned)
  int before=l.writes;while(!done[0])w.write(l,j,ground,chunk,8,i->state(plan.palette.get(i)),done,new java.util.HashSet<>());
  check(l.getBlockState(mined).isAir(),"same session: the chunk's cursor has passed the mined block, it is not placed again");
  for(long c:w.byChunk.keySet())if(c!=chunk){do{w.write(l,j,ground,c,500,i->state(plan.palette.get(i)),done,new java.util.HashSet<>());}while(!done[0]);}
  // 2. undo after mining: the mined cell is left as it is
  CampaignRoadJournal j2=new CampaignRoadJournal(100);
  java.nio.file.Path dir=java.nio.file.Files.createTempDirectory("city-journal");net.minecraft.server.MinecraftServer.root=dir;j.dirty=true;j.save(l.getServer());j2.load(l);
  ServerLevel copy=new ServerLevel();copy.world.putAll(l.world);
  guard=0;while(j2.size()>0&&guard++<10000)j2.undo(copy,4096);
  check(copy.getBlockState(mined).isAir()&&!j2.placed.containsKey(mined.asLong()),"undo leaves the mined cell as it is (air), restores nothing there");
  // 3. restart with the chunk not yet in doneChunks (crash or the save unit not written yet): cursors lost, the chunk re-run
  CampaignCityWork again=new CampaignCityWork();again.unpack(plan);
  int writes=l.writes;do{again.write(l,j,ground,chunk,500,i->state(plan.palette.get(i)),done,new java.util.HashSet<>());}while(!done[0]);
  int rewrote=l.writes-writes;
  System.out.println("restart re-run of the chunk: "+rewrote+" block(s) written; mined cell now "+(l.getBlockState(mined).isAir()?"air":l.getBlockState(mined).getBlock().id));
  check(rewrote==0&&l.getBlockState(mined).isAir(),"HOLE: a restart re-run places the mined block again ("+rewrote+" written)");
  System.out.println("real CityWork + RoadJournal + RoadGround rerun checks="+count+" PASS");
 }
}'''


def run(mutant=None):
    cp = os.environ.get('VILLAGE_TEST_CLASSPATH', '')
    if not cp:
        print('SKIP: set VILLAGE_TEST_CLASSPATH (fastutil, the gradle fastutil-min jar is enough)')
        return None
    with tempfile.TemporaryDirectory(prefix='campaign-city-rerun-') as tmp:
        tmp = Path(tmp)
        files = []
        for name, body in STUB.items():
            p = tmp / Path(name.replace('.', '/') + '.java'); p.parent.mkdir(parents=True, exist_ok=True); p.write_text('package ' + name.rsplit('.', 1)[0] + ';' + body); files.append(p)
        base = ROOT / 'src/main/java/com/yourname/radaraddon/campaign'
        for n in ('CampaignRoadGround', 'CampaignNatural', 'CampaignRoadJournal', 'CampaignFileWriter', 'CampaignCityWork', 'CampaignCityFelling', 'CampaignCityFellLevel', 'CampaignCityFellWorld'):
            src = (base / (n + '.java')).read_text()
            if mutant == 'once' and n == 'CampaignCityWork':   # M2 taken out: the restart re-run must fail again
                line = 'if (journal.placed.containsKey(pos.asLong())) continue;'
                assert line in src; src = src.replace(line, '')
            p = tmp / (n + '.java'); p.write_text(src); files.append(p)
        p = tmp / 'CityRerunCheck.java'; p.write_text(HARNESS); files.append(p)
        files += sorted((base / 'road').glob('*.java')) + sorted((base / 'city').glob('*.java')) + sorted((base / 'rail').glob('*.java'))
        subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-cp', cp, '-d', str(tmp / 'classes'), *map(str, files)], check=True)
        res = str(ROOT / 'src/main/resources')                   # CITY-6 on: the house templates the planner reads
        return subprocess.run(['java', '-cp', str(tmp / 'classes') + os.pathsep + res + os.pathsep + cp, PACKAGE + '.CityRerunCheck'], capture_output=True, text=True)


def main():
    r = run()
    if r is None: return 0
    sys.stdout.write(r.stdout); sys.stderr.write(r.stderr)
    if r.returncode != 0: return 1
    # fix/city4-fixtures (M2 done): without the write-once rule the hole must show again
    x = run('once')
    ok = x.returncode != 0 and 'HOLE' in x.stderr
    print(('PASS' if ok else 'FAIL') + ' mutant caught: once (write-once rule taken out)')
    return 0 if ok else 1


if __name__ == '__main__':
    sys.exit(main())
