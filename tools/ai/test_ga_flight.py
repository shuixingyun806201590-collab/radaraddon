"""GF-1 ground-attack formations (user 10-27: "让对地机学会编队飞行 一起轰炸成轰炸面", "ai机会主动寻找当前控制区里面附近1500格内为大类的
飞机组成攻击编队（如果附近确实没有的话还是单机执行任务 但如果执行完攻击一次后附近找到了符合型号的大类飞机就主动一起编队 在远距离组成编队队形后
才来攻击玩家", "jh17 s25型和jh17 普通火箭弹型号就是同一大类的飞机", "补位继续").

- The production GaFlight.plan / GaFlightBook (Java) and the viewer's copy (tools/ai/tac_viewer.html, block ga_flight) decide the same on
  random pictures and on random member histories.
- GaFlightBook rules: same family first, a remaining friendly bomber and diver can pair, same zone and within 1500 m, free only, at most 4, the next in rank takes over a lost lead,
  a wingman too far for 30 s leaves, the nuke never flies in a flight.
- GaFlight rules: families, lanes and trails, the lead's hold, the wingman's slot, joining the lead's run once and only from behind.
- Closed loop (viewer block ga_flight_sim, TAOV's law): the flight assembles far out before it attacks, runs in on lanes behind the lead,
  the passes land side by side (a strike area wider than one aircraft), a lone jet teams up after its pass, a lost lead is replaced, a
  wingman defending a missile comes back, unknown teams cannot form mixed pairs, no jet comes near another or the ground.
- Wiring: GaPilot flies GaFlight.plan with its GaWing, wingmen take the lead's target, JDAM lanes; GaDriver keeps a book per world;
  CampaignAiPilots gives the zone; no lambdas on the tick path.
"""
import json
import math
import os
import random
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
VIEWER = ROOT / "tools/ai/tac_viewer.html"
PASS = FAIL = 0


def check(ok, what):
    global PASS, FAIL
    if ok:
        PASS += 1
        print("PASS", what)
    else:
        FAIL += 1
        print("FAIL", what)


def javac():
    home = os.environ.get("JAVA_HOME")
    for cand in ([Path(home) / "bin"] if home else []) + [Path(p).parent for p in filter(None, [shutil.which("javac")])]:
        for exe in ("javac", "javac.exe"):
            if (cand / exe).exists():
                return cand / exe, cand / exe.replace("javac", "java")
    return None, None


def block(text, name):
    m = re.search(r"// BEGIN %s\n(.*?)// END %s" % (name, name), text, re.S)
    return m.group(0) if m else None


def close(a, b, tol=1e-7):
    if isinstance(a, list) or isinstance(b, list):
        return a is not None and b is not None and len(a) == len(b) and all(close(x, y, tol) for x, y in zip(a, b))
    if isinstance(a, dict):
        return isinstance(b, dict) and all(close(a[k], b.get(k), tol) for k in a)
    if isinstance(a, (int, float)) and isinstance(b, (int, float)) and not isinstance(a, bool):
        if abs(a) > 1e8 and abs(b) > 1e8:
            return math.isclose(a, b, rel_tol=1e-12)
        return abs(a - b) <= tol * max(1.0, abs(a))
    return a == b


MODES = ["PATROL", "APPROACH", "DIVE", "EGRESS", "ORBIT", "SEPARATE", "DEFEND_MISSILE", "FLOOR", "LOFT", "UTURN", "TOSS", "FORM"]


def unitv(v):
    l = math.sqrt(sum(c * c for c in v))
    return [c / l for c in v] if l > 1e-9 else [0.0, 0.0, 1.0]


def plan_case(rng):
    """One picture + memory + wing: numbers in the order both harnesses read them."""
    t = rng.uniform(50, 300)
    pos = [rng.uniform(-3000, 3000), rng.uniform(60, 700), rng.uniform(-3000, 3000)]
    nose = unitv([rng.uniform(-1, 1), rng.uniform(-0.4, 0.3), rng.uniform(-1, 1)])
    spd = rng.uniform(35, 100)
    vel = [nose[k] * spd for k in range(3)]
    agl = pos[1] - rng.uniform(0, 20)
    fam = rng.choice([1, 1, 2, 3])
    loadout = {1: rng.choice([0, 1]), 2: 3, 3: 2}[fam]
    d = unitv([rng.uniform(-1, 1), 0, rng.uniform(-1, 1)]) if rng.random() < 0.5 else unitv([nose[0], 0, nose[2]])
    r = rng.choice([300, 700, 1300, 1700, 2600, 4000]) * rng.uniform(0.8, 1.2)
    tpos = [pos[0] + d[0] * r, 0, pos[2] + d[2] * r]
    has_t = 1 if rng.random() < 0.9 else 0
    has_m = 1 if rng.random() < 0.12 else 0
    mdir = unitv([rng.uniform(-1, 1), rng.uniform(-0.2, 0.2), rng.uniform(-1, 1)])
    has_n = 1 if rng.random() < 0.3 else 0
    ndir = unitv([rng.uniform(-1, 1), rng.uniform(-0.2, 0.2), rng.uniform(-1, 1)])
    nd = rng.uniform(40, 260)
    pic = [t] + pos + vel + nose + [agl, agl - rng.uniform(0, 60), 55, has_t] + tpos + [rng.uniform(-6, 6), 0, rng.uniform(-6, 6)] + \
          [0, 0, 0, 0, 0, 1 if fam == 1 else 0, has_m] + [pos[k] + mdir[k] * rng.uniform(300, 1500) for k in range(3)] + \
          [-mdir[k] * 250 for k in range(3)] + [has_n] + [pos[k] + ndir[k] * nd for k in range(3)] + [nose[k] * spd + rng.uniform(-15, 15) for k in range(3)] + \
          [28, agl - rng.uniform(0, 40), 0, 1, 1 if loadout == 0 else 0, 4 if loadout == 1 else 0, 1 if fam == 3 else 0, 1 if fam == 2 else 0,
           rng.choice([0, 3, 6]) if fam == 2 else 0, 0, 0, 0]
    phase = rng.choice([0, 1, 2, 3, 4, 8, 9, 11]) if fam == 3 else rng.choice([0, 1, 2, 3, 4, 11])
    mem = [rng.choice(range(len(MODES))), phase, t - rng.uniform(0, 10), t - rng.uniform(0, 60), -1e9, t - rng.uniform(0, 5), t - rng.uniform(0, 40),
           rng.uniform(-math.pi, math.pi), rng.uniform(-math.pi, math.pi), rng.choice([-1, 1]), 1, pos[0], pos[1], pos[2], rng.choice([0, 1, 2]), -1, 0,
           rng.uniform(-math.pi, math.pi), pos[1] - rng.uniform(0, 100), rng.choice([-1, 1])]
    role = rng.choice([0, 1, 2, 2, 2])
    rank = 0 if role != 2 else rng.choice([1, 2, 3])
    lb = rng.uniform(-math.pi, math.pi)
    ld = rng.uniform(0, 2500)
    lpos = [pos[0] + math.sin(lb) * ld, pos[1] + rng.uniform(-80, 80), pos[2] + math.cos(lb) * ld]
    lv = unitv([rng.uniform(-1, 1), 0, rng.uniform(-1, 1)]) if rng.random() < 0.5 else unitv([d[0], 0, d[2]])
    lvel = [lv[k] * rng.uniform(40, 100) for k in range(3)]
    lead_pass = rng.choice([0, 1, 2])
    wing = [role, rank, rng.choice([2, 3, 4]) if role else 1, fam, rng.choice([0, 1])] + lpos + lvel + \
           [rng.choice([0, 1]), math.atan2(-d[0], -d[2]) + rng.uniform(-0.3, 0.3) if rng.random() < 0.7 else rng.uniform(-math.pi, math.pi),
            lead_pass, rng.choice([0, 0, 1]), rng.choice([-1, lead_pass, lead_pass - 1])]
    return pic, mem, wing


