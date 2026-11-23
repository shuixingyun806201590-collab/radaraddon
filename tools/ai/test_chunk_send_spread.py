#!/usr/bin/env python3
"""VSPEED-3: ChunkSendQueue (owed chunks, nearest first, capped) and ChunkSendOwed (when sends are spread) run as they are, with mutations."""
import shutil, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DIR = ROOT / "src/main/java/com/yourname/radaraddon/world"
NAMES = ["ChunkSendQueue", "ChunkSendOwed"]
PASS = FAIL = 0


def check(c, m):
    global PASS, FAIL
    if c: PASS += 1
    else:
        FAIL += 1; print("FAIL", m)


PROBE = r"""package com.yourname.radaraddon.world;
import java.util.*;
public class Probe { public static void main(String[] a){
  long k=ChunkSendQueue.key(-5,123456), k2=ChunkSendQueue.key(Integer.MIN_VALUE,Integer.MAX_VALUE);
  System.out.println("KEY x="+ChunkSendQueue.x(k)+" z="+ChunkSendQueue.z(k)+" x2="+ChunkSendQueue.x(k2)+" z2="+ChunkSendQueue.z(k2)+" asLong="+(k==((-5&0xFFFFFFFFL)|((long)123456&0xFFFFFFFFL)<<32)));
  // nearest first: by the larger axis, then the true distance; around a player at (100,-50)
  ChunkSendQueue q=new ChunkSendQueue(); int[][] pts={{110,-50},{103,-47},{100,-45},{104,-50},{97,-53},{100,-56},{106,-44}};
  for(int[] p:pts) q.offer(ChunkSendQueue.key(p[0],p[1]));
  boolean dup=q.offer(ChunkSendQueue.key(104,-50)); int sizeAfterDup=q.size();
  long[] out=new long[16]; int n=q.take(100,-50,3,out); StringBuilder sb=new StringBuilder();
  for(int i=0;i<n;i++) sb.append(ChunkSendQueue.x(out[i])).append(',').append(ChunkSendQueue.z(out[i])).append(';');
  int n2=q.take(100,-50,16,out); StringBuilder sb2=new StringBuilder(); for(int i=0;i<n2;i++) sb2.append(ChunkSendQueue.x(out[i])).append(',').append(ChunkSendQueue.z(out[i])).append(';');
  System.out.println("ORDER first="+sb+" rest="+sb2+" dup="+dup+" size="+sizeAfterDup+" empty="+q.size());
  // capped: one more than MOST is refused, and nothing is lost of what was taken
  ChunkSendQueue c=new ChunkSendQueue(); int took=0; for(int i=0;i<ChunkSendQueue.MOST+10;i++) if(c.offer(ChunkSendQueue.key(i,0))) took++;
  System.out.println("CAP took="+took+" size="+c.size()+" refused="+(!c.offer(ChunkSendQueue.key(-1,-1)))+" again="+c.offer(ChunkSendQueue.key(5,0)));
  // random offers / removes / takes against a plain set
  Random r=new Random(7); ChunkSendQueue m=new ChunkSendQueue(); Set<Long> model=new HashSet<>(); int bad=0;
  for(int i=0;i<20000;i++){ long kk=ChunkSendQueue.key(r.nextInt(40)-20,r.nextInt(40)-20); int op=r.nextInt(10);
   if(op<5){ m.offer(kk); model.add(kk);} else if(op<9){ if(m.remove(kk)!=model.remove(kk)) bad++; }
   else { long[] o=new long[3]; int t=m.take(r.nextInt(10),r.nextInt(10),3,o); for(int j=0;j<t;j++) if(!model.remove(o[j])) bad++; }
   if(m.size()!=model.size()) bad++; if(m.contains(kk)!=model.contains(kk)) bad++; }
  System.out.println("MODEL bad="+bad+" size="+m.size());
  // spread: while too fast and 5 s and 100 ticks after (both); then not; idle only when nothing is owed
  long S=1_000_000_000L; ChunkSendOwed w=new ChunkSendOwed(); boolean before=w.spread(false,0,0); boolean fast=w.spread(true,10*S,200);
  boolean after4=w.spread(false,14*S,280), timeOnly=w.spread(false,16*S,250), ticksOnly=w.spread(false,14*S,400), both=w.spread(false,16*S,301);
  w.queue.offer(ChunkSendQueue.key(1,1)); boolean idleOwed=w.idle(100*S,9000); w.queue.clear(); boolean idleEmpty=w.idle(100*S,9000);
  System.out.println("SPREAD before="+before+" fast="+fast+" after4="+after4+" timeOnly="+timeOnly+" ticksOnly="+ticksOnly+" both="+both+" idleOwed="+idleOwed+" idleEmpty="+idleEmpty);
} }
"""

