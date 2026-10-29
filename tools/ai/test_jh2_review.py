"""JH-2 review regressions; --before targets the author's 4f419889 tree and must fail."""
from pathlib import Path
import os,re,shutil,subprocess,sys,tempfile
import test_ga_aim as aim
ROOT=Path(__file__).resolve().parents[2]
BASE="4f419889";BEFORE="--before" in sys.argv
PREFIX="src/main/java/com/yourname/radaraddon/"
def read(name):
 return subprocess.check_output(["git","show",BASE+":"+PREFIX+name],cwd=ROOT).decode("utf-8") if BEFORE else (ROOT/PREFIX/name).read_text(encoding="utf-8")
HARNESS=r'''package com.yourname.radaraddon.ai.tac;
public class Jh2Review {
 static int count,failed;
 static void check(boolean b,String msg){count++;if(!b){failed++;System.out.println("FAIL "+msg);}else System.out.println("PASS "+msg);}
 static boolean reload(GaAgmStock agm,GaMemory memory,GaCommand c){return /* CALL */;}
 public static void main(String[] args){
  GaPicture p=new GaPicture();p.t=90;p.pos=new TacV(0,900,-800);p.vel=new TacV(55,0,0);p.nose=new TacV(1,0,0);
  p.agl=p.aglAhead=p.aglNear=250;p.hasTarget=true;p.tpos=TacV.ZERO;p.cruise=55;p.light=true;p.gun=true;
  GaMemory m=new GaMemory();m.phase=GaMode.ORBIT;m.phaseSince=0;m.attackBearing=Math.PI;
  GaCommand c=GaPlanner.plan(p,m);
  check(c.mode==GaMode.ORBIT,"90s / 48.37deg: timeout never forces DIVE");
  check(c.dir.flat().unit().dot(p.pos.flat().unit())>.9,"steep timeout extends outward instead of circling forever");
  m.phase=GaMode.ORBIT;p.pos=new TacV(0,900,-2000);p.t=91;
  c=GaPlanner.plan(p,m);check(c.mode==GaMode.DIVE,"24.23deg after extending: can enter without rising again in APPROACH");
  m.phase=GaMode.ORBIT;p.pos=new TacV(0,900,-800);p.hold=true;
  c=GaPlanner.plan(p,m);check(c.mode==GaMode.ORBIT,"formation hold still prevents entry");
  GaAgmStock a=new GaAgmStock();a.rounds=0;m.phase=GaMode.EGRESS;
  c=new GaCommand(GaMode.FLOOR,TacV.ZERO,55,"");
  for(int i=0;i<400;i++)reload(a,m,c);
  check(a.rounds==0,"production call: EGRESS overridden by FLOOR never reloads");
  a=new GaAgmStock();a.rounds=0;
  for(GaMode mode:new GaMode[]{GaMode.PATROL,GaMode.APPROACH,GaMode.DIVE,GaMode.FORM,GaMode.DEFEND_MISSILE}){
   m.phase=mode;c.mode=mode;for(int i=0;i<400;i++)reload(a,m,c);
  }
  check(a.rounds==0,"approach/patrol/attack/formation/defence do not count");
  a=new GaAgmStock();a.rounds=0;m.phase=GaMode.ORBIT;c.mode=GaMode.ORBIT;
  for(int i=0;i<399;i++)reload(a,m,c);check(a.rounds==0,"not before 20s");reload(a,m,c);check(a.rounds==1,"one round at 20s");
  a=new GaAgmStock();a.rounds=0;a.tick(GaMode.ORBIT,Double.NaN);a.tick(GaMode.ORBIT,Double.POSITIVE_INFINITY);a.tick(GaMode.ORBIT,-1);
  check(a.rounds==0&&a.clock==0,"invalid dt does not poison supply clock");
  System.out.println("review checks="+count+" failed="+failed);if(failed>0)System.exit(1);
 }
}'''
with tempfile.TemporaryDirectory() as folder:
 t=Path(folder);out,err=aim.compile_harness(t,True)
 if not out:raise RuntimeError(err)
 pilot=read("ai/tac/GaPilot.java")
 call=re.search(r"agm\.tick\([^)]*\)",pilot).group(0)
 h=t/"Jh2Review.java";h.write_text(HARNESS.replace("/* CALL */",call),encoding="utf-8")
 sources=[]
 for name in ["GaPlanner","GaAgmStock"]:
  p=t/(name+".java");p.write_text(read("ai/tac/"+name+".java"),encoding="utf-8");sources.append(str(p))
 subprocess.run([shutil.which("javac"),"-encoding","UTF-8","-cp",str(out),"-d",str(out),*sources,str(h)],check=True,capture_output=True)
 r=subprocess.run([shutil.which("java"),"-cp",str(out),"com.yourname.radaraddon.ai.tac.Jh2Review"],env={k:v for k,v in os.environ.items() if k!="JAVA_TOOL_OPTIONS"})
 after=pilot.index(call)>pilot.index("GaCommand c = GaFlight.plan(p, memory, flight);")
 print(("PASS" if after else "FAIL")+" production supply runs after current command is planned")
 sys.exit(int(r.returncode!=0 or not after))