READ_PIC_J = """
   GaPicture p=new GaPicture(); int k=0;
   p.t=d[k++]; p.pos=new TacV(d[k++],d[k++],d[k++]); p.vel=new TacV(d[k++],d[k++],d[k++]); p.nose=new TacV(d[k++],d[k++],d[k++]);
   p.agl=d[k++]; p.aglAhead=d[k++]; p.cruise=d[k++]; p.hasTarget=d[k++]!=0; p.tpos=new TacV(d[k++],d[k++],d[k++]); p.tvel=new TacV(d[k++],d[k++],d[k++]);
   p.hasAgm=d[k++]!=0; p.apos=new TacV(d[k++],d[k++],d[k++]); p.agm=(int)d[k++]; p.gun=d[k++]!=0; p.hasThreat=d[k++]!=0;
   p.mpos=new TacV(d[k++],d[k++],d[k++]); p.mvel=new TacV(d[k++],d[k++],d[k++]);
   p.hasNear=d[k++]!=0; p.npos=new TacV(d[k++],d[k++],d[k++]); p.nvel=new TacV(d[k++],d[k++],d[k++]); p.nearGap=d[k++];
   p.aglNear=d[k++]; p.blocked=d[k++]!=0; p.breakSide=(int)d[k++]; p.light=d[k++]!=0; p.heavy=(int)d[k++]; p.jdam=d[k++]!=0; p.bomb=d[k++]!=0; p.bombs=(int)d[k++]; p.nuke=d[k++]!=0; p.nukes=(int)d[k++]; p.hold=d[k++]!=0;
   GaMemory m=new GaMemory(); m.mode=GaMode.values()[(int)d[k++]]; m.phase=GaMode.values()[(int)d[k++]]; m.modeSince=d[k++]; m.phaseSince=d[k++];
   m.lastAgm=d[k++]; m.lastFlare=d[k++]; m.lastTarget=d[k++]; m.passHeading=d[k++]; m.attackBearing=d[k++]; m.orbitSide=(int)d[k++];
   boolean an=d[k++]!=0; TacV a=new TacV(d[k++],d[k++],d[k++]); m.anchor=an?a:null; m.passes=(int)d[k++]; m.agmPass=(int)d[k++]; m.sideBreak=d[k++]!=0; m.diveBearing=d[k++];
   m.loftFrom=d[k++]; m.uturnSide=(int)d[k++];
   GaWing w=new GaWing(); w.role=(int)d[k++]; w.rank=(int)d[k++]; w.size=(int)d[k++]; w.family=(int)d[k++]; w.hold=d[k++]!=0;
   w.lpos=new TacV(d[k++],d[k++],d[k++]); w.lvel=new TacV(d[k++],d[k++],d[k++]); w.leadRun=d[k++]!=0; w.runBearing=d[k++]; w.leadPass=(int)d[k++];
   w.inRun=d[k++]!=0; w.joinedPass=(int)d[k++];
"""

JAVA_HARNESS = r"""
import com.yourname.radaraddon.ai.tac.*;
import java.nio.file.*;
import java.util.*;
public class GfHarness {
 static String v(TacV a){return a==null?"null":"["+a.x+","+a.y+","+a.z+"]";}
 public static void main(String[] args) throws Exception {
  StringBuilder out=new StringBuilder("{\"plan\":["); boolean first=true;
  for(String line:Files.readAllLines(Paths.get(args[0]))){
   if(line.isBlank())continue;
   String[] f=line.trim().split(" "); double[] d=new double[f.length]; for(int i=0;i<f.length;i++)d[i]=Double.parseDouble(f[i]);
""" + READ_PIC_J + r"""
   GaCommand c=GaFlight.plan(p,m,w);
   if(!first)out.append(",\n"); first=false;
   out.append("{\"mode\":\"").append(c.mode.name()).append("\",\"dir\":").append(v(c.dir)).append(",\"speed\":").append(c.speed)
    .append(",\"fireAgm\":").append(c.fireAgm).append(",\"fireRockets\":").append(c.fireRockets).append(",\"fireGun\":").append(c.fireGun).append(",\"flare\":").append(c.flare)
    .append(",\"fireJdam\":").append(c.fireJdam).append(",\"fireBomb\":").append(c.fireBomb).append(",\"boost\":").append(c.boost)
    .append(",\"rocketAim\":").append(v(c.rocketAim)).append(",\"bombAim\":").append(v(c.bombAim)).append(",\"jdamAim\":").append(v(c.jdamAim))
    .append(",\"hold\":").append(p.hold).append(",\"tpos\":").append(v(p.tpos))
    .append(",\"mem\":{\"mode\":\"").append(m.mode.name()).append("\",\"phase\":\"").append(m.phase.name()).append("\",\"modeSince\":").append(m.modeSince)
    .append(",\"phaseSince\":").append(m.phaseSince).append(",\"passes\":").append(m.passes).append(",\"diveBearing\":").append(m.diveBearing)
    .append(",\"uturnSide\":").append(m.uturnSide).append(",\"attackBearing\":").append(m.attackBearing).append(",\"orbitSide\":").append(m.orbitSide)
    .append("},\"wing\":{\"inRun\":").append(w.inRun).append(",\"joinedPass\":").append(w.joinedPass).append("}}");
  }
  out.append("],\"book\":[");
  first=true;
  GaFlightBook b=null;
  for(String line:Files.readAllLines(Paths.get(args[1]))){
   if(line.isBlank())continue;
   String[] f=line.trim().split(" ");
   if(f[0].equals("new")){b=new GaFlightBook();continue;}
   double t=Double.parseDouble(f[1]);
   if(f[0].equals("ready")){b.markReady(Long.parseLong(f[2]));continue;}
   if(f[0].equals("asm")){b.assembled(Long.parseLong(f[2]),t);continue;}
   List<GaFlightMember> now=new ArrayList<>();
   for(int i=2;i+6<f.length;i+=7)now.add(new GaFlightMember(Long.parseLong(f[i]),Integer.parseInt(f[i+1]),f[i+2],new TacV(Double.parseDouble(f[i+3]),Double.parseDouble(f[i+4]),Double.parseDouble(f[i+5])),f[i+6].equals("1"),"blue"));
   b.update(t,now);
   if(!first)out.append(",\n"); first=false;
   out.append("{\"flights\":[");
   boolean ff=true;
   for(long lead:b.leads()){if(!ff)out.append(",");ff=false;out.append(b.members(lead).toString().replace(" ",""));}
   out.append("],\"asm\":[");
   ff=true;
   for(long lead:b.leads()){if(!ff)out.append(",");ff=false;out.append(b.assembleSince(lead));}
   out.append("],\"ready\":[");
   ff=true;
   for(long lead:b.leads()){if(!ff)out.append(",");ff=false;out.append(b.ready(lead));}
   out.append("]}");
  }
  System.out.println(out.append("]}"));
 }
}
"""