MUTATIONS = [
    ("taken in the order offered, not nearest first", "if (rank < bestRank) {", "if (rank < bestRank && false) {", "ChunkSendQueue", "ORDER"),
    ("nearest by the true distance only", "long rank = Math.max(dx, dz) << 32 | Math.min(0xFFFFFFFFL, dx * dx + dz * dz);", "long rank = dx * dx + dz * dz;", "ChunkSendQueue", "ORDER"),
    ("no cap", "if (size >= MOST) return false;", "", "ChunkSendQueue", "CAP"),
    ("a removal loses the last entry's place", "			at.put(last, i);\n", "", "ChunkSendQueue", "MODEL"),
    ("an owed chunk offered again is counted twice", "if (at.containsKey(key)) return true;", "", "ChunkSendQueue", "MODEL"),
    ("spread ends when either the time or the ticks have gone", "(now - fastAt < AFTER || tick - fastTick < AFTER_TICKS)", "(now - fastAt < AFTER && tick - fastTick < AFTER_TICKS)", "ChunkSendOwed", "SPREAD"),
    ("never spread after it slows down", "return fastAt != Long.MIN_VALUE && (", "return false && (", "ChunkSendOwed", "SPREAD"),
    ("forgotten with chunks still owed", "return queue.size() == 0 && !spread(false, now, tick);", "return !spread(false, now, tick);", "ChunkSendOwed", "SPREAD"),
]


def run(srcs):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac: print("SKIP: no JDK"); return None
    with tempfile.TemporaryDirectory() as t:
        t = Path(t); d = t / "src/com/yourname/radaraddon/world"; d.mkdir(parents=True)
        for n, s in srcs.items(): (d / (n + ".java")).write_text(s, encoding="utf-8")
        (d / "Probe.java").write_text(PROBE, encoding="utf-8")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-nowarn", "-d", str(t / "out")] + [str(x) for x in d.glob("*.java")], capture_output=True, text=True)
        if r.returncode: return "COMPILE " + r.stderr[-1500:]
        try:
            r = subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.world.Probe"], capture_output=True, text=True, timeout=60)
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
        "KEY": g("KEY", "x") == "-5" and g("KEY", "z") == "123456" and g("KEY", "x2") == "-2147483648" and g("KEY", "z2") == "2147483647" and g("KEY", "asLong") == "true",
        "ORDER": g("ORDER", "first") == "103,-47;97,-53;104,-50;" and g("ORDER", "rest") == "100,-45;100,-56;106,-44;110,-50;" and g("ORDER", "dup") == "true" and g("ORDER", "size") == "7" and g("ORDER", "empty") == "0",
        "CAP": g("CAP", "took") == "4096" and g("CAP", "size") == "4096" and g("CAP", "refused") == "true" and g("CAP", "again") == "true",
        "MODEL": g("MODEL", "bad") == "0",
        "SPREAD": g("SPREAD", "before") == "false" and g("SPREAD", "fast") == "true" and g("SPREAD", "after4") == "true" and g("SPREAD", "timeOnly") == "true" and g("SPREAD", "ticksOnly") == "true"
        and g("SPREAD", "both") == "false" and g("SPREAD", "idleOwed") == "false" and g("SPREAD", "idleEmpty") == "true",
    }


srcs = {n: (DIR / (n + ".java")).read_text(encoding="utf-8") for n in NAMES}
out = run(srcs)
if out is not None:
    print(out)
    check(not out.startswith("COMPILE") and "\nRUN " not in out, "compile alone (no game types), probe runs")
    v = verdicts(out)
    for k, text in {"KEY": "keys as ChunkPos.asLong, there and back", "ORDER": "nearest first (larger axis, then true distance); offered twice is once",
                    "CAP": "never more than 4096 owed; one more refused", "MODEL": "20000 random offers/removes/takes agree with a plain set",
                    "SPREAD": "spread while too fast and until both 5 s and 100 ticks have gone; forgotten only with nothing owed"}.items():
        check(v.get(k), text)
    if all(v.values()):
        for what, old, new, name, line in MUTATIONS:
            if srcs[name].count(old) != 1:
                check(False, f"mutation '{what}': place not found once"); continue
            m = run({**srcs, name: srcs[name].replace(old, new)})
            check(m is None or m.startswith("COMPILE") or "\nRUN " in m or not verdicts(m).get(line), f"mutation '{what}' goes unnoticed by {line}")
print(("PASS" if FAIL == 0 else "FAIL"), "chunk_send_spread", PASS, "passed,", FAIL, "failed")
sys.exit(1 if FAIL else 0)
