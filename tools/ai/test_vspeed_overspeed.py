"""VSPEED-1 offline test (card docs/ai/tasks/2026-11-17-vspeed1-overspeed-chunks.md, 4.11 / 4.21).

1. The real vs2/OverspeedMath (pure Java, compiled with javac) against a Java harness:
   - lane: every chunk column the hull's footprint grown by 2 m sweeps is listed, near first; a hull whose side lies on a chunk
     border (bench s-w0: z -32..-29) also gets the column beside it. A "centre column only" lane (the s-w0 attempt) is checked
     by the same coverage assertion and must FAIL it (L3);
   - room: conservative (never past the first column not ready), 0 when the footprint touches one, columns not in the snapshot
     count as not ready (L6), the full `need` when all is ready, follows any direction (turns);
   - allowed: sqrt(2 a d), monotone, 0 for no room; newTickets: in-flight caps and the one MSPT formula (H2).
2. Source contracts: OverspeedGuard imports no VS class and never calls VSCompat (M5); VsOverspeedInducer reads the position
   with getPositionInWorld and never getPositionInShip (M5); the lane ticket has a lifespan and radius 1; the config is off by
   default (user 11-18); no new Mixin; the five hash-pinned physics classes and VsWheelInducer are unchanged against the base.
Run: python tools/ai/test_vspeed_overspeed.py      (on the base commit it fails: the classes do not exist)
"""
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
BASE_FALLBACK = "b76003c7"


def base():
    """This branch's base: where it meets the integration line (after merging integrate into it, that merge's integrate side)."""
    for ref in ("origin/integrate-20261014", "integrate-20261014"):
        r = subprocess.run(["git", "-C", str(ROOT), "merge-base", "HEAD", ref], capture_output=True, text=True)
        if r.returncode == 0 and r.stdout.strip():
            return r.stdout.strip()
    return BASE_FALLBACK
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