JS_DRIVER = r"""
const fs = require("fs");
const MODES = %s;
const plans = [];
for (const line of fs.readFileSync(process.argv[2], "utf8").split("\n")) {
  if (!line.trim()) continue;
  const d = line.trim().split(" ").map(Number); let k = 0;
  const p = {}; p.t = d[k++]; p.pos = [d[k++], d[k++], d[k++]]; p.vel = [d[k++], d[k++], d[k++]]; p.nose = [d[k++], d[k++], d[k++]];
  p.agl = d[k++]; p.aglAhead = d[k++]; p.cruise = d[k++]; p.hasTarget = d[k++] !== 0; p.tpos = [d[k++], d[k++], d[k++]]; p.tvel = [d[k++], d[k++], d[k++]];
  p.hasAgm = d[k++] !== 0; p.apos = [d[k++], d[k++], d[k++]]; p.agm = d[k++]; p.gun = d[k++] !== 0; p.hasThreat = d[k++] !== 0;
  p.mpos = [d[k++], d[k++], d[k++]]; p.mvel = [d[k++], d[k++], d[k++]];
  p.hasNear = d[k++] !== 0; p.npos = [d[k++], d[k++], d[k++]]; p.nvel = [d[k++], d[k++], d[k++]]; p.nearGap = d[k++];
  p.aglNear = d[k++]; p.blocked = d[k++] !== 0; p.breakSide = d[k++]; p.light = d[k++] !== 0; p.heavy = d[k++]; p.jdam = d[k++] !== 0; p.bomb = d[k++] !== 0; p.bombs = d[k++]; p.nuke = d[k++] !== 0; p.nukes = d[k++]; p.hold = d[k++] !== 0;
  const m = GA.newMemory(); m.mode = MODES[d[k++]]; m.phase = MODES[d[k++]]; m.modeSince = d[k++]; m.phaseSince = d[k++];
  m.lastAgm = d[k++]; m.lastFlare = d[k++]; m.lastTarget = d[k++]; m.passHeading = d[k++]; m.attackBearing = d[k++]; m.orbitSide = d[k++];
  const an = d[k++] !== 0; const a = [d[k++], d[k++], d[k++]]; m.anchor = an ? a : null; m.passes = d[k++]; m.agmPass = d[k++]; m.sideBreak = d[k++] !== 0; m.diveBearing = d[k++];
  m.loftFrom = d[k++]; m.uturnSide = d[k++];
  const w = GAF.newWing(); w.role = d[k++]; w.rank = d[k++]; w.size = d[k++]; w.family = d[k++]; w.hold = d[k++] !== 0;
  w.lpos = [d[k++], d[k++], d[k++]]; w.lvel = [d[k++], d[k++], d[k++]]; w.leadRun = d[k++] !== 0; w.runBearing = d[k++]; w.leadPass = d[k++];
  w.inRun = d[k++] !== 0; w.joinedPass = d[k++];
  const c = GAF.plan(p, m, w);
  plans.push({ mode: c.mode, dir: c.dir, speed: c.speed, fireAgm: c.fireAgm, fireRockets: c.fireRockets, fireGun: c.fireGun, flare: c.flare,
    fireJdam: c.fireJdam, fireBomb: c.fireBomb, boost: c.boost, rocketAim: c.rocketAim, bombAim: c.bombAim, jdamAim: c.jdamAim, hold: !!p.hold, tpos: p.tpos,
    mem: { mode: m.mode, phase: m.phase, modeSince: m.modeSince, phaseSince: m.phaseSince, passes: m.passes, diveBearing: m.diveBearing, uturnSide: m.uturnSide,
      attackBearing: m.attackBearing, orbitSide: m.orbitSide }, wing: { inRun: w.inRun, joinedPass: w.joinedPass } });
}
const book = [];
let b = null;
for (const line of fs.readFileSync(process.argv[3], "utf8").split("\n")) {
  if (!line.trim()) continue;
  const f = line.trim().split(" ");
  if (f[0] === "new") { b = GAF.newBook(); continue; }
  const t = Number(f[1]);
  if (f[0] === "ready") { GAF.markReady(b, Number(f[2])); continue; }
  if (f[0] === "asm") { GAF.assembled(b, Number(f[2]), t); continue; }
  const now = [];
  for (let i = 2; i + 6 < f.length; i += 7) now.push({ id: Number(f[i]), family: Number(f[i + 1]), zone: f[i + 2], pos: [Number(f[i + 3]), Number(f[i + 4]), Number(f[i + 5])], free: f[i + 6] === "1", strikeTeam: "blue" });
  GAF.update(b, t, now);
  const leads = [...b.flights.keys()];
  book.push({ flights: leads.map(l => b.flights.get(l).slice()), asm: leads.map(l => GAF.assembleSince(b, l)), ready: leads.map(l => GAF.ready(b, l)) });
}
console.log(JSON.stringify({ plan: plans, book }));
"""

