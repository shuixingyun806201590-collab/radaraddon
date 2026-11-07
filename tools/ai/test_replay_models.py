"""Saved replay appearance: production server sampler, v4 writer/reader, delayed loaded-only geometry."""
from pathlib import Path
import subprocess
import tempfile
from test_munition_terrain import java_tools
from test_replay_record_glue import REAL, S, SRC, PKG

HARNESS = r'''
package com.yourname.radaraddon.observer.record;
import java.nio.file.*;import java.io.*;import java.util.*;
import com.yourname.radaraddon.observer.*;
import com.yourname.radaraddon.client.observer.replay.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
public class ModelChecks {
 static int checks;
 static void check(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static ReplayRecordHull hull(long id,int x,int nx){return new ReplayRecordHull(new ObserverFeedShip(id,x,10,28000000,x+nx,11,28000001,100,80,200,1,0,0,0,1,0,0,0,1),true,0,"test",3);}
 public static class Paint extends BlockEntity { public BlockState getMaterial(){BlockState s=new BlockState(false);s.id="minecraft:red_concrete";return s;} public String saveWithFullMetadata(){throw new AssertionError("arbitrary BE must never serialize");} }
 static List<ReplayRecordHull> sample(ReplayHullCapture capture,ServerLevel level,List<ReplayRecordHull> hulls){capture.beginTick();return capture.sample(level,hulls);}
 public static void main(String[] args)throws Exception{
  ServerLevel level=new ServerLevel("minecraft:overworld");VsPhysics.SHIPS.put(level,new ArrayList<>(List.of(new VsPhysics.Ship(7,100,80,200))));
  ReplayHullCapture cap=new ReplayHullCapture();ReplayRecordHull h=hull(7,28000000,32);level.live=false;
  check(sample(cap,level,List.of(h)).get(0).appearance()==null&&level.chunks.reads==0,"FakeLevel rejected before world reads");level.live=true;
  level.chunks.chunk.air=false;level.chunks.blocked=28000000/16+1;
  ReplayRecordHull part=h;
  for(int t=0;t<200;t++)part=sample(cap,level,List.of(h)).get(0);
  check(part.appearance()!=null&&part.appearance().cells().size()==16&&!part.appearance().complete(),"missing shipyard chunk does not starve loaded half");
  check(part.appearance().note().contains("未加载"),"missing appearance explained honestly");
  level.chunks.blocked=Integer.MIN_VALUE;
  ReplayRecordHull full=h;
  for(int t=0;t<40;t++)full=sample(cap,level,List.of(h)).get(0);
  check(full.appearance().cells().size()==32&&full.appearance().complete(),"late chunk after 200 ticks repairs all cells");
  Set<Integer> xs=new HashSet<>();for(var c:full.appearance().cells())xs.add(c.x());
  check(xs.size()==32&&xs.contains(0)&&xs.contains(31),"local cells remain unique at 2.8e7 shipyard origin");
  check(level.chunks.loads==0,"no chunk generation or forced load");
  long reads=level.chunks.reads;sample(cap,level,List.of(h));check(level.chunks.reads==reads,"finished hull not scanned again");
  ReplayRecordSegment seg=new ReplayRecordSegment("minecraft:overworld",0,0,0);
  byte[] f=seg.frame(0,List.of(full),List.of());Path dir=Files.createTempDirectory("replay-model-roundtrip");String name="minecraft_overworld-000.rarpl";
  try(OutputStream out=ReplayRecordStore.openFrames(dir,name)){out.write(f);}ReplayRecordStore.writeSegment(dir,name,seg.header("test"));
  ReplayBody saved=ReplayIO.read(dir.resolve(name)).bodies().get(0);
  check(saved.blocks().size()==32&&saved.appearanceComplete()&&saved.originOffset().x()==-16,"actual server capture writes saved model readable by existing v4 client");
  // Materials use the shared allowlist, without inventory/NBT serialization.
  ReplayHullCapture paint=new ReplayHullCapture();h=hull(7,28000000,1);level.chunks.chunk.solid.id="copyfoxies:copycat_slope";
  level.chunks.chunk.bes.put(new BlockPos(28000000,10,28000000),new Paint());
  ReplayRecordHull painted=h;for(int t=0;t<40;t++)painted=sample(paint,level,List.of(h)).get(0);
  check(painted.appearance().complete()&&painted.appearance().cells().get(0).materials().get("material").contains("red_concrete"),"Copyfox server material captured through exact getter");
  // Large model bounded by cell work and body block count, while geometry never changes the flight world.
  ReplayHullCapture large=new ReplayHullCapture();ReplayRecordHull big=hull(7,28000000,4096);
  level.chunks.chunk.solid.id="minecraft:iron_block";level.chunks.chunk.bes.clear();long before=level.chunks.reads;
  ReplayRecordHull last=sample(large,level,List.of(big)).get(0);
  check(level.chunks.reads-before<=ReplayRecordLimits.MODEL_CELLS_PER_TICK,"chunk lookup work bounded per sample");
  for(int t=0;t<200;t++)last=sample(large,level,List.of(big)).get(0);
  check(last.appearance().cells().size()==4096&&last.appearance().complete(),"wide aircraft geometry is progressively preserved");
  // Far AI has a pose only every 5th recording frame. Geometry still progresses through empty-pose frames.
  ReplayHullCapture sparse=new ReplayHullCapture();level.chunks.chunk.air=true;
  ReplayRecordHull aircraft=new ReplayRecordHull(new ObserverFeedShip(7,28000000,10,28000000,28000050,20,28000040,100,80,200,1,0,0,0,1,0,0,0,1),false,10000,"far",3);
  ReplayRecordHull sparseResult=aircraft;int poseFrames=0;
  for(int t=0;t<30;t++){
   List<ReplayRecordHull> input=t%5==0?List.of(aircraft):List.of();
   List<ReplayRecordHull> output=sample(sparse,level,input);
   check(output.size()==input.size(),"model progress cannot fabricate a far pose in intervening frame "+t);
   if(!output.isEmpty()){sparseResult=output.get(0);poseFrames++;}
  }
  check(poseFrames==6&&sparseResult.appearance().complete(),"20k-cell far aircraft finishes within 6s while pose cadence stays 1Hz");
  System.out.println("PASS replay models: "+checks+" sampler/codec cases (real VS game NOT_RUN)");
 }
}
'''

