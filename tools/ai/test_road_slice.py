#!/usr/bin/env python3
"""CAMP-PERF B: the road planner's column memo (RoadColumnMemo) and its slice deadline (RoadHeights / RoadRouter put back a node
whose neighbours needed a column past the deadline). Compiles the pure campaign/road package with a probe; with mutations."""
import shutil, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CORE = ROOT / "src/main/java/com/yourname/radaraddon/campaign/road"
PASS = FAIL = 0


def check(c, m):
    global PASS, FAIL
    if c: PASS += 1
    else:
        FAIL += 1; print("FAIL", m)


PROBE = r"""package com.yourname.radaraddon.campaign.road;
import java.util.*;
public class SliceProbe {
 static RoadTerrain hills(int[] probes){ return new RoadTerrain(){
  public int floor(int x,int z){ return 64+(int)(20*Math.sin(x/97.0)*Math.cos(z/131.0)); }
  public int surface(int x,int z){ return Math.max(floor(x,z),63); }
  public int[] column(int x,int z){ probes[0]++; return new int[]{floor(x,z),surface(x,z)}; }
  public boolean blocked(int x,int z){ return false; } }; }
 static String route(boolean sliced, int[] slices){
  int[] probes={0}; RoadParams p=new RoadParams(); RoadHeights h=new RoadHeights(hills(probes),16,new RoadHeights.Columns(),p);
  RoadRouter r=new RoadRouter(h,p,null,new HashSet<>(),0,0,60,25);
  while(true){ boolean fin;
   try{ if(sliced) h.deadline(System.nanoTime()-1); fin=r.step(256); } catch(RoadHeights.OutOfTime late){ slices[0]++; fin=false; } finally{ h.deadline(Long.MAX_VALUE); }
   if(fin) break; if(slices[0]>200000) return "stuck"; }
  StringBuilder sb=new StringBuilder(); if(r.found()) for(int[] c:r.path()) sb.append(c[0]).append(',').append(c[1]).append(';'); else sb.append("none");
  return sb.toString()+"|"+probes[0];
 }
 public static void main(String[] a){
  // MEMO against a HashMap
  Random rnd=new Random(3); RoadColumnMemo m=new RoadColumnMemo(); HashMap<Long,int[]> model=new HashMap<>(); int bad=0;
  for(int i=0;i<200000;i++){ long k=RoadHeights.key(rnd.nextInt(2000)-1000,rnd.nextInt(2000)-1000); if(rnd.nextInt(3)==0){ int f=rnd.nextInt(300)-64, s=f+rnd.nextInt(10); m.put(k,f,s); model.put(k,new int[]{f,s}); }
   else { int[] x=m.get(k), y=model.get(k); if((x==null)!=(y==null)||x!=null&&(x[0]!=y[0]||x[1]!=y[1])) bad++; } }
  int[] neg=null; RoadColumnMemo m2=new RoadColumnMemo(); m2.put(RoadHeights.key(-5,7),-64,-60); neg=m2.get(RoadHeights.key(-5,7));
  System.out.println("MEMO bad="+bad+" size="+(m.size()==model.size())+" neg="+neg[0]+","+neg[1]+" absent="+(m2.get(RoadHeights.key(5,7))==null));
  // DEADLINE: the first column of a slice is fetched, the next past the deadline is refused; memoised ones are not
  int[] pr={0}; RoadHeights h=new RoadHeights(hills(pr),16,new RoadHeights.Columns(),new RoadParams()); h.fine(0,0);
  h.deadline(System.nanoTime()-1); boolean first=true, second=false, memo=true; try{ h.fine(16,0);}catch(RoadHeights.OutOfTime e){ first=false; }
  try{ h.fine(32,0);}catch(RoadHeights.OutOfTime e){ second=true; } try{ h.fine(0,0); h.fine(16,0);}catch(RoadHeights.OutOfTime e){ memo=false; }
  h.deadline(Long.MAX_VALUE); boolean free=true; try{ for(int i=0;i<50;i++) h.fine(1000+i,0);}catch(RoadHeights.OutOfTime e){ free=false; }
  System.out.println("DEADLINE first="+first+" second="+second+" memo="+memo+" free="+free);
  // ROUTE: a route held to one new column a slice ends where the free route ends, the same path, the same columns
  int[] s1={0}, s2={0}; String free1=route(false,s1), held=route(true,s2);
  System.out.println("ROUTE same="+free1.equals(held)+" found="+!free1.startsWith("none")+" slices="+(s2[0]>100)+" freeSlices="+s1[0]);
 } }
"""