RULES_HARNESS = r"""
import com.yourname.radaraddon.ai.tac.*;
import java.util.*;
public class GfRules {
 static int pass,fail;
 static void check(boolean c,String m){if(c)pass++;else{fail++;System.out.println("FAIL "+m);}}
 static GaFlightMember mb(long id,int fam,String zone,double x,double z,boolean free){return new GaFlightMember(id,fam,zone,new TacV(x,300,z),free);}
 static String fl(GaFlightBook b){StringBuilder s=new StringBuilder();for(long l:b.leads())s.append(b.members(l));return s.toString();}
 public static void main(String[] a){
  // families (user: "jh17 s25型和jh17 普通火箭弹型号就是同一大类的飞机")
  check(GaFlight.family(GaRoster.POD)==GaFlight.DIVE&&GaFlight.family(GaRoster.S25)==GaFlight.DIVE&&GaFlight.family(GaRoster.BOMB)==GaFlight.BOMB
      &&GaFlight.family(GaRoster.JDAM)==GaFlight.JDAM&&GaFlight.family(GaRoster.NUKE)==GaFlight.NONE,"families: jh17 + jh17-s25 one family; bombs; JDAM; the nuke alone");
  // book: 1500 m, same family, same zone, free only
  GaFlightBook b=new GaFlightBook();
  b.update(0,List.of(mb(5,1,"z",0,0,true),mb(3,1,"z",1400,0,true)));
  check(fl(b).equals("[3, 5]")&&b.leadOf(5)==3&&b.rankOf(5)==1&&b.rankOf(3)==0,"two of a family 1400 m apart: a flight, the lower ship id leads "+fl(b));
  b=new GaFlightBook();b.update(0,List.of(mb(1,1,"z",0,0,true),mb(2,1,"z",1600,0,true)));
  check(fl(b).isEmpty()&&b.leadOf(1)==0,"1600 m apart: each alone (user: 1500 格内)");
  b=new GaFlightBook();b.update(0,List.of(mb(1,1,"z",0,0,true),mb(2,2,"z",100,0,true)));
  check(fl(b).isEmpty(),"different families with unknown allegiance never team up");
  var bomber = new GaFlightMember(5,2,"z",new TacV(0,300,0),true,"blue");
  var diver = new GaFlightMember(1,1,"z",new TacV(20,300,-250),true,"blue");
  var second = new GaFlightMember(7,2,"z",new TacV(-300,300,0),true,"blue");
  b.update(1,List.of(bomber,diver,second));
  check(fl(b).equals("[5, 7]") && b.leadOf(1)==0,"a same-family mate has priority even if the other is closer");
  b.update(2,List.of(diver,bomber));
  check(fl(b).equals("[5, 1]"),"faster bomber leads the mixed pair regardless of id");
  b.update(3,List.of(diver,second,bomber));
  check(fl(b).equals("[5, 1]") && b.assembleSince(5)==2,"mixed pair remains closed and stable");
  for (var other:List.of(new GaFlightMember(1,1,"z",diver.pos,true,"red"),new GaFlightMember(1,1,"q",diver.pos,true,"blue"),
        new GaFlightMember(1,3,"z",diver.pos,true,"blue"),new GaFlightMember(1,1,"z",new TacV(0,300,-1600),true,"blue"),
        new GaFlightMember(1,1,"z",diver.pos,false,"blue"))){
    b.update(4,List.of(bomber,other)); check(fl(b).isEmpty(),"no mixed pairs with hostile, other zone, JDAM, distant or busy aircraft");
  }
  b=new GaFlightBook();b.update(0,List.of(mb(1,1,"site:0,0",0,0,true),mb(2,1,"site:900,0",100,0,true)));
  check(fl(b).isEmpty(),"different control zones never team up");
  b=new GaFlightBook();b.update(0,List.of(mb(1,0,"z",0,0,true),mb(2,0,"z",100,0,true)));
  check(fl(b).isEmpty(),"the nuke flies alone");
  b=new GaFlightBook();b.update(0,List.of(mb(1,1,"z",0,0,false),mb(2,1,"z",100,0,true)));
  check(fl(b).isEmpty(),"one mid-pass: no flight yet (\"执行完攻击一次后\")");
  b.update(1,List.of(mb(1,1,"z",0,0,true),mb(2,1,"z",100,0,true)));
  check(fl(b).equals("[1, 2]")&&b.assembleSince(1)==1,"its pass done: the flight forms, assembly clock from now");
  // joining an existing flight, at most 4
  b.update(2,List.of(mb(1,1,"z",0,0,true),mb(2,1,"z",100,0,true),mb(7,1,"z",1000,0,true)));
  check(fl(b).equals("[1, 2, 7]")&&b.assembleSince(1)==2,"a third joins the nearest flight within 1500 m of its lead; the flight assembles again");
  b.markReady(1);
  b.update(3,List.of(mb(1,1,"z",0,0,true),mb(2,1,"z",100,0,true),mb(7,1,"z",1000,0,true)));
  check(b.ready(1)&&b.assembleSince(1)==2,"no change: still ready, clock kept");
  b.update(4,List.of(mb(1,1,"z",0,0,true),mb(2,1,"z",100,0,true),mb(7,1,"z",1000,0,true),mb(8,1,"z",500,0,true),mb(9,1,"z",600,0,true)));
  check(b.members(1).size()==4&&b.leadOf(9)==0&&!b.ready(1),"at most 4 a flight; a new member clears ready");
  b.update(5,List.of(mb(1,1,"z",0,0,false),mb(2,1,"z",100,0,true),mb(7,1,"z",1000,0,true),mb(8,1,"z",500,0,true),mb(9,1,"z",600,0,true),mb(11,1,"z",700,0,true)));
  check(fl(b).equals("[1, 2, 7, 8][9, 11]"),"no room / lead mid-pass: the others form their own flight "+fl(b));
  // lost lead: the next in rank takes over ("补位继续")
  b.update(6,List.of(mb(2,1,"z",100,0,true),mb(7,1,"z",1000,0,true),mb(8,1,"z",500,0,true),mb(9,1,"z",600,0,true),mb(11,1,"z",700,0,true)));
  check(b.leadOf(7)==2&&b.members(2).equals(List.of(2L,7L,8L))&&b.assembleSince(2)==6,"lead lost: rank 1 leads, the rest move up, assembly again");
  b.update(7,List.of(mb(2,1,"z",100,0,true),mb(9,1,"z",600,0,true),mb(11,1,"z",700,0,true)));
  check(b.leadOf(7)==0&&b.members(2).isEmpty()&&b.members(9).equals(List.of(9L,11L,2L)),"two of three gone: a flight of one is no flight; the one left joins the flight in reach "+fl(b));
  // a wingman far away for 30 s leaves
  b=new GaFlightBook();
  b.update(0,List.of(mb(1,1,"z",0,0,true),mb(2,1,"z",100,0,true)));
  b.update(10,List.of(mb(1,1,"z",0,0,true),mb(2,1,"z",3500,0,true)));
  b.update(39,List.of(mb(1,1,"z",0,0,true),mb(2,1,"z",3500,0,true)));
  check(fl(b).equals("[1, 2]"),"3.5 km off for 29 s: still in the flight");
  b.update(40,List.of(mb(1,1,"z",0,0,true),mb(2,1,"z",3500,0,true)));
  check(fl(b).isEmpty(),"3.5 km off for 30 s: it leaves");
  // a member switched family (a respawned hull with the same id) leaves
  b=new GaFlightBook();
  b.update(0,List.of(mb(1,1,"z",0,0,true),mb(2,1,"z",100,0,true),mb(3,1,"z",200,0,true)));
  b.update(1,List.of(mb(1,1,"z",0,0,true),mb(2,2,"z",100,0,true),mb(3,1,"z",200,0,true)));
  check(fl(b).equals("[1, 3]"),"a member of another family now leaves "+fl(b));

  // lanes and trails (user: "一起轰炸成轰炸面"): the dive family's lanes tile the 50 x 20 m strike rectangles
  check(GaFlight.lane(1,GaFlight.DIVE)==20&&GaFlight.lane(2,GaFlight.DIVE)==-20&&GaFlight.lane(3,GaFlight.DIVE)==40,"dive lanes +20 / -20 / +40 (GaPlanner.AREA_WID)");
  check(GaFlight.lane(1,GaFlight.BOMB)==30&&GaFlight.lane(2,GaFlight.BOMB)==-30&&GaFlight.lane(3,GaFlight.BOMB)==60,"bomb lanes +30 / -30 / +60");
  check(GaFlight.lane(1,GaFlight.JDAM)==30&&GaFlight.lane(2,GaFlight.JDAM)==60,"JDAM lanes all to the right (+30 / +60): all U-turn right");
  check(GaFlight.trail(1,GaFlight.DIVE)==250&&GaFlight.trail(2,GaFlight.BOMB)==240&&GaFlight.trail(1,GaFlight.JDAM)==300,"trails a rank: dive 250, bombs 120, JDAM 300 m");
  TacV slot=GaFlight.slot(new TacV(0,300,0),new TacV(0,0,1),1,GaFlight.BOMB);
  check(Math.abs(slot.x-30)<1e-9&&Math.abs(slot.z+120)<1e-9,"slot: its lane to the side, its trail back along the attack axis "+slot.x+","+slot.z);
  TacV ax=GaFlight.axis(new TacV(0,300,0),new TacV(1,0,0),true,new TacV(0,0,2000));
  check(Math.abs(ax.z-1)<1e-9,"the axis points at the target, not along the lead's heading (circling the target, the slots sit further out)");
  check(GaFlight.inSlot(new TacV(30,300,-200),new TacV(0,300,0),new TacV(0,0,1),1,GaFlight.BOMB)&&!GaFlight.inSlot(new TacV(30,300,-300),new TacV(0,300,0),new TacV(0,0,1),1,GaFlight.BOMB),"in the slot within 150 m");

  // plan: lead hold, wingman slot, joining once from behind
  GaPicture p=pic(0,400,0, 0,0,55, 0,0,1300);
  GaMemory m=new GaMemory();m.phase=GaMode.APPROACH;m.anchor=p.pos;
  GaWing w=new GaWing();w.role=GaWing.LEAD;w.size=3;w.family=GaFlight.DIVE;w.hold=true;
  GaCommand c=GaFlight.plan(p,m,w);
  check(c.mode==GaMode.APPROACH&&p.hold,"lead holding 1.3 km out: approaches as far as 1.2 km");
  p=pic(0,400,0, 0,0,55, 0,0,1100);
  c=GaFlight.plan(p,m,w);
  check(c.mode==GaMode.ORBIT&&m.phase==GaMode.ORBIT&&c.speed<=45+1e-9,"lead holding 1.1 km out: no pass, orbits there 10 m/s slow so its wingmen catch up ("+c.speed+")");
  p=pic(30,400,-500, 0,0,55, 0,0,3000);m=new GaMemory();m.phase=GaMode.ORBIT;m.anchor=p.pos;
  w=new GaWing();w.role=GaWing.WING;w.rank=1;w.size=2;w.family=GaFlight.DIVE;w.lpos=new TacV(0,400,0);w.lvel=new TacV(0,0,55);
  c=GaFlight.plan(p,m,w);
  check(c.mode==GaMode.FORM&&m.mode==GaMode.FORM&&m.phase==GaMode.ORBIT&&!c.fireAgm,"wingman: holds its slot (FORM), no pass and no AGM of its own");
  p=pic(30,400,-250, 0,0,55, 0,0,3000);p.hasThreat=true;p.mpos=new TacV(600,450,-250);p.mvel=new TacV(-250,0,0);
  c=GaFlight.plan(p,m,w);
  check(c.mode==GaMode.DEFEND_MISSILE,"wingman: an incoming missile still comes first");
  p=pic(20,400,-250, 0,0,55, 0,0,3000);m=new GaMemory();m.phase=GaMode.ORBIT;m.anchor=p.pos;
  w.leadRun=true;w.runBearing=Math.PI;w.leadPass=0;
  c=GaFlight.plan(p,m,w);
  check(m.phase==GaMode.DIVE&&w.inRun&&w.joinedPass==0&&c.mode==GaMode.DIVE&&Math.abs(p.tpos.x-20)<1e-9,"lead in its run, wingman 250 m behind: it starts its own pass on its lane (+20 m)");
  m.phase=GaMode.ORBIT;w.inRun=false;
  p=pic(20,400,-250, 0,0,55, 0,0,3000);
  c=GaFlight.plan(p,m,w);
  check(m.phase==GaMode.ORBIT&&!w.inRun&&c.mode==GaMode.FORM,"one join per lead pass: back to its slot, not the same run again");
  w.joinedPass=-1;p=pic(20,400,100, 0,0,55, 0,0,3000);m=new GaMemory();m.phase=GaMode.ORBIT;m.anchor=p.pos;
  c=GaFlight.plan(p,m,w);
  check(!w.inRun&&c.mode==GaMode.FORM,"wingman alongside / ahead of the lead: no join until it is its trail behind");
  // speed trim toward the trail while the lead runs
  p=pic(20,400,-100, 0,0,55, 0,0,3000);m=new GaMemory();m.phase=GaMode.DIVE;m.anchor=p.pos;m.phaseSince=p.t-5;
  w.inRun=true;w.joinedPass=0;
  c=GaFlight.plan(p,m,w);
  check(c.mode==GaMode.DIVE&&c.speed<55-1,"in the run 100 m behind (trail 250): slowed ("+c.speed+")");
  System.out.println("rules pass="+pass+" fail="+fail);
  System.exit(fail==0?0:1);
 }
 static GaPicture pic(double x,double y,double z,double vx,double vy,double vz,double tx,double ty,double tz){
  GaPicture p=new GaPicture();p.t=100;p.pos=new TacV(x,y,z);p.vel=new TacV(vx,vy,vz);p.nose=new TacV(vx,vy,vz).unit();p.agl=y-ty;p.aglAhead=p.agl;p.aglNear=p.agl;
  p.cruise=55;p.hasTarget=true;p.tpos=new TacV(tx,ty,tz);p.tvel=TacV.ZERO;return p;
 }
}
"""