HARNESS = r"""
import com.yourname.radaraddon.vs2.OverspeedMath;
import java.util.*;

public class Harness {
    static int pass = 0, fail = 0;
    static void check(boolean c, String m) { if (c) pass++; else { fail++; System.out.println("FAIL " + m); } }

    /** Every column the footprint grown by 2 m covers at each 1 m along (vx, vz) up to `reach` is in `lane`. */
    static boolean covers(long[] lane, double minX, double minZ, double maxX, double maxZ, double vx, double vz, double reach) {
        Set<Long> set = new HashSet<>();
        for (long p : lane) set.add(p);
        double v = Math.hypot(vx, vz), ux = v > 0 ? vx / v : 0, uz = v > 0 ? vz / v : 0;
        for (double s = 0; s <= reach; s += 1.0) {
            int x0 = (int) Math.floor(minX + ux * s - 2) >> 4, x1 = (int) Math.floor(maxX + ux * s + 2) >> 4;
            int z0 = (int) Math.floor(minZ + uz * s - 2) >> 4, z1 = (int) Math.floor(maxZ + uz * s + 2) >> 4;
            for (int cx = x0; cx <= x1; cx++) for (int cz = z0; cz <= z1; cz++) if (!set.contains(OverspeedMath.pack(cx, cz))) return false;
        }
        return true;
    }

    /** The s-w0 attempt: one chunk per 16 m on the centre line only. */
    static long[] centreOnly(double minX, double minZ, double maxX, double maxZ, double vx, double vz, double reach) {
        LinkedHashSet<Long> out = new LinkedHashSet<>();
        double cx = (minX + maxX) / 2, cz = (minZ + maxZ) / 2, v = Math.hypot(vx, vz);
        for (double s = 0; s <= reach; s += 16) out.add(OverspeedMath.pack((int) Math.floor(cx + vx / v * s) >> 4, (int) Math.floor(cz + vz / v * s) >> 4));
        long[] r = new long[out.size()]; int i = 0; for (long p : out) r[i++] = p; return r;
    }

    public static void main(String[] a) {
        // bench hull 5x3x3 at y 200, x 104..109, z -32..-29 (side on the chunk border z = -32), 250 m/s along +x
        double minX = 104, minZ = -32, maxX = 109, maxZ = -29;
        long[] lane = OverspeedMath.lane(minX, minZ, maxX, maxZ, 250, 0, 3.0, 1024, 4096);
        check(lane.length > 0, "lane not empty");
        check(covers(lane, minX, minZ, maxX, maxZ, 250, 0, 740), "lane covers every column the grown footprint sweeps in 3 s at 250 m/s");
        Set<Long> ls = new HashSet<>(); for (long p : lane) ls.add(p);
        check(ls.contains(OverspeedMath.pack(104 >> 4, -3)) && ls.contains(OverspeedMath.pack(104 >> 4, -2)), "both columns at the z = -32 border are in the lane");
        // L3: the centre-only lane (s-w0) misses the column beside the border and must fail the same assertion
        check(!covers(centreOnly(minX, minZ, maxX, maxZ, 250, 0, 740), minX, minZ, maxX, maxZ, 250, 0, 740), "the centre-only lane (s-w0) fails the coverage check");
        // near first: the first entries are the hull's own columns
        check(OverspeedMath.x(lane[0]) == (102 >> 4) || OverspeedMath.x(lane[0]) == (104 >> 4), "the lane starts at the hull");
        boolean nearFirst = true; long lastX = Long.MIN_VALUE / 2;
        for (long p : lane) { int x = OverspeedMath.x(p); if (x < lastX - 1) nearFirst = false; lastX = Math.max(lastX, x); }
        check(nearFirst, "lane is ordered near to far");
        // reach: at least MIN_AHEAD, at most maxAhead, speed * seconds between
        long[] slow = OverspeedMath.lane(0, 0, 4, 4, 5, 0, 3.0, 1024, 4096);
        int maxX5 = Integer.MIN_VALUE; for (long p : slow) maxX5 = Math.max(maxX5, OverspeedMath.x(p));
        check(maxX5 >= (64 + 4) >> 4, "short lane still reaches MIN_AHEAD (64 m)");
        long[] capped = OverspeedMath.lane(0, 0, 4, 4, 1000, 0, 3.0, 256, 4096);
        int maxXc = Integer.MIN_VALUE; for (long p : capped) maxXc = Math.max(maxXc, OverspeedMath.x(p));
        check(maxXc <= (256 + 4 + 2 + 4) >> 4, "lane capped at laneMaxAhead");
        check(OverspeedMath.lane(0, 0, 4, 4, 250, 0, 3, 1024, 7).length == 7, "lane capped at max entries");
        // diagonal: coverage holds in any direction
        long[] diag = OverspeedMath.lane(-3, -3, 3, 3, 120, -160, 3.0, 1024, 4096);
        check(covers(diag, -3, -3, 3, 3, 120, -160, 590), "diagonal lane covers the sweep");

        // room
        long[] readyAll = OverspeedMath.sorted(lane);
        double room = OverspeedMath.room(minX, minZ, maxX, maxZ, 1, 0, readyAll, 500);
        check(room == 500, "all ready within need: room = need (" + room + ")");
        // take out the column at x chunk 20 (x 320..335) on z = -2: the footprint (grown by 2) first touches it at maxX + 2 + s = 320
        long gone = OverspeedMath.pack(20, -2);
        long[] holed = Arrays.stream(lane).filter(p -> p != gone).toArray();
        double r2 = OverspeedMath.room(minX, minZ, maxX, maxZ, 1, 0, OverspeedMath.sorted(holed), 1000);
        double touch = 320 - (maxX + 2);  // the footprint grown by FOOT = 2 m reaches x = 320 here
        check(r2 <= touch && r2 >= touch - 2 * OverspeedMath.STEP, "room stops before the first column not ready (" + r2 + " vs " + touch + ")");
        // the column beside the border (z = -3) missing must stop it as well (that is the s-w0 wall)
        long side = OverspeedMath.pack(20, -3);
        double r3 = OverspeedMath.room(minX, minZ, maxX, maxZ, 1, 0, OverspeedMath.sorted(Arrays.stream(lane).filter(p -> p != side).toArray()), 1000);
        check(r3 <= touch, "a missing side column stops the room too (" + r3 + ")");
        // L6: not in the snapshot = not ready
        check(OverspeedMath.room(minX, minZ, maxX, maxZ, 1, 0, new long[0], 500) == 0, "empty snapshot: no room");
        // a turn: the snapshot holds the +x lane only; heading +z finds no ready column
        double rz = OverspeedMath.room(minX, minZ, maxX, maxZ, 0, 1, readyAll, 500);
        check(rz < 40, "turning off the lane gives little room (" + rz + ")");
        // already touching a column not ready: 0
        long own = OverspeedMath.pack(104 >> 4, -2);
        check(OverspeedMath.room(minX, minZ, maxX, maxZ, 1, 0, OverspeedMath.sorted(Arrays.stream(lane).filter(p -> p != own).toArray()), 500) == 0, "footprint on a column not ready: room 0");

        // code review C1: the footprint moves with the reference point; a centre of mass 20 m off the box centre changes nothing
        double cx0 = (minX + maxX) / 2, cz0 = (minZ + maxZ) / 2;
        for (double d : new double[]{0, 37, 150}) {
            double atCentre = OverspeedMath.roomMoved(minX, minZ, maxX, maxZ, cx0, cz0, cx0 + d, cz0, 1, 0, OverspeedMath.sorted(holed), 1000);
            double offCentre = OverspeedMath.roomMoved(minX, minZ, maxX, maxZ, cx0 + 20, cz0 - 7, cx0 + 20 + d, cz0 - 7, 1, 0, OverspeedMath.sorted(holed), 1000);
            double moved = OverspeedMath.room(minX + d, minZ, maxX + d, maxZ, 1, 0, OverspeedMath.sorted(holed), 1000);
            check(atCentre == offCentre && atCentre == moved, "roomMoved: same room with the reference point 20 m off the box centre, moved " + d + " m");
        }

        // allowed
        check(OverspeedMath.allowed(0, 50) == 0 && OverspeedMath.allowed(-5, 50) == 0, "no room: 0");
        check(Math.abs(OverspeedMath.allowed(625, 50) - 250) < 1e-9, "625 m at 50 m/s^2: 250 m/s");
        boolean mono = true; double last = -1;
        for (double d = 0; d < 2000; d += 7) { double al = OverspeedMath.allowed(d, 50); if (al < last) mono = false; last = al; }
        check(mono, "allowed grows with room");

        // newTickets: the one formula g = clamp((hard - mspt) / (hard - soft), 0, 1)
        check(OverspeedMath.newTickets(12, 0, 100, 10, 40, 55) == 12, "light server: up to the per-ship cap");
        check(OverspeedMath.newTickets(12, 9, 100, 10, 40, 55) == 3, "in flight counts against the cap");
        check(OverspeedMath.newTickets(12, 0, 5, 10, 40, 55) == 5, "global cap");
        check(OverspeedMath.newTickets(12, 0, 100, 55, 40, 55) == 0 && OverspeedMath.newTickets(12, 0, 100, 90, 40, 55) == 0, "mspt >= hard: none");
        check(OverspeedMath.newTickets(12, 0, 100, 47.5, 40, 55) == 6, "half way between soft and hard: half");
        check(OverspeedMath.newTickets(12, 12, 100, 0, 40, 55) == 0 && OverspeedMath.newTickets(12, 20, 100, 0, 40, 55) == 0, "cap reached: none");
        check(OverspeedMath.newTickets(12, 0, 100, Double.NaN, 40, 55) == 0, "unknown mspt: none");

        System.out.println("HARNESS " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
"""


