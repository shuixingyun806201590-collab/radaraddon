"""Block language core: catalog, codec, compiler diagnostics, VM tick semantics, builtin modules.
Compiles the real deadlystrike/v2 and v2/blocks sources (they have no Minecraft dependency).
This does not certify the editor screen, the unit controller or in-game behaviour.
"""
from pathlib import Path
import os, shutil, subprocess, tempfile

ROOT = Path(__file__).resolve().parents[2]
V2 = ROOT / 'src/main/java/com/yourname/radaraddon/deadlystrike/v2'
BLOCKS = ROOT / 'src/main/resources/data/radaraddon/ai_v2/blocks'
JDK = Path('C:/Program Files/BellSoft/LibericaJDK-17/bin')

def tool(name):
    for exe in (JDK / (name + '.exe'), Path(os.environ.get('JAVA_HOME', '')) / 'bin' / name):
        if exe.is_file():
            return str(exe)
    return shutil.which(name) or name

HARNESS = r'''
package com.yourname.radaraddon.deadlystrike.v2.blocks;
import com.yourname.radaraddon.deadlystrike.v2.*;
import java.nio.file.*;import java.util.*;
public class BlocksTest {
 static int n;static void check(boolean v,String m){n++;if(!v)throw new AssertionError(m);}
 static final class Sense implements DsBlockSense {
  long t;final Map<String,Boolean> f=new HashMap<>();final Map<String,Double> v=new HashMap<>();
  public long gameTime(){return t;}
  public Boolean flag(String k){return f.get(k);}
  public double value(String k){return v.getOrDefault(k,Double.NaN);}
 }
 static DsBlock b(String id,String type){return DsBlock.fresh(id,type);}
 static DsBlockPlan plan(DsBlockProgram p){var r=DsBlockCompiler.compile(p);if(!r.ok())throw new AssertionError("compile "+r.diagnostics);return r.plan;}
 static boolean has(DsBlockProgram p,String code){return DsBlockCompiler.compile(p).diagnostics.stream().anyMatch(d->d.code.equals(code));}
 static boolean fails(DsBlockProgram p,String code){var r=DsBlockCompiler.compile(p);return !r.ok()&&r.diagnostics.stream().anyMatch(d->d.error&&d.code.equals(code));}
 static List<DsBlockEmit> run(DsBlockPlan p,DsBlockVmState s,Sense x,boolean accept){
  var e=DsBlockVm.tick(p,s,x);for(var m:e)DsBlockVm.settle(p,s,m,accept);return e;}
 static DsBlockProgram file(String dir,String name)throws Exception{return DsBlockCodec.decode(Files.readString(Path.of(dir,name)));}

 public static void main(String[] a)throws Exception{
  // Catalog: every default is valid, so a dropped block never starts red.
  Set<String> ids=new HashSet<>();
  for(var s:DsBlockCatalog.all()){
   check(ids.add(s.id),"unique "+s.id);
   for(var p:s.params)check(p.problem(p.defaultValue)==null,"default valid "+s.id+"."+p.key);
   if(s.shape==DsBlockShape.HAT)check(s.param("priority")!=null,"hat importance "+s.id);
   if(s.shape==DsBlockShape.STATEMENT&&!DsBlockCatalog.CONTROL.equals(s.category)&&!DsBlockCatalog.MEMORY.equals(s.category))check(s.action!=null,"action kind "+s.id);
  }
  check(DsBlockCatalog.all().size()>=45,"catalog size");

  // Codec.
  var prog=new DsBlockProgram().stack(b("s1","on_tick"),
    b("b1","if_else").when("cond",b("c1","and").when("a",b("c2","range_lt").set("dist","250")).when("b",b("c3","not").when("a",b("c4","missile_inbound"))))
     .add("then",b("a1","turn").set("dir","LEFT").set("deg","45")).add("else",b("a2","rtb")));
  String text=DsBlockCodec.encode(prog);
  check(text.equals(DsBlockCodec.encode(DsBlockCodec.decode(text))),"roundtrip canonical");
  check(DsBlockCodec.decode("X1\n[]")==null,"header");
  check(DsBlockCodec.decode("B1\n[(on_tick#s1 priority=30;)]")==null,"bad char");
  check(DsBlockCodec.decode("B1\n[(on_tick#s1 priority=30)")==null,"unbalanced");
  check(DsBlockCodec.decode("B1\n[(on_tick#s1 priority=30 priority=40)]")==null,"dup field");
  check(DsBlockCodec.decode("B1\n[(on_tick#s1#2)]")==null,"bad head");
  StringBuilder deep=new StringBuilder("B1\n[(on_tick#s0) ");for(int i=0;i<30;i++)deep.append("(if#i"+i+" :then [");for(int i=0;i<30;i++)deep.append("])");deep.append("]");
  check(DsBlockCodec.decode(deep.toString())==null,"parse depth bound");
  StringBuilder many=new StringBuilder("B1\n[(on_tick#s0)");for(int i=0;i<600;i++)many.append(" (rtb#r"+i+")");many.append("]");
  check(DsBlockCodec.decode(many.toString())==null,"block count bound");
  check(DsBlockCodec.decode("B1\n"+"x".repeat(70000))==null,"text bound");
  check(DsBlockCodec.number(3.0).equals("3")&&DsBlockCodec.number(0.25).equals("0.25")&&DsBlockCodec.number(-64).equals("-64"),"number text");

  // Compiler: each mistake names a block and a code; warnings do not block.
  check(fails(new DsBlockProgram().stack(b("x","rtb")),"NO_EVENT"),"first must be event");
  check(fails(new DsBlockProgram().stack(b("s","on_tick"),b("h","on_tick")),"EVENT_INSIDE"),"event inside");
  check(fails(new DsBlockProgram().stack(b("s","on_tick"),b("c","missile_inbound")),"CONDITION_AS_STEP"),"condition as step");
  check(fails(new DsBlockProgram().stack(b("s","on_tick"),b("i","if").add("then",b("r","rtb"))),"EMPTY_SOCKET"),"empty socket");
  check(fails(new DsBlockProgram().stack(b("s","on_tick"),b("i","if").when("cond",b("r","rtb"))),"NOT_A_CONDITION"),"statement in socket");
  check(fails(new DsBlockProgram().stack(b("s","on_tick"),b("t","turn").set("deg","400")),"BAD_FIELD"),"range");
  check(fails(new DsBlockProgram().stack(b("s","on_tick"),b("t","turn").set("dir","UP")),"BAD_FIELD"),"choice");
  check(fails(new DsBlockProgram().stack(b("s","on_tick"),b("v","set_var").set("var","Bad Name")),"BAD_FIELD"),"var name");
  check(fails(new DsBlockProgram().stack(b("s","on_tick"),new DsBlock("u","teleport")),"UNKNOWN_BLOCK"),"unknown block");
  check(fails(new DsBlockProgram().stack(b("s","on_tick"),b("r","rtb").set("speed","9")),"UNKNOWN_FIELD"),"unknown field");
  check(fails(new DsBlockProgram().stack(b("s","on_tick"),b("r","rtb").add("then",b("q","rtb"))),"UNKNOWN_SOCKET"),"unknown socket");
  check(fails(new DsBlockProgram().stack(b("s","on_tick"),b("r","rtb"),b("r","loiter")),"DUP_ID"),"dup id");
  DsBlock nest=b("n0","if").when("cond",b("nc0","missile_inbound"));DsBlock cur=nest;
  for(int i=1;i<10;i++){DsBlock in=b("n"+i,"if").when("cond",b("nc"+i,"missile_inbound"));cur.add("then",in);cur=in;}
  check(fails(new DsBlockProgram().stack(b("s","on_tick"),nest),"TOO_DEEP"),"nesting");
  var quiet=DsBlockCompiler.compile(new DsBlockProgram().stack(b("s","on_tick"),b("w","wait")));
  check(quiet.ok()&&has(new DsBlockProgram().stack(b("s","on_tick"),b("w","wait")),"NO_ACTION"),"warning only");

  var x=new Sense();
  // if/else and unknown: unknown range is not "less than".
  var pIf=plan(prog);var st=new DsBlockVmState();
  x.t=0;var e=run(pIf,st,x,true);check(e.size()==1&&e.get(0).kind==DsActionKind.GRAPH_RTB,"unknown range takes else");
  x.t=1;x.v.put("RANGE",100.0);x.f.put("INBOUND",false);e=run(pIf,st,x,true);
  check(e.size()==1&&e.get(0).kind==DsActionKind.GRAPH_TURN&&e.get(0).arg==-45&&e.get(0).priority==30,"then branch, left is negative");
  // NOT of unknown stays unknown.
  x.t=2;x.f.remove("INBOUND");st=new DsBlockVmState();e=run(pIf,st,x,true);check(e.get(0).kind==DsActionKind.GRAPH_RTB,"not(unknown) is not true");

  // Held turn: 60 degrees -> 10 ticks, only granted ticks count.
  var pTurn=plan(new DsBlockProgram().stack(b("s","on_tick"),b("t","turn").set("deg","60"),b("r","rtb")));
  st=new DsBlockVmState();x=new Sense();
  x.t=100;e=run(pTurn,st,x,true);check(e.size()==1&&!e.get(0).continuing,"turn starts");
  int held=0;for(long t=101;t<110;t++){x.t=t;e=run(pTurn,st,x,true);if(e.size()==1&&e.get(0).continuing&&e.get(0).kind==DsActionKind.GRAPH_TURN)held++;}
  check(held==9,"held 9 more ticks: "+held);
  x.t=110;e=run(pTurn,st,x,true);check(e.get(0).kind==DsActionKind.GRAPH_RTB,"then next block");
  st=new DsBlockVmState();x.t=200;run(pTurn,st,x,true);x.t=201;run(pTurn,st,x,false);x.t=202;run(pTurn,st,x,false);
  int more=0;for(long t=203;t<230;t++){x.t=t;e=run(pTurn,st,x,true);if(e.get(0).kind==DsActionKind.GRAPH_TURN)more++;else break;}
  check(more==9,"two denied hold ticks extend the turn: "+more);

  // Denied action rewinds and asks again: climb only while still low.
  var pClimb=plan(new DsBlockProgram().stack(b("s","on_tick"),b("i","if").when("cond",b("c","alt_lt").set("alt","80")).add("then",b("k","climb"))));
  st=new DsBlockVmState();x=new Sense();x.t=0;x.v.put("ALTITUDE",50.0);
  e=run(pClimb,st,x,false);check(e.size()==1&&e.get(0).kind==DsActionKind.GRAPH_CLIMB,"climb requested");
  x.t=1;x.v.put("ALTITUDE",120.0);e=run(pClimb,st,x,true);check(e.isEmpty(),"denied climb is re-asked, not replayed");
  // Unsettled behaves as denied.
  st=new DsBlockVmState();x.t=10;x.v.put("ALTITUDE",50.0);DsBlockVm.tick(pClimb,st,x);
  x.t=11;x.v.put("ALTITUDE",120.0);check(DsBlockVm.tick(pClimb,st,x).isEmpty(),"unsettled is denied");

  // Memory writes are undone with a denied action, kept with a granted one.
  var pMem=plan(new DsBlockProgram().stack(b("s","on_tick"),b("v","change_var").set("var","shots").set("value","1"),b("g","nose_gun"),b("w","wait").set("sec","10")));
  st=new DsBlockVmState();x=new Sense();x.t=0;run(pMem,st,x,false);check(st.var("shots")==0,"denied undoes memory");
  x.t=1;run(pMem,st,x,true);check(st.var("shots")==1,"granted keeps memory");

  // Wait does not hold the airframe.
  var pWait=plan(new DsBlockProgram().stack(b("s","on_tick"),b("w","wait").set("sec","1"),b("r","rtb")));
  st=new DsBlockVmState();x=new Sense();int quietTicks=0;
  for(long t=0;t<20;t++){x.t=t;if(run(pWait,st,x,true).isEmpty())quietTicks++;}
  x.t=20;e=run(pWait,st,x,true);check(quietTicks==20&&e.size()==1&&e.get(0).kind==DsActionKind.GRAPH_RTB,"wait 1s then act");

  // Event stops and restarts when its condition goes away.
  var pAir=plan(new DsBlockProgram().stack(b("s","on_air_target"),b("w","wait").set("sec","5"),b("e","engage")));
  st=new DsBlockVmState();x=new Sense();x.f.put("HAS_AIR",true);x.t=0;run(pAir,st,x,true);check(st.pc(0)==1,"waiting");
  x.t=1;x.f.put("HAS_AIR",false);run(pAir,st,x,true);check(st.pc(0)==0,"target lost resets");
  x.t=2;x.f.put("HAS_AIR",null);run(pAir,st,x,true);check(st.pc(0)==0,"unknown target does not run");

  // Loop without action: one pass per tick, never spins, exits on its condition.
  var pLoop=plan(new DsBlockProgram().stack(b("s","on_tick"),
    b("l","repeat_until").add("do",b("v","change_var").set("var","k").set("value","1")).when("until",b("c","var_gt").set("var","k").set("value","3")),b("r","rtb")));
  st=new DsBlockVmState();x=new Sense();List<DsBlockEmit> last=List.of();
  for(long t=0;t<3;t++){x.t=t;last=run(pLoop,st,x,true);check(last.isEmpty()&&st.var("k")==t+1,"one pass per tick "+t);}
  // The condition is checked after each pass: the 4th pass makes k>3 and falls through in the same tick.
  x.t=3;last=run(pLoop,st,x,true);check(st.var("k")==4&&last.size()==1&&last.get(0).kind==DsActionKind.GRAPH_RTB,"loop exits");

  // Same tick twice: same answer, no extra work.
  st=new DsBlockVmState();x=new Sense();x.t=50;var once=DsBlockVm.tick(pMem,st,x);var twice=DsBlockVm.tick(pMem,st,x);
  check(once==twice&&st.var("shots")==1,"idempotent tick");

  // Budget: a long stack yields instead of hogging the tick and resumes next tick.
  DsBlockProgram big=new DsBlockProgram();List<DsBlock> rows=new ArrayList<>();rows.add(b("s","on_tick"));
  for(int i=0;i<300;i++)rows.add(b("v"+i,"set_var").set("var","z").set("value",""+i));rows.add(b("r","rtb"));
  big.stacks.add(rows);var pBig=plan(big);st=new DsBlockVmState();x=new Sense();
  x.t=0;check(run(pBig,st,x,true).isEmpty()&&st.pc(0)==DsBlockVm.STACK_STEPS,"stack budget");
  x.t=1;e=run(pBig,st,x,true);check(e.size()==1&&st.var("z")==299,"resumes");

  // Stacks: one request each per tick, importance from the event block.
  var pTwo=plan(new DsBlockProgram().stack(b("s1","on_tick").set("priority","20"),b("r","loiter")).stack(b("s2","on_threat"),b("f","flare")));
  st=new DsBlockVmState();x=new Sense();x.t=0;x.f.put("INBOUND",true);e=run(pTwo,st,x,true);
  check(e.size()==2&&e.stream().anyMatch(m->m.priority==90&&m.kind==DsActionKind.COUNTERMEASURE)&&e.stream().anyMatch(m->m.priority==20),"two stacks");
  check(e.stream().filter(m->m.kind==DsActionKind.COUNTERMEASURE).findFirst().get().resources.equals(List.of("COUNTERMEASURE:CHAFF")),"resources");

  // Saved state: cursor survives, a changed program resets cursors but keeps memory.
  st=new DsBlockVmState();x=new Sense();x.t=0;run(pWait,st,x,true);var saved=DsBlockVmState.load(st.save());
  x.t=5;check(DsBlockVm.tick(pWait,saved,x).isEmpty()&&saved.pc(0)==1,"restored wait keeps waiting");
  x.t=20;check(DsBlockVm.tick(pWait,saved,x).size()==1,"restored wait ends on time");
  var stM=new DsBlockVmState();x.t=0;run(pMem,stM,x,true);var moved=DsBlockVmState.load(stM.save());
  x.t=1;run(pWait,moved,x,true);check(moved.var("shots")==1&&moved.pc(0)==1,"new plan resets cursor, keeps memory");
  check(DsBlockVmState.load("S1|x|a=NaN|").var("a")==0,"bad memory rejected");
  check(DsBlockVmState.load("garbage").pc(0)==-1,"garbage is fresh");

  // Builtin modules compile and compose: bomber with gun self-defence and countermeasures.
  String dir=a[0];
  var bomb=file(dir,"bombing_run.blk");var gun=file(dir,"gun_attack.blk");var cm=file(dir,"countermeasure.blk");
  for(var p:List.of(bomb,gun,cm,file(dir,"tail_gun.blk"),file(dir,"fox2.blk"),file(dir,"aam_far.blk"),file(dir,"bvr.blk"),file(dir,"agm.blk"),file(dir,"heli_gun.blk")))check(p!=null&&DsBlockCompiler.compile(p).ok(),"builtin compiles");
  var all=new DsBlockProgram();all.stacks.addAll(bomb.stacks);all.stacks.addAll(gun.stacks);all.stacks.addAll(cm.stacks);
  var pAll=plan(all);st=new DsBlockVmState();x=new Sense();
  x.t=0;x.f.put("HAS_GROUND",true);x.f.put("RELEASE_POINT",false);x.f.put("HAS_AIR",false);x.f.put("INBOUND",false);
  e=run(pAll,st,x,true);check(e.size()==1&&e.get(0).kind==DsActionKind.FLIGHT_MANEUVER&&"GROUND".equals(e.get(0).target),"cruise to ground");
  x.t=1;x.f.put("HAS_AIR",true);x.v.put("RANGE",500.0);x.f.put("NOSE_ON",false);x.f.put("GUN_READY",true);
  e=run(pAll,st,x,true);check(e.stream().anyMatch(m->m.kind==DsActionKind.FLIGHT_MANEUVER&&m.priority==60&&"AIR".equals(m.target)),"gun stack asks to face threat");
  x.t=20;x.f.put("NOSE_ON",true);e=run(pAll,st,x,true);check(e.stream().anyMatch(m->m.kind==DsActionKind.NOSE_GUN_BURST),"fires when aligned and ready");
  x.t=21;x.f.put("GUN_READY",false);x.f.put("NOSE_ON",true);e=run(pAll,st,x,true);check(e.stream().noneMatch(m->m.kind==DsActionKind.NOSE_GUN_BURST),"no gun, no shot");
  x.t=40;x.f.put("HAS_AIR",false);x.f.put("RELEASE_POINT",true);e=run(pAll,st,x,true);check(e.stream().anyMatch(m->m.kind==DsActionKind.BOMB_RELEASE),"release");

  // Adapter from the existing V2 snapshot.
  var ground=new DsTargetRef("minecraft:overworld","SURFACE","G",5,true,false);
  var snap=new DsSituationSnapshot(5,"minecraft:overworld",ground,null,true,false,false,true,true,Integer.MIN_VALUE,0,0,0,false,Double.NaN,70,false,false);
  var sense=new DsSnapshotSense(snap);
  check(Boolean.TRUE.equals(sense.flag("HAS_GROUND"))&&Boolean.FALSE.equals(sense.flag("HAS_AIR")),"targets");
  check(Boolean.TRUE.equals(sense.flag("GUN_READY")),"unmeasured ammo with a gun is ready");
  var emptyGun=new DsSituationSnapshot(6,"minecraft:overworld",ground,null,true,false,false,true,true,0,0,0,0,false,Double.NaN,70,false,false);
  var loadedGun=new DsSituationSnapshot(7,"minecraft:overworld",ground,null,true,false,false,true,true,3,0,0,0,false,Double.NaN,70,false,false);
  check(Boolean.FALSE.equals(new DsSnapshotSense(emptyGun).flag("GUN_READY"))&&Boolean.TRUE.equals(new DsSnapshotSense(loadedGun).flag("GUN_READY")),"mount rounds decide the gun");
  check(Double.isNaN(sense.value("RANGE"))&&sense.value("ALTITUDE")==70,"values");
  System.out.println("PASS "+n+" block language core");
 }
}'''

def main():
    with tempfile.TemporaryDirectory(prefix='ds-blocks-') as t:
        work = Path(t)
        test = work / 'BlocksTest.java'
        test.write_text(HARNESS, encoding='utf-8')
        sources = [str(test)] + [str(p) for p in V2.glob('*.java')] + [str(p) for p in (V2 / 'blocks').glob('*.java')]
        subprocess.run([tool('javac'), '-encoding', 'UTF-8', '-d', str(work / 'out'), *sources], check=True)
        subprocess.run([tool('java'), '-cp', str(work / 'out'), 'com.yourname.radaraddon.deadlystrike.v2.blocks.BlocksTest',
                        str(BLOCKS)], check=True)

if __name__ == '__main__':
    main()