SIM_DRIVER = r"""
const out = {};
for (const scene of Object.keys(GAFSIM.SCENES)) {
  const r = GAFSIM.run({ scene, seconds: 240 });
  const flights = r.stats.flights.map(f => ({ t: f.t, flights: f.flights }));
  out[scene] = { stats: Object.assign({}, r.stats, { flights, formAfter: undefined }), jets: r.jets, events: r.events.map(e => [e.t, e.msg]) };
}
console.log(JSON.stringify(out));
"""


def book_history(rng):
    """A random history over 8 ships: positions wander, families / zones / free change now and then, ships come and go."""
    lines = ["new"]
    ships = {i: dict(fam=rng.choice([0, 1, 1, 2, 3]), zone=rng.choice(["a", "b"]), x=rng.uniform(-2500, 2500), z=rng.uniform(-2500, 2500),
                     on=rng.random() < 0.8, free=rng.random() < 0.7) for i in range(1, 9)}
    t = 0.0
    for step in range(60):
        t += 1.0
        for s in ships.values():
            s["x"] += rng.uniform(-150, 150)
            s["z"] += rng.uniform(-150, 150)
            if rng.random() < 0.05:
                s["on"] = not s["on"]
            if rng.random() < 0.15:
                s["free"] = not s["free"]
            if rng.random() < 0.02:
                s["fam"] = rng.choice([0, 1, 2, 3])
        if rng.random() < 0.1:
            lines.append(f"ready {t} {rng.randint(1, 8)}")
        if rng.random() < 0.1:
            lines.append(f"asm {t} {rng.randint(1, 8)}")
        order = sorted(ships) if rng.random() < 0.5 else sorted(ships, reverse=True)
        mem = " ".join(f"{i} {ships[i]['fam']} {ships[i]['zone']} {ships[i]['x']!r} 300.0 {ships[i]['z']!r} {1 if ships[i]['free'] else 0}"
                       for i in order if ships[i]["on"])
        lines.append(f"upd {t} {mem}")
    return lines