def java_part():
    src = SRC / "vs2/OverspeedMath.java"
    if not src.exists():
        check(False, "vs2/OverspeedMath.java missing")
        return
    tmp = Path(tempfile.mkdtemp(prefix="vspeed-test-"))
    try:
        pkg = tmp / "com/yourname/radaraddon/vs2"
        pkg.mkdir(parents=True)
        shutil.copy(src, pkg / "OverspeedMath.java")
        (tmp / "Harness.java").write_text(HARNESS, encoding="utf-8")
        r = subprocess.run(["javac", "-nowarn", "-encoding", "UTF-8", "-d", str(tmp / "out"), str(pkg / "OverspeedMath.java"), str(tmp / "Harness.java")],
                           capture_output=True, text=True)
        if r.returncode != 0:
            check(False, "javac: " + r.stderr[:2000])
            return
        r = subprocess.run(["java", "-cp", str(tmp / "out"), "Harness"], capture_output=True, text=True)
        print(r.stdout.strip())
        m = re.search(r"HARNESS (\d+) passed, (\d+) failed", r.stdout)
        check(m is not None and m.group(2) == "0", "Java harness")
        global PASS
        if m:
            PASS += int(m.group(1)) - 1  # count its checks (one already counted above)
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def read(rel):
    p = SRC / rel
    return p.read_text(encoding="utf-8") if p.exists() else ""


