#!/usr/bin/env python3
"""spark fKrdOefO27 (11-03, integrated server, 1 player): two of our main-thread costs.

1. GroundTacSight.rayClear / CampaignSight.pathLoaded sampled the line every 4 blocks for loaded chunks; a line cutting a
   chunk corner between two samples passed the check, and VS's clip then loaded that chunk on the main thread
   (getChunkBlocking under GroundTacSight.rayClear, 0.92 s). Now ChunkLineLoaded walks the chunk grid exactly.
2. CampaignRoadJournal.save wrote a GZIPOutputStream through DataOutputStream with no buffer: every writeInt/writeLong
   ran Deflater.deflate (1.58 s on the main thread at save). Now buffered (load too).

Checks: the real ChunkLineLoaded (javac) against dense brute-force sampling on random rays (never misses a crossed
chunk, never asks for a chunk far off the line), wiring, mutants. MC not available offline; compile/live NOT_RUN.
"""
import re, shutil, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
fails = 0


def check(ok, what):
    global fails
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        fails += 1


HARNESS = r'''
import com.yourname.radaraddon.ai.ground.ChunkLineLoaded;
import java.util.*;
public class Harness {
  public static void main(String[] a) {
    Random r = new Random(1103);
    int missed = 0, far = 0, rays = 2000;
    for (int i = 0; i < rays; i++) {
      double ax = r.nextDouble() * 64, az = r.nextDouble() * 64;
      double ang = r.nextDouble() * Math.PI * 2, len = 1 + r.nextDouble() * 400;
      if (i % 50 == 0) { ang = Math.PI / 4; ax = 16 * r.nextInt(4); az = 16 * r.nextInt(4); } // exact corners
      double bx = ax + Math.cos(ang) * len, bz = az + Math.sin(ang) * len;
      Set<Long> asked = new HashSet<>();
      ChunkLineLoaded.all(ax, az, bx, bz, (cx, cz) -> { asked.add(((long) cx << 32) ^ (cz & 0xffffffffL)); return true; });
      int n = (int) Math.ceil(len / 0.01);
      for (int k = 0; k <= n; k++) {
        double f = (double) k / n;
        int cx = (int) Math.floor((ax + (bx - ax) * f) / 16.0), cz = (int) Math.floor((az + (bz - az) * f) / 16.0);
        if (!asked.contains(((long) cx << 32) ^ (cz & 0xffffffffL))) { missed++; break; }
      }
      for (long key : asked) {
        int cx = (int) (key >> 32), cz = (int) key;
        double px = cx * 16 + 8, pz = cz * 16 + 8;
        double vx = bx - ax, vz = bz - az, t = Math.max(0, Math.min(1, ((px - ax) * vx + (pz - az) * vz) / (vx * vx + vz * vz)));
        double d = Math.hypot(ax + vx * t - px, az + vz * t - pz);
        if (d > 16 * Math.sqrt(2) + 1e-6) { far++; break; }
      }
    }
    // an unloaded chunk anywhere on the line stops the walk
    boolean stops = !ChunkLineLoaded.all(1, 1, 100, 1, (cx, cz) -> cx != 3);
    // corner case: line through (16,16) diagonally from (8,8) to (24,24) must also ask (1,0) and (0,1)
    Set<String> c = new HashSet<>();
    ChunkLineLoaded.all(8, 8, 24, 24, (cx, cz) -> { c.add(cx + "," + cz); return true; });
    boolean corner = c.contains("1,0") && c.contains("0,1") && c.contains("1,1");
    System.out.println("missed=" + missed + " far=" + far + " stops=" + stops + " corner=" + corner);
  }
}
'''


def run_harness(src_text):
    tmp = Path(tempfile.mkdtemp(prefix="spark1103-"))
    try:
        pkg = tmp / "com/yourname/radaraddon/ai/ground"
        pkg.mkdir(parents=True)
        (pkg / "ChunkLineLoaded.java").write_text(src_text, encoding="utf-8")
        (tmp / "Harness.java").write_text(HARNESS, encoding="utf-8")
        out = tmp / "out"
        r = subprocess.run(["javac", "-d", str(out), str(pkg / "ChunkLineLoaded.java"), str(tmp / "Harness.java")],
                           capture_output=True, text=True)
        if r.returncode != 0:
            return None
        r = subprocess.run(["java", "-cp", str(out), "Harness"], capture_output=True, text=True, timeout=300)
        m = re.search(r"missed=(\d+) far=(\d+) stops=(\w+) corner=(\w+)", r.stdout)
        return None if not m else (int(m[1]), int(m[2]), m[3] == "true", m[4] == "true")
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def good(res):
    return res is not None and res[0] == 0 and res[1] == 0 and res[2] and res[3]


cll = (J / "ai/ground/ChunkLineLoaded.java").read_text(encoding="utf-8")
res = run_harness(cll)
check(res is not None, f"javac + run of the real ChunkLineLoaded ({res})")
if res is not None:
    check(res[0] == 0, "2000 random rays: no crossed chunk is ever skipped (dense 0.01-block sampling)")
    check(res[1] == 0, "never asks for a chunk off the line")
    check(res[2], "an unloaded chunk on the line fails the check")
    check(res[3], "a ray through a chunk corner checks both side chunks")

sight = (J / "ai/ground/GroundTacSight.java").read_text(encoding="utf-8")
camp = (J / "campaign/CampaignSight.java").read_text(encoding="utf-8")
journal = (J / "campaign/CampaignRoadJournal.java").read_text(encoding="utf-8")


def wiring(sight, camp, journal):
    return [
        ("ChunkLineLoaded.all(ax, az, bx, bz, (cx, cz) -> level.getChunkSource().getChunkNow(cx, cz) != null)" in sight,
         "GroundTacSight.rayClear uses the exact walk (getChunkNow only)"),
        ("ChunkLineLoaded.all(a.x, a.z, b.x, b.z, (cx, cz) -> l.getChunkSource().getChunkNow(cx, cz) != null)" in camp,
         "CampaignSight.pathLoaded uses the exact walk"),
        ("new java.io.BufferedOutputStream(new GZIPOutputStream(" in journal, "road journal save is buffered"),
        ("new java.io.BufferedInputStream(new GZIPInputStream(" in journal, "road journal load is buffered"),
        (re.search(r"^public final class ChunkLineLoaded", cll, re.M) is not None, "ChunkLineLoaded is top-level"),
    ]


for ok, what in wiring(sight, camp, journal):
    check(ok, what)

# mutants
m_corner = cll.replace("if (!loaded.at(cx + sx, cz) || !loaded.at(cx, cz + sz)) return false;", "", 1)
check(m_corner != cll and not good(run_harness(m_corner)), "mutant caught: corner side cells not checked")
m_stop = cll.replace("if (!loaded.at(cx, cz)) return false;\n\t\t}", "\n\t\t}", 1)
check(m_stop != cll and not good(run_harness(m_stop)), "mutant caught: walked cells not checked")
m_buf = journal.replace("new java.io.BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(file(server)), 1 << 16), 1 << 16)",
                        "new GZIPOutputStream(Files.newOutputStream(file(server)))", 1)
check(m_buf != journal and not all(ok for ok, _ in wiring(sight, camp, m_buf)), "mutant caught: unbuffered save")

print(f"test_spark_1103: {'PASS' if not fails else 'FAIL'} ({fails} failed); compile/live NOT_RUN")
sys.exit(1 if fails else 0)