def run():
    jc, jv = javac()
    node = shutil.which("node")
    viewer = VIEWER.read_text(encoding="utf-8")
    blocks = {n: block(viewer, n) for n in ("taov_flight_model", "tac_planner", "ga_planner", "ga_flight", "ga_flight_sim")}
    if jc is None or node is None or None in blocks.values():
        check(False, "javac, node and the viewer blocks are available")
        return
    rng = random.Random(1027)
    cases = [plan_case(rng) for _ in range(800)]
    hist = []
    for _ in range(40):
        hist += book_history(rng)
    srcs = [str(SRC / "ai/tac" / f) for f in ("TacV.java", "TacMode.java", "TacPicture.java", "TacMemory.java", "TacCommand.java", "TacPlanner.java",
                                              "GaMode.java", "GaPicture.java", "GaMemory.java", "GaCommand.java", "GaPlanner.java", "GaRoster.java",
                                              "GaFlight.java", "GaWing.java", "GaFlightBook.java", "GaFlightMember.java", "GaDropOrder.java", "GaDropRun.java")]
    srcs.append(str(SRC / "radionet/AirdropCatalog.java"))
    srcs += [str(SRC / "compat/taov/TaovFlightEnvelope.java"), str(SRC / "munition/BombBallistics.java"), str(SRC / "munition/BombDrag.java")]
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        data, bdata = tmp / "cases.txt", tmp / "book.txt"
        data.write_text("\n".join(" ".join(repr(float(x)) for x in pic + mem + wing) for pic, mem, wing in cases), encoding="utf-8")
        bdata.write_text("\n".join(hist), encoding="utf-8")
        (tmp / "GfHarness.java").write_text(JAVA_HARNESS, encoding="utf-8")
        (tmp / "GfRules.java").write_text(RULES_HARNESS, encoding="utf-8")
        out = tmp / "out"
        r = subprocess.run([str(jc), "-J-Duser.language=en", "-encoding", "UTF-8", "-proc:none", "-d", str(out)] + srcs + [str(tmp / "GfHarness.java"), str(tmp / "GfRules.java")],
                           capture_output=True, text=True, errors="replace")
        check(r.returncode == 0, "the pure formation core compiles alone (no Minecraft types)" + ("" if r.returncode == 0 else ": " + r.stderr[-1500:]))
        if r.returncode != 0:
            return
        env = dict(os.environ)
        env.pop("JAVA_TOOL_OPTIONS", None)
        r = subprocess.run([str(jv), "-cp", str(out), "GfRules"], capture_output=True, text=True, env=env, encoding="utf-8")
        print(r.stdout.strip())
        check(r.returncode == 0, "GaFlightBook / GaFlight rules (javac harness)")
        r = subprocess.run([str(jv), "-cp", str(out), "GfHarness", str(data), str(bdata)], capture_output=True, text=True, env=env, encoding="utf-8")
        if r.returncode != 0:
            check(False, "Java harness runs: " + r.stderr[-800:])
            return
        java = json.loads(r.stdout)
        js_file = tmp / "drive.js"
        js_file.write_text(blocks["tac_planner"] + blocks["ga_planner"] + blocks["ga_flight"] + JS_DRIVER % json.dumps(MODES), encoding="utf-8")
        r = subprocess.run([node, str(js_file), str(data), str(bdata)], capture_output=True, text=True, encoding="utf-8")
        if r.returncode != 0:
            check(False, "viewer formation core runs under node: " + r.stderr[-800:])
            return
        js = json.loads(r.stdout)
        bad = [i for i, (a, b) in enumerate(zip(java["plan"], js["plan"])) if not close(a, b)]
        check(len(java["plan"]) == len(js["plan"]) == len(cases) and not bad,
              f"Java and the viewer plan the same on {len(cases)} formation pictures" + ("" if not bad else f" ({len(bad)} differ; first #{bad[0]}: {java['plan'][bad[0]]} vs {js['plan'][bad[0]]})"))
        modes = {c["mode"] for c in java["plan"]}
        roles = {(int(cases[i][2][0]), c["mode"]) for i, c in enumerate(java["plan"])}
        joins = sum(1 for i, c in enumerate(java["plan"]) if cases[i][2][0] == 2 and not cases[i][2][-2] and c["wing"]["inRun"])
        check({"FORM", "DIVE", "ORBIT"} <= modes and (2, "FORM") in roles and joins > 10,
              f"the random set reaches FORM, DIVE, ORBIT; wingmen holding slots and {joins} run joins")
        fin = all(all(math.isfinite(x) for x in c["dir"]) and abs(math.sqrt(sum(x * x for x in c["dir"])) - 1) < 1e-9 and 25 - 1e-9 <= c["speed"] <= 55 + 45 + 1e-9
                  for c in java["plan"])
        check(fin, "always a finite unit direction and a speed inside the planner's band")
        bbad = [i for i, (a, b) in enumerate(zip(java["book"], js["book"])) if not close(a, b)]
        nform = sum(1 for s in java["book"] if s["flights"])
        check(len(java["book"]) == len(js["book"]) and not bbad and nform > 100,
              f"Java and the viewer keep the same flights over {len(java['book'])} book updates ({nform} with flights)"
              + ("" if not bbad else f"; first #{bbad[0]}: {java['book'][bbad[0]]} vs {js['book'][bbad[0]]}"))
        # closed loop
        sim_file = tmp / "sim.js"
        sim_file.write_text("\n".join(blocks[n] for n in ("taov_flight_model", "tac_planner", "ga_planner", "ga_flight", "ga_flight_sim")) + SIM_DRIVER, encoding="utf-8")
        r = subprocess.run([node, str(sim_file)], capture_output=True, text=True, encoding="utf-8")
        if r.returncode != 0:
            check(False, "formation closed loop runs: " + r.stderr[-800:])
            return
        res = json.loads(r.stdout)
    sim_checks(res)