def contracts():
    guard = read("vs2/OverspeedGuard.java")
    ind = read("vs2/VsOverspeedInducer.java")
    cfg = read("vs2/OverspeedConfig.java")
    vsp = read("vs2/VsPhysics.java")
    check(guard != "" and ind != "" and cfg != "", "OverspeedGuard / VsOverspeedInducer / OverspeedConfig exist")
    check(not re.search(r"^import\s+org\.valkyrienskies", guard, re.M), "OverspeedGuard imports no VS class (M5)")
    check("VSCompat" not in guard, "OverspeedGuard never calls VSCompat (M5)")
    check("VsPhysics.speedLimit(" in guard and "VsPhysics.clearSpeedLimit(" in guard, "the limit goes through VsPhysics.speedLimit / clearSpeedLimit")
    check("getPositionInWorld()" in ind and "getPositionInShip" not in ind, "the inducer uses the world position, never the shipyard one (M5)")
    check("VsPhysics.tickPositionInWorld(ship)" in guard and "box.getCenter()" not in guard, "the snapshot's reference point is the transform's positionInWorld, not the box centre (C1)")
    check("roomMoved(" in ind and "s.refX" in ind, "the inducer moves the footprint by its reference point (C1)")
    check(re.search(r"boolean rides\(", guard) is not None and "getVehicle()" in guard and "VsPhysics.entityShip(p)" in guard and "VsPhysics.shipAt(p.level(), p.blockPosition())" in guard,
          "crew: feet, seat chain, VS mount, then the grown box (C2)")
    check(re.search(r"for \(Long p : s\.held\.keySet\(\)\)[^}]*inflight\+\+", guard, re.S) is not None, "in flight counts our tickets on old lanes too (C3)")
    check(re.search(r"if \(wall\) walls\.incrementAndGet\(\);\s*//[^\n]*\n\s*else if \(prevBrake > 0\) maxNetDecel", ind) is not None, "a wall step is kept out of the largest net deceleration (C4)")
    check("never ignored for being old" not in ind, "the class comment matches the 10 s fail-safe (C5)")
    # container fix3-seated-250: a pilot braking on his own must reduce our share (net deceleration <= decel), not be clamped to 0
    check(re.search(r"Math\.max\(0,\s*Math\.min\(s\.aMax,\s*s\.decel \+ Math\.min\(aOther,\s*s\.aMax\)\)\)", ind) is not None,
          "the brake share is decel + aOther with aOther allowed below 0")
    check("applyInvariantForce" in ind and "applyInvariantTorque" not in ind, "the inducer pushes along -v only (no torque)")
    check("isStatic()" in ind, "static ships are skipped")
    m = re.search(r'TicketType\.create\(\s*"radaraddon_vs_lane"[^;]*?,\s*(\d+)\s*\)', guard, re.S)
    check(m is not None and 0 < int(m.group(1)) <= 200, "the lane ticket type has a lifespan (runs out on its own)")
    check(re.search(r"LANE_R\s*=\s*1\s*;", guard) is not None, "lane tickets are radius 1 (ticking, as VS needs)")
    check(re.search(r'define\("enabled",\s*false\)', cfg) is not None, "off by default (user 11-18)")
    check("holdsChunksFor" in guard, "AI hulls held by AiFarKeep are skipped (H3)")
    check("getPlayerList().getPlayers()" in guard and "isSpectator()" in guard, "crew = real players in the player list, not spectators (H3)")
    check("offTicks()" in guard and "offSpeed()" in guard, "hysteresis on the fast state (H1)")
    check("inflightPerShip()" in guard and "inflightGlobal()" in guard and "OverspeedMath.newTickets(" in guard, "new tickets bounded by the in-flight caps (H2)")
    # container fix-250-cap12: the ship's own chunks in flight must count against what the other ships leave of the global cap
    check(re.search(r"newTickets\([^;]*globalLeft\s*-\s*inflight", guard, re.S) is not None, "the global cap counts this ship's own chunks in flight")
    check("LevelEvent.Unload" in guard and "ServerStoppedEvent" in guard and "onShipDeleting" in guard, "state cleared on unload / stop / ship deletion (M6)")
    check("m_140327_" in guard and "f_140761_" in guard, "readiness reads VS's own condition: holder ticking future and the ticket map")
    for fn in ("speedLimit(", "clearSpeedLimit(", "speedLimitStats("):
        check("public static " in vsp and fn in vsp, "VsPhysics." + fn.rstrip("(") + " added")
    # no swallowed exceptions in the new classes
    for name, text in (("OverspeedGuard", guard), ("VsOverspeedInducer", ind)):
        check(not re.search(r"catch\s*\(\s*Throwable", text), name + ": no catch Throwable")
        empties = re.findall(r"catch\s*\([^)]*\)\s*\{\s*\}", text)
        check(not empties, name + ": no empty catch")
    # against the base commit: no new Mixin, pinned physics classes unchanged
    BASE = base()
    print("base:", BASE[:10])
    try:
        diff = subprocess.run(["git", "-C", str(ROOT), "diff", "--name-only", BASE, "--", "src/main"], capture_output=True, text=True, check=True).stdout.split()
        check(not any("/mixin/" in f for f in diff), "no Mixin added or changed")
        check(not any(f.endswith(".mixins.json") or f.endswith("mixins.radaraddon.json") for f in diff), "mixin configs unchanged")
        pinned = ["CraneLoadRegistry", "CraneLoadLink", "CraneLoadStep", "VsCraneLoadInducer", "VsDeckInducer", "VsWheelInducer"]
        check(not any(Path(f).stem in pinned for f in diff), "the hash-pinned physics classes and VsWheelInducer are unchanged")
        allowed = {"RadarAddonMod.java", "VsPhysics.java", "en_us.json", "zh_cn.json"}
        changed_existing = [f for f in diff if subprocess.run(["git", "-C", str(ROOT), "cat-file", "-e", BASE + ":" + f], capture_output=True).returncode == 0]
        check(all(Path(f).name in allowed for f in changed_existing), "only the shared files of card 3.3b changed: " + ", ".join(changed_existing))
    except (subprocess.CalledProcessError, FileNotFoundError) as e:
        check(False, "git diff against the base failed: %s" % e)


if __name__ == "__main__":
    java_part()
    contracts()
    print("%d passed, %d failed" % (PASS, FAIL))
    sys.exit(0 if FAIL == 0 else 1)