MUTATIONS = [
    ("a node is taken off before the costs of its moves are had (lost when time runs out)", "            for (int d = 0; d < 16; d++) {\n                RoadNode nb = nodes.get(RoadHeights.key(cur.cx + DX[d], cur.cz + DZ[d]));\n                if (nb != null && nb.closed) { cost[d] = Double.NaN; continue; }\n                cost[d] = moveCost(cur.cx, cur.cz, d);\n                deep[d] = lastDeep;\n            }\n            open.poll();\n            cur.closed = true;\n            expansions++;\n", "            open.poll();\n            cur.closed = true;\n            expansions++;\n            for (int d = 0; d < 16; d++) {\n                RoadNode nb = nodes.get(RoadHeights.key(cur.cx + DX[d], cur.cz + DZ[d]));\n                if (nb != null && nb.closed) { cost[d] = Double.NaN; continue; }\n                cost[d] = moveCost(cur.cx, cur.cz, d);\n                deep[d] = lastDeep;\n            }\n", "RoadRouter.java", "ROUTE"),
    ("no deadline at all", "if (t0 + average > columns.deadline) throw OutOfTime.ONE;", "", "RoadHeights.java", "DEADLINE"),
    ("not even the first column of a slice", "if (columns.deadline != Long.MAX_VALUE && columns.fetchedThisSlice) {", "if (columns.deadline != Long.MAX_VALUE) {", "RoadHeights.java", "DEADLINE"),
    ("memo keys told apart by half of them", "if (k == key) return new int[]", "if ((int) k == (int) key) return new int[]", "RoadColumnMemo.java", "MEMO"),
    ("memo forgets when it grows", "			keys[i] = ok[j];\n			values[i] = ov[j];", "			if ((j & 7) != 0) { keys[i] = ok[j];\n			values[i] = ov[j]; }", "RoadColumnMemo.java", "MEMO"),
]


def run(srcs):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac: print("SKIP: no JDK"); return None
    with tempfile.TemporaryDirectory() as t:
        t = Path(t); d = t / "src/com/yourname/radaraddon/campaign/road"; d.mkdir(parents=True)
        for n, s in srcs.items(): (d / n).write_text(s, encoding="utf-8")
        (d / "SliceProbe.java").write_text(PROBE, encoding="utf-8")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-nowarn", "-d", str(t / "out")] + [str(x) for x in d.glob("*.java")], capture_output=True, text=True)
        if r.returncode: return "COMPILE " + r.stderr[-1500:]
        try:
            r = subprocess.run([java, "-Xss8m", "-cp", str(t / "out"), "com.yourname.radaraddon.campaign.road.SliceProbe"], capture_output=True, text=True, timeout=120)
        except subprocess.TimeoutExpired:
            return "\nRUN timed out"
        return r.stdout + ("\nRUN " + r.stderr[-1500:] if r.returncode else "")


def f(out, line, key):
    for row in out.splitlines():
        if row.startswith(line + " "):
            for p in row.split()[1:]:
                k, _, v = p.partition("=")
                if k == key: return v
    return None


def verdicts(out):
    g = lambda l, k: f(out, l, k)
    return {
        "MEMO": g("MEMO", "bad") == "0" and g("MEMO", "size") == "true" and g("MEMO", "neg") == "-64,-60" and g("MEMO", "absent") == "true",
        "DEADLINE": g("DEADLINE", "first") == "true" and g("DEADLINE", "second") == "true" and g("DEADLINE", "memo") == "true" and g("DEADLINE", "free") == "true",
        "ROUTE": g("ROUTE", "same") == "true" and g("ROUTE", "found") == "true" and g("ROUTE", "slices") == "true" and g("ROUTE", "freeSlices") == "0",
    }


srcs = {p.name: p.read_text(encoding="utf-8") for p in CORE.glob("*.java")}
out = run(srcs)
if out is not None:
    print(out)
    check(not out.startswith("COMPILE") and "\nRUN " not in out, "the road package compiles alone with the probe, and it runs")
    v = verdicts(out)
    for k, text in {"MEMO": "column memo (open addressing, primitive keys) agrees with a HashMap over 200 000 operations, negative keys",
                    "DEADLINE": "past the deadline only the first new column of a slice is fetched; memoised columns and no deadline are free",
                    "ROUTE": "a route held to one new column a slice finds the same path, with the same columns, as one not held"}.items():
        check(v.get(k), text)
    if all(v.values()):
        for what, old, new, name, line in MUTATIONS:
            if srcs[name].count(old) != 1:
                check(False, f"mutation '{what}': place not found once"); continue
            m = run({**srcs, name: srcs[name].replace(old, new)})
            check(m is None or m.startswith("COMPILE") or "\nRUN " in m or not verdicts(m).get(line), f"mutation '{what}' goes unnoticed by {line}")
print(("PASS" if FAIL == 0 else "FAIL"), "road_slice", PASS, "passed,", FAIL, "failed")
sys.exit(1 if FAIL else 0)