def runs_by_pass(st, lead):
    """Runs grouped by the lead's run start: [(t, [ids that started within 12 s after it])]."""
    out = []
    for x in st["runs"]:
        if x["id"] == lead and x["role"] == 1:
            out.append((x["t"], sorted(y["id"] for y in st["runs"] if 0 <= y["t"] - x["t"] <= 12)))
    return out


def sim_checks(res):
    worst_clear = min(v["stats"]["minClear"] for v in res.values())
    worst_sep = min(v["stats"]["minSep"] for v in res.values())
    check(worst_clear > 30 and worst_sep > 45 and not any(v["stats"]["nan"] for v in res.values()),
          f"{len(res)} closed-loop runs of 240 s: never under {worst_clear:.0f} m, no two jets closer than {worst_sep:.0f} m, no NaN")
    b3 = res["fl_bomb3"]["stats"]
    first = b3["holdLift"][0] if b3["holdLift"] else None
    passes = runs_by_pass(b3, 1)
    starts = {x["id"]: x["r"] for x in b3["runs"] if passes and abs(x["t"] - passes[0][0]) < 2}
    check(b3["flights"][0]["flights"] == [[1, 2, 3]] and first and first["formed"] and first["members"] == 3
          and passes and all(ids == [1, 2, 3] for _, ids in passes) and len(passes) >= 2,
          f"three bomb jets: one flight from the start, assembled in their slots at {first['t'] if first else 0:.0f} s before any pass, "
          f"{len(passes)} passes all three together")
    check(starts and starts[2] > starts[1] + 100 and starts[3] > starts[2] + 50,
          f"run in on lanes behind the lead: run starts {', '.join(f'#{k} {v:.0f} m' for k, v in sorted(starts.items()))} from the target")
    im = [i for i in b3["impacts"] if i["kind"] == "high"]
    ac, al = [i["across"] for i in im], [i["along"] for i in im]
    per = {k: sum(1 for i in im if i["id"] == k) for k in (1, 2, 3)}
    check(len(im) >= 36 and max(ac) - min(ac) >= 55 and max(al) - min(al) >= 40 and all(n >= 12 for n in per.values())
          and min(i["across"] for i in im if i["id"] == 3) < -20 < 20 < max(i["across"] for i in im if i["id"] == 2),
          f"bomb carpet (\"一起轰炸成轰炸面\"): {len(im)} bombs over {max(al) - min(al):.0f} m along x {max(ac) - min(ac):.0f} m across "
          f"(one jet's stick: ~50 x 6 m), #2 on the right lane, #3 on the left, per jet {per}")
    d2 = res["fl_dive2"]["stats"]
    rk = [i for i in d2["impacts"] if i["kind"] == "rocket"]
    w_ac = [i["across"] for i in rk if i["id"] == 2]
    l_ac = [i["across"] for i in rk if i["id"] == 1]
    check(d2["flights"][0]["flights"] == [[1, 2]] and runs_by_pass(d2, 1) and all(ids == [1, 2] for _, ids in runs_by_pass(d2, 1))
          and w_ac and l_ac and sum(w_ac) / len(w_ac) > sum(l_ac) / len(l_ac) + 12 and max(w_ac) > 25,
          f"jh17 + jh17-s25 (one family): together every pass, the wingman's rockets on the next rectangle "
          f"(lead across {min(l_ac):.0f}..{max(l_ac):.0f} m, wingman {min(w_ac):.0f}..{max(w_ac):.0f} m)")
    jn = res["fl_join"]["stats"]
    formed_at = next((f["t"] for f in jn["flights"] if f["flights"]), None)
    solo_before = [x for x in jn["runs"] if x["role"] == 0 and formed_at is not None and x["t"] < formed_at]
    together = runs_by_pass(jn, 1)
    check(formed_at is not None and len(solo_before) >= 2 and {x["id"] for x in solo_before} == {1, 2} and together and together[0][1] == [1, 2]
          and together[0][0] > formed_at,
          f"a lone jet attacks alone; once both have finished a pass within 1500 m they team up ({formed_at:.0f} s) and the next pass is together"
          if formed_at is not None else "fl_join: never teamed up")
    ls = res["fl_lost"]["stats"]
    after = [f for f in ls["flights"] if f["t"] >= 26]
    lp = runs_by_pass(ls, 2)
    check(ls["flights"][0]["flights"] == [[1, 2, 3]] and after and after[0]["flights"] == [[2, 3]] and lp and all(ids == [2, 3] for _, ids in lp)
          and sum(1 for i in ls["impacts"] if i["id"] == 3) >= 12,
          "lead shot down while assembling: #2 leads, #3 stays its wingman, both bomb (\"补位继续\")")
    ms = res["fl_missile"]
    defended = [d for d in ms["stats"]["defended"] if d["id"] == 2]
    later = [x for x in ms["stats"]["runs"] if x["id"] == 2 and defended and x["t"] > defended[-1]["t"]]
    modes2 = [m["mode"] for m in next(j for j in ms["jets"] if j["id"] == 2)["modes"]]
    check(defended and later and "FORM" in modes2[modes2.index("DEFEND_MISSILE") + 1:],
          f"wingman beams a missile at {defended[0]['t']:.0f} s, back in its slot, then in {len(later)} runs" if defended else "fl_missile: no defence")
    mx = res["fl_mixed"]["stats"]
    check(all(not f["flights"] for f in mx["flights"]) and mx["soloPasses"] >= 4, "unknown teams, 500 m apart: both attack alone")
    pair = res["fl_strike"]["stats"]
    drops = [s for s in pair["releases"] if s["lead"] == s["id"] == 2 and s["pass"] == 0]
    guns = [s for s in pair["gunOrders"] if s["lead"] == 2 and s["id"] == 1 and s["pass"] == 0]
    check(pair["flights"][0]["flights"] == [[2, 1]] and len(drops) == 6 and len(guns) > 1
          and max(drops[0]["t"], guns[0]["t"]) <= min(drops[-1]["t"], guns[-1]["t"]),
          f'mixed pair, first pass: {len(drops)} planned bomb releases and {len(guns)} ticks with gun orders')
    jd = res["fl_jdam2"]
    jp = runs_by_pass(jd["stats"], 1)
    modes = {j["id"]: [m["mode"] for m in j["modes"]] for j in jd["jets"]}
    check(jp and all(ids == [1, 2] for _, ids in jp) and len(jd["stats"]["releases"]) >= 4 and all(modes[k].count("SEPARATE") <= 4 for k in modes),
          f"two JDAM jets: {len(jp)} tosses together, the wingman 300 m behind on the right lane, both U-turn right (hull-too-close at most "
          f"{max(modes[k].count('SEPARATE') for k in modes)} times)")