MUTATIONS = [
    ('observer/record/ReplayHullCapture.java', 'scan.dimension.equals(dimension) && !scan.done()', 'scan.dimension.equals(dimension) && hulls.stream().anyMatch(h -> h.id() == scan.id) && !scan.done()', 'tie-model-progress-to-pose-cadence'),
    ('observer/record/ReplayHullCapture.java', 'if (chunk == null) continue;', 'if (chunk == null) { s.progress[index] = total; s.doneChunks++; continue; }', 'forget-unloaded-chunk'),
    ('observer/record/ReplayRecordStore.java', 'if (b.appearance() != null) for', 'if (false) for', 'omit-saved-geometry'),
    ('observer/record/ReplayHullCapture.java', 'Map<String, String> materials = ReplayMaterialCapture.capture(state, chunk.getBlockEntities().get(pos));', 'Map<String, String> materials = Map.of();', 'drop-copyfox-paint'),
]

def run(mutation=None):
    javac, java=java_tools()
    with tempfile.TemporaryDirectory(prefix='replay-models-') as tmp:
        work=Path(tmp); source=work/'src'
        for name, text in S.items():
            if name=='net/minecraft/server/level/ServerLevel.java':
                text=text.replace('public long reads,loads;', 'public long reads,loads; public int blocked=Integer.MIN_VALUE;')
                text=text.replace('return available?chunk:null;', 'return available&&x!=blocked?chunk:null;')
            path=source/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text,encoding='utf-8')
        for path in REAL:
            text=path.read_text(encoding='utf-8'); key=path.relative_to(PKG).as_posix()
            if mutation and key==mutation[0]:
                assert mutation[1] in text, mutation
                text=text.replace(mutation[1],mutation[2],1)
            target=source/path.relative_to(SRC);target.parent.mkdir(parents=True,exist_ok=True);target.write_text(text,encoding='utf-8')
        (source/'ModelChecks.java').write_text(HARNESS,encoding='utf-8')
        result=subprocess.run([javac,'-encoding','UTF-8','-d',str(work/'classes'),*map(str,source.rglob('*.java'))],capture_output=True,text=True)
        if result.returncode: raise AssertionError(result.stdout+result.stderr)
        result=subprocess.run([java,'-cp',str(work/'classes'),'com.yourname.radaraddon.observer.record.ModelChecks'],capture_output=True,text=True)
        return result.returncode,result.stdout+result.stderr

def main():
    code,out=run();print(out.strip());assert code==0,out
    for mutation in MUTATIONS:
        code,out=run(mutation)
        assert code!=0 and ('AssertionError' in out or 'IOException' in out),mutation[3]+' survived or unrelated failure: '+out
        print('EXPECTED FAIL:',mutation[3],next((line for line in out.splitlines() if 'Exception' in line),'failed'))

if __name__=='__main__':main()
