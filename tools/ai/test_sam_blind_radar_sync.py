#!/usr/bin/env python3
"""SL-1 + RS-1 (user 11-03: "失导的防空导弹失去制导后改成尽快自毁 / 雷达同步刷屏"). Offline, no Minecraft.

  B  real SyncRequestBackoff (javac, BlockPos stub): three stale sources drawn every frame (60 fps, 30 min, never answer)
     -> requests per position; the old single "last position" slot is modelled for comparison (it alternated, so every
     frame re-sent). A source whose feed arrives goes back to 1.5 s at once.
  W  wiring: both renderers use the per-position backoff (single slot gone); server miss line once per 5 min per position
     with player / owning ship / chunkLoaded / request count.
  I  IR SAM: blind counter only on no TRACK / MEMORY / midcourse, reset when guided; 1 s after a lost lock, 2 s never locked;
     the antiair trail self-destructs through the same explode procedure and returns; logged as [terminal].
  M  mutants.

Run: python tools/ai/test_sam_blind_radar_sync.py            (must PASS)
     python tools/ai/test_sam_blind_radar_sync.py --rev REV  (pre-fix tree: must FAIL)
"""
import re
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = "src/main/java/com/yourname/radaraddon/"
FILES = {"bo": "client/display/SyncRequestBackoff.java", "ar": "client/AirborneRadarBlockEntityRenderer.java",
         "sd": "client/display/SensorDisplayRenderer.java", "rs": "network/RequestSyncPacket.java",
         "ir": "guidance/ir/IrSeekerFlight.java", "tr": "bread/procedures/AntiairmissiletrailProcedure.java"}


def read(rev, rel):
    if rev is None:
        f = ROOT / J / rel
        return f.read_text(encoding="utf-8") if f.exists() else ""
    r = subprocess.run(["git", "show", f"{rev}:{J}{rel}"], cwd=ROOT, capture_output=True, text=True, encoding="utf-8")
    return r.stdout if r.returncode == 0 else ""


BLOCKPOS = """package net.minecraft.core;
public class BlockPos { final int x,y,z; public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
  public BlockPos immutable(){return this;}
  @Override public boolean equals(Object o){return o instanceof BlockPos b&&b.x==x&&b.y==y&&b.z==z;}
  @Override public int hashCode(){return (x*31+y)*31+z;} }
"""
HARNESS = """import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.client.display.SyncRequestBackoff;
public class H { public static void main(String[] a){
  BlockPos[] p={new BlockPos(-28559374,99,12290040),new BlockPos(-28559374,99,12290042),new BlockPos(-28559374,99,12290043)};
  int[] n=new int[3]; long frame=1000/60; long end=30L*60*1000;
  for(long t=0;t<end;t+=frame) for(int i=0;i<3;i++) if(SyncRequestBackoff.allow(p[i],0L,t)) n[i]++;
  // a live source: feed arrives 100 ms after every request
  BlockPos live=new BlockPos(1,2,3); long feed=0; int m=0;
  for(long t=0;t<60_000;t+=frame){ if(SyncRequestBackoff.allow(live,feed,t)){m++;feed=t+100;} }
  // a dead source that comes back: after 10 min silent, feed starts arriving
  BlockPos back=new BlockPos(4,5,6); long f2=0; long firstAfter=-1; long lastReq=0;
  for(long t=0;t<20L*60*1000;t+=frame){ if(SyncRequestBackoff.allow(back,f2,t)){ if(t>=600_000&&f2==0){f2=t+100;} else if(f2>0&&firstAfter<0&&t>f2){firstAfter=t-lastReq;} lastReq=t; } }
  System.out.println(n[0]+" "+n[1]+" "+n[2]+" "+m+" "+firstAfter);
}}
"""


def sim(src):
    if not src["bo"]:
        return [(False, "B SyncRequestBackoff present")]
    with tempfile.TemporaryDirectory() as td:
        d = Path(td)
        (d / "net/minecraft/core").mkdir(parents=True)
        (d / "net/minecraft/core/BlockPos.java").write_text(BLOCKPOS)
        (d / "com/yourname/radaraddon/client/display").mkdir(parents=True)
        (d / "com/yourname/radaraddon/client/display/SyncRequestBackoff.java").write_text(src["bo"])
        (d / "H.java").write_text(HARNESS)
        srcs = [str(x) for x in d.rglob("*.java")]
        r = subprocess.run(["javac", "-d", td] + srcs, capture_output=True, text=True)
        if r.returncode != 0:
            return [(False, "B compiles: " + r.stderr[-400:])]
        out = subprocess.run(["java", "-cp", td, "H"], capture_output=True, text=True).stdout.split()
    a, b, c, live, back = (int(x) for x in out)
    old = 30 * 60 * 60  # single slot with 3 alternating sources: every frame re-sends (never same as last)
    return [
        (max(a, b, c) <= 40, f"B 3 dead sources, 30 min: {a}/{b}/{c} requests each (old single slot: ~{old} each)"),
        (min(a, b, c) >= 25, "B a dead source is still retried about once a minute (can come back)"),
        (35 <= live <= 41, f"B live source keeps the 1.5 s cadence ({live}/min)"),
        (0 < back <= 1600, f"B source back after 10 min silent: next request {back} ms later (interval reset)"),
    ]