def wiring():
    gp = (SRC / "ai/tac/GaPilot.java").read_text(encoding="utf-8")
    gd = (SRC / "ai/tac/GaDriver.java").read_text(encoding="utf-8")
    cap = (SRC / "campaign/CampaignAiPilots.java").read_text(encoding="utf-8")
    jt = (SRC / "ai/tac/JdamTrack.java").read_text(encoding="utf-8")
    check("GaCommand c = GaFlight.plan(p, memory, flight);" in gp and "GaPlanner.plan(p, memory)" not in gp, "GaPilot flies GaFlight.plan with its GaWing")
    check("if (flight.role == GaWing.WING && leadTarget != null && fixed == null)" in gp and "GaSense.now(l, leadTarget, own)" in gp,
          "a wingman attacks its lead's target (still checked against the world)")
    check("GaFlight.laneOffset(flight)" in gp and ".add(b.offset)" in gp and "final net.minecraft.world.phys.Vec3 offset;" in jt,
          "a wingman's JDAM GPS point is its lane beside the target")
    check("flights(l, world);" in gd and "BOOKS.clear();" in gd and "book.update(t, now);" in gd and "GaFlight.family(p.loadout)" in gd
          and "CampaignAiPilots.zone(row.getKey())" in gd and "!GaFlight.busy(p.memory.phase)" in gd and "l.getGameTime() % FLIGHT_EVERY == 0" in gd,
          "GaDriver: a book per world, updated every second over its pilots (family, zone, free)")
    check("book.markReady(lead)" in gd and "book.assembled(lead, t)" in gd and "GaFlight.ASSEMBLE_MAX" in gd and "w.leadPass = lp.memory.passes;" in gd
          and "p.leadTarget = lp.target;" in gd and "p.fixed != null" in gd,
          "GaDriver: lead holds until its wingmen are in their slots (or 90 s), wingmen get the lead's state and target; a nuke on a fixed point stays out")
    # SH-1: warships keep their own fleet key (ZONES, set only by CampaignAiPilots.ship); aircraft still fall back to their stronghold centre
    check('public static synchronized String zone(long sid){Vec3 c=FLOWN.get(sid);if(c==null)return null;String z=ZONES.get(sid);return z!=null?z:"site:"' in cap
          and cap.count("ZONES.put(") == 1 and "ZONES.put(sid,\"fleet:\"" in cap[cap.index("static void ship("):],
          "CampaignAiPilots.zone: the stronghold a campaign hull flies for (only the same control zone teams up)")
    for name in ("GaFlight.java", "GaFlightBook.java", "GaWing.java", "GaFlightMember.java"):
        code = re.sub(r"/\*.*?\*/|//[^\n]*", "", (SRC / "ai/tac" / name).read_text(encoding="utf-8"), flags=re.S)
        check("->" not in code and "::" not in code and not re.search(r"new [\w.<>]+\([^)]*\)\s*\{", code), name + ": no lambdas or anonymous classes (tick path)")
    seg = gd[gd.index("static void flights("):gd.index("public static String nukeAt(")]
    check("->" not in seg and "::" not in seg, "GaDriver.flights: no lambdas")
    check("FORM(\"编队跟随\")" in (SRC / "ai/tac/GaMode.java").read_text(encoding="utf-8"), "GaMode.FORM appended (existing modes keep their order)")


run()
wiring()
print(f"test_ga_flight: pass={PASS} fail={FAIL}")
sys.exit(1 if FAIL else 0)