def wiring(src):
    ar, sd, rs = src["ar"], src["sd"], src["rs"]
    return [
        ("SyncRequestBackoff.allow(source, f == null ? 0L : f.updatedAtMs, now)" in ar and "lastSyncPos" not in ar,
         "W airborne radar renderer: per-position backoff, single slot gone"),
        ("SyncRequestBackoff.allow(source, feedAt, now)" in sd and "lastSyncPos" not in sd, "W sensor display renderer: per-position backoff"),
        ("MISS_LOG_MS = 300_000L" in rs and "loadedShipOwningCell" in rs and "chunkLoaded" in rs and "requestsSinceLastLine" in rs
         and "m[1]++; return;" in rs, "W server miss: one line / 5 min / position, with evidence and request count"),
    ]


def ir(src):
    s, t = src["ir"], src["tr"]
    body = s[s.find("public static boolean tick(ServerLevel l,Entity m)"):s.find("public static boolean blindTooLong")]
    g = "boolean guided=s.outcome==IrSeekerStep.TRACK||s.outcome==IrSeekerStep.MEMORY||midcourse!=null;"
    tp = t.find("IrSeekerFlight.tick(irLevel, missile)")
    return [
        (g in body and "if(guided){t.remove(NBT_BLIND);" in body and "else t.putInt(NBT_BLIND,t.getInt(NBT_BLIND)+1);" in body,
         "I blind counter: +1 only without TRACK / MEMORY / midcourse, reset when guided"),
        (body.find("if(AamDropSafe.inFreefall(m)||AamDropSafe.isDud(m)||m.tickCount<RAIL_TICKS)return true;") < body.find(g),
         "I rail / freefall / dud ticks not counted"),
        ("LOST_DESTRUCT_TICKS=20,SEARCH_DESTRUCT_TICKS=40" in s and "t.getBoolean(NBT_HAD_LOCK)?LOST_DESTRUCT_TICKS:SEARCH_DESTRUCT_TICKS" in s,
         "I 1 s after a lost lock, 2 s never locked"),
        (tp > 0 and t.find("IrSeekerFlight.blindTooLong(missile)") > tp
         and re.search(r"blindTooLong\(missile\)\) \{.*?PortableantiairmissileexplodeProcedure\.execute\(world, x, y, z, missile\);\s*return;", t, re.S)
         and "TerminalDiag.note(\"ir_sam_blind_destruct\"" in t, "I antiair trail self-destructs (same explode procedure), logged"),
        ("MissileBurnout.shouldExpire(missile, flyBudget)" in t, "I envelope expiry kept as the outer limit"),
    ]


MUTANTS = [
    ("backoff never grows", "bo", "Math.min(MAX_MS, s[1] * 2L)", "MIN_MS"),
    ("no reset on feed", "bo", "long interval = answered ? MIN_MS : s[1];", "long interval = s[1];"),
    ("guided not reset", "ir", "if(guided){t.remove(NBT_BLIND);", "if(guided){"),
    ("no destruct call", "tr", "PortableantiairmissileexplodeProcedure.execute(world, x, y, z, missile);\n\t\t\t\treturn;", "return;"),
]


def run(src, quiet=False):
    res = sim(src) + wiring(src) + ir(src)
    if not quiet:
        for ok, n in res:
            print(("PASS " if ok else "FAIL ") + n)
    return [n for ok, n in res if not ok]


def main():
    rev = sys.argv[sys.argv.index("--rev") + 1] if "--rev" in sys.argv else None
    src = {k: read(rev, v) for k, v in FILES.items()}
    failed = run(src)
    rc = 0 if not failed else 1
    if rev is None and not failed:
        for name, k, a, b in MUTANTS:
            if a not in src[k]:
                print("FAIL mutant anchor missing: " + name); rc = 1; continue
            m = dict(src); m[k] = src[k].replace(a, b, 1)
            caught = run(m, quiet=True)
            print(("PASS mutant caught: " if caught else "FAIL mutant survived: ") + name)
            rc |= 0 if caught else 1
    print(f"test_sam_blind_radar_sync: {'PASS' if rc == 0 else 'FAIL'} ({len(failed)} failed); compile/live NOT_RUN")
    return rc


if __name__ == "__main__":
    sys.exit(main())
