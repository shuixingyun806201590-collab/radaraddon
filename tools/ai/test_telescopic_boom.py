"""Telescopic boom (PL-011): a row of N telescopic_boom blocks is one boom, N long retracted and 2N fully out; the tip's
front becomes a linear level of the turret tree (TK-005) that slides along the boom.

Covers:
  1. TelescopicBoomMath (compiled and run with javac when available): chain length, N -> 2N, limits, servo step,
     obstruction stop, redstone mapping, sleeve stages.
  2. Mutations of that class (cap removed, reach doubled, forward limit ignored, inner section not sliding ...) must fail the harness.
  3. Translation composed into a 5-level tree (rotating and linear levels mixed): Create's toGlobalVector with the
     nested mixins equals host.toGlobal(seat + travel * e + L); flatten parks a linear level at offset 0.
  4. Obstruction probe semantics on a toy world (leading blocks, delta + PROBE).
  5. Source contracts: hub kind, structural sites, aim / rest pose exclusions, seat offset, client late binding,
     obstruction + redstone in the server tick, resources and lang.
No game here: compile of the mod itself is pending (Grok 4.6). Run: python tools/ai/test_telescopic_boom.py
"""
from pathlib import Path
import itertools
import json
import math
import random
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources"
MATH = (J / "crane/TelescopicBoomMath.java").read_text(encoding="utf-8")
BLOCK = (J / "crane/TelescopicBoomBlock.java").read_text(encoding="utf-8")
BE = (J / "crane/TelescopicBoomBlockEntity.java").read_text(encoding="utf-8")
OPS = (J / "ordnance/OrdinanceTelNestOps.java").read_text(encoding="utf-8")
CTRL = (J / "ordnance/OrdinanceTelNestControl.java").read_text(encoding="utf-8")
HUB = (J / "ordnance/OrdinanceTelNestHub.java").read_text(encoding="utf-8")
INTER = (J / "ordnance/OrdinanceTelMovingInteraction.java").read_text(encoding="utf-8")
MOD = (J / "RadarAddonMod.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def body(src, head):
    return src.split(head)[1].split("\n\t}\n")[0] if head in src else ""


# ---- 1/2 TelescopicBoomMath through javac ---------------------------------------------------------------------------
HARNESS = r"""
import com.yourname.radaraddon.crane.TelescopicBoomMath;
public class BoomHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
    static boolean near(float a, float b) { return Math.abs(a - b) < 1e-4f; }
    public static void main(String[] a) {
        // chain: k behind the tip is a section while k < run
        for (int run = 1; run <= 20; run++) {
            final int r = run;
            int n = TelescopicBoomMath.chainLength(k -> k < r);
            ok(n == Math.min(run, 16), "chain " + run + " -> " + n);
        }
        ok(TelescopicBoomMath.chainLength(k -> false) == 1, "lone tip is one section");
        ok(TelescopicBoomMath.chainLength(null) == 1, "null probe");
        // N -> 2N (the user's examples: 2 -> 4, 4 -> 8)
        ok(near(TelescopicBoomMath.length(2, 0), 2) && near(TelescopicBoomMath.length(2, 99), 4), "2 sections: 2..4");
        ok(near(TelescopicBoomMath.length(4, 0), 4) && near(TelescopicBoomMath.length(4, 4), 8), "4 sections: 4..8");
        for (int n = 1; n <= 16; n++) {
            ok(near(TelescopicBoomMath.reach(n), n), "reach " + n);
            ok(near(TelescopicBoomMath.length(n, n), 2 * n), "full length " + n);
            ok(near(TelescopicBoomMath.length(n, -3), n), "never shorter than retracted " + n);
        }
        ok(near(TelescopicBoomMath.reach(40), 16), "reach capped at 16");
        // limits
        float[] l = TelescopicBoomMath.clampLimits(-5, 99, 4);
        ok(near(l[0], 0) && near(l[1], 4), "limits clamp into [0, reach]");
        l = TelescopicBoomMath.clampLimits(3, 1, 4);
        ok(near(l[0], 1) && near(l[1], 3), "limits ordered");
        l = TelescopicBoomMath.clampLimits(Float.NaN, Float.NaN, 6);
        ok(near(l[0], 0) && near(l[1], 6), "NaN limits -> full range");
        ok(near(TelescopicBoomMath.clampSlew(100), 8) && near(TelescopicBoomMath.clampSlew(0), 0.25f)
                && near(TelescopicBoomMath.clampSlew(Float.NaN), 2), "slew clamp");
        // servo
        float e = 0; int ticks = 0;
        while (e < 4 - 1e-4f && ticks < 1000) { e = TelescopicBoomMath.step(e, 4, 2, 0, 4, Float.POSITIVE_INFINITY); ticks++; }
        ok(ticks == 40, "2 blocks/s: 4 blocks in 40 ticks, got " + ticks);
        ok(near(TelescopicBoomMath.step(3.9f, 4, 2, 0, 4, Float.POSITIVE_INFINITY), 4), "lands on the target");
        ok(near(TelescopicBoomMath.step(1, 9, 8, 0, 2, Float.POSITIVE_INFINITY), 1.4f), "max 0.4 per tick");
        ok(near(TelescopicBoomMath.step(1.9f, 9, 8, 0, 2, Float.POSITIVE_INFINITY), 2), "never past max");
        ok(near(TelescopicBoomMath.step(1, 3, 2, 0, 4, 1), 1), "obstruction: stays put");
        ok(near(TelescopicBoomMath.step(1, 3, 2, 0, 4, 1.05f), 1.05f), "obstruction: up to the free offset");
        ok(near(TelescopicBoomMath.step(1, 0, 2, 0, 4, 1), 0.9f), "retracting ignores the forward limit");
        ok(near(TelescopicBoomMath.step(1, 3, 2, 0, 4, 0.5f), 1), "a limit behind never pulls it back");
        ok(near(TelescopicBoomMath.step(1, 0, 2, 0, 4, 0.5f), 0.9f), "retracting past a stale forward limit");
        // redstone
        ok(near(TelescopicBoomMath.redstoneTarget(0, 0, 4), 0) && near(TelescopicBoomMath.redstoneTarget(15, 0, 4), 4)
                && near(TelescopicBoomMath.redstoneTarget(30, 0, 4), 4) && near(TelescopicBoomMath.redstoneTarget(-2, 0, 4), 0)
                && near(TelescopicBoomMath.redstoneTarget(5, 1, 4), 2), "redstone 0-15 over [min, max]");
        // face samples (review 11-03): 3x3 grid inset inside the face, centre included, spacing under a cell's inscribed radius
        ok(TelescopicBoomMath.FACE_SAMPLES.length == 9, "nine face samples");
        boolean centre = false; double maxOff = 0, minGap = 9;
        for (double[] s : TelescopicBoomMath.FACE_SAMPLES) {
            centre |= s[0] == 0 && s[1] == 0;
            maxOff = Math.max(maxOff, Math.max(Math.abs(s[0]), Math.abs(s[1])));
            for (double[] t : TelescopicBoomMath.FACE_SAMPLES) {
                if (s != t) minGap = Math.min(minGap, Math.hypot(s[0] - t[0], s[1] - t[1]));
            }
        }
        ok(centre && maxOff < 0.5 && maxOff >= 0.4 && minGap > 0.3 && minGap <= 0.5, "face samples inset inside the face, spacing <= 0.5");
        // inner section (user 11-03): N one-block cells living inside the outer sections and sliding out with the
        // moving level - never growing out of nothing at the tip, never shorter than an outer section
        for (int n = 1; n <= 16; n++) {
            for (float ext : new float[] {0, n * 0.7f, n * 0.5f, n, 0.3f}) {
                if (ext > n) continue;
                float[][] s = TelescopicBoomMath.sleeves(n, ext);
                ok(s.length == n, "N cells " + n + "/" + ext + " got " + s.length);
                ok(near(s[0][0], ext - n) && near(s[n - 1][1], ext), "inner section spans [e - N, e] " + n + "/" + ext);
                for (int k = 0; k < n; k++) {
                    ok(near(s[k][1] - s[k][0], 1), "whole one-block cells " + n + "/" + k);
                    ok(near(s[k][3], 0) && near(s[k][2], 0.4375f), "14 px cells, whole texture " + n + "/" + k);
                    if (k > 0) ok(near(s[k][0], s[k - 1][1]), "cells contiguous " + n + "/" + k);
                }
            }
        }
        float[][] r0 = TelescopicBoomMath.sleeves(4, 0);
        ok(near(r0[0][0], -4) && near(r0[3][1], 0), "retracted: the whole inner section sits inside the 4 outer sections");
        float[][] a1 = TelescopicBoomMath.sleeves(4, 2.3f);
        ok(near(a1[0][0], -1.7f) && near(a1[3][1], 2.3f), "half out: it moved by e, part still inside, part out");
        System.out.println("HARNESS fails=" + fails);
    }
}
"""

MUTATIONS = [
    ("cap removed", "while (n < MAX_SECTIONS && behind", "while (behind"),
    ("reach doubled", "return clampInt(sections, 1, MAX_SECTIONS);", "return 2 * clampInt(sections, 1, MAX_SECTIONS);"),
    ("forward limit ignored", "if (next > angle && next > forwardLimit) {", "if (false) {"),
    ("forward limit on retract too", "if (next > angle && next > forwardLimit) {", "if (next > forwardLimit) {"),
    ("slew not per tick", "clampSlew(slew) / 20.0F", "clampSlew(slew)"),
    ("inner section not sliding", "float start = e - n + i;", "float start = i - n;"),
    ("inner section grown at the tip", "float start = e - n + i;", "float start = i * e / n;"),
    ("redstone not scaled", "min + (max - min) * s / 15.0F", "min + (max - min) * s"),
    ("limits unordered", "return lo <= hi ? new float[] {lo, hi} : new float[] {hi, lo};", "return new float[] {lo, hi};"),
    ("face samples outside the face", "FACE_INSET = 0.45;", "FACE_INSET = 0.6;"),
]


def run_harness(math_src):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        pkg = t / "com/yourname/radaraddon/crane"
        pkg.mkdir(parents=True)
        (pkg / "TelescopicBoomMath.java").write_text(math_src, encoding="utf-8")
        (t / "BoomHarness.java").write_text(HARNESS, encoding="utf-8")
        out = t / "out"
        r = subprocess.run([javac, "-d", str(out), str(pkg / "TelescopicBoomMath.java"), str(t / "BoomHarness.java")],
                           capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-400:]
        r = subprocess.run([java, "-cp", str(out), "BoomHarness"], capture_output=True, text=True, timeout=60)
        return r.stdout


res = run_harness(MATH)
if res is None:
    print("skip: no javac/java - TelescopicBoomMath not executed")
else:
    for line in res.splitlines():
        if line.startswith("FAIL"):
            print("  harness", line)
    check("HARNESS fails=0" in res, "TelescopicBoomMath harness passes")
    for name, a, b in MUTATIONS:
        check(a in MATH, f"mutation site present: {name}")
        out = run_harness(MATH.replace(a, b))
        check(out is not None and "HARNESS fails=0" not in out, f"mutation caught: {name}")


# ---- 3 translation composed into a 5-level tree ----------------------------------------------------------------------
def rot(axis, deg):
    """VecHelper.rotate as a matrix (Create's sense)."""
    r = math.radians(deg)
    c, s = math.cos(r), math.sin(r)
    if axis is None:
        return [[1, 0, 0], [0, 1, 0], [0, 0, 1]]
    if axis == "x":
        return [[1, 0, 0], [0, c, -s], [0, s, c]]
    if axis == "y":
        return [[c, 0, s], [0, 1, 0], [-s, 0, c]]
    return [[c, -s, 0], [s, c, 0], [0, 0, 1]]


def app(m, v):
    return tuple(sum(m[i][k] * v[k] for k in range(3)) for i in range(3))


def mm(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]


def add(a, b):
    return tuple(x + y for x, y in zip(a, b))


def sub(a, b):
    return tuple(x - y for x, y in zip(a, b))


def scale(a, k):
    return tuple(x * k for x in a)


C = (0.5, 0.5, 0.5)
DIRS = {"up": (0, 1, 0), "down": (0, -1, 0), "north": (0, 0, -1), "south": (0, 0, 1), "west": (-1, 0, 0), "east": (1, 0, 0)}


class Node:
    """A structure: root (axis, angle at anchor) or nested (seat in host, axis / angle, or linear travel / offset)."""

    def __init__(self, host=None, seat=None, axis=None, angle=0.0, travel=None, anchor=(0, 0, 0)):
        self.host, self.seat, self.axis, self.angle, self.travel, self.anchor = host, seat, axis, angle, travel, anchor

    def own(self):
        return rot(None if self.travel else self.axis, 0 if self.travel else self.angle)

    def chain(self):
        """applyRotation: nested = parent ∘ child (null axis: the parent's)."""
        return self.own() if self.host is None else mm(self.host.chain(), self.own())

    def pos(self):
        """Entity position: root anchor; nested = nestSeat (seat centre + travel * offset in the host) - 0.5."""
        if self.host is None:
            return self.anchor
        seat_c = add(self.seat, C)
        if self.travel:
            seat_c = add(seat_c, scale(DIRS[self.travel], self.angle))
        return sub(self.host.to_global(seat_c), C)

    def to_global(self, local):
        """Create's toGlobalVector: rotate about block 0's centre, then add the anchor (entity position)."""
        return add(add(app(self.chain(), sub(local, C)), C), self.pos())


rnd = random.Random(11)
worst = 0.0
worst_old = 0.0
for trial in range(400):
    root = Node(axis=rnd.choice("xyz"), angle=rnd.uniform(-180, 180), anchor=(rnd.randint(-50, 50), 64, rnd.randint(-50, 50)))
    nodes = [root]
    for level in range(2, 6):
        host = nodes[-1]
        seat = (rnd.randint(-6, 6), rnd.randint(-6, 6), rnd.randint(-6, 6))
        if rnd.random() < 0.5:
            n = Node(host, seat, travel=rnd.choice(list(DIRS)), angle=rnd.uniform(0, 16))
        else:
            n = Node(host, seat, axis=rnd.choice("xyz"), angle=rnd.uniform(-180, 180))
        nodes.append(n)
    for n in nodes[1:]:
        L = (rnd.randint(-4, 4), rnd.randint(-4, 4), rnd.randint(-4, 4))
        got = n.to_global(add(L, C))
        if n.travel:
            # identity used by the probe / renderer: a linear level's L sits at seat + travel * e + L in its host
            want = n.host.to_global(add(add(add(n.seat, L), C), scale(DIRS[n.travel], n.angle)))
            worst = max(worst, max(abs(a - b) for a, b in zip(got, want)))
            # the pre-boom seat (no travel offset) misplaces it by exactly the extension
            old = n.host.to_global(add(add(n.seat, L), C))
            worst_old = max(worst_old, min(1.0, max(abs(a - b) for a, b in zip(got, old))) if n.angle > 0.5 else 0.0)
check(worst < 1e-9, f"5-level tree: linear level local -> host seat + travel*e + L (max err {worst:.2e})")
check(worst_old > 0.4, "the seat without the travel offset is wrong (would leave the payload at the tip)")

# a level riding a linear level keeps parent∘child: world direction of its axis is the linear level's host direction
root = Node(axis="y", angle=37)
boom = Node(root, (0, 1, 3), travel="north", angle=2.5)
turret = Node(boom, (0, 0, -2), axis="x", angle=20)
d_boom = sub(boom.to_global((1.5, 0.5, 0.5)), boom.to_global((0.5, 0.5, 0.5)))
d_root = sub(root.to_global((1.5, 0.5, 0.5)), root.to_global((0.5, 0.5, 0.5)))
check(max(abs(a - b) for a, b in zip(d_boom, d_root)) < 1e-9, "a boom level turns with its host only (null axis)")
moved = sub(boom.to_global((0.5, 0.5, 0.5)), Node(root, (0, 1, 3), travel="north", angle=0).to_global((0.5, 0.5, 0.5)))
check(abs(math.sqrt(sum(x * x for x in moved)) - 2.5) < 1e-9, "the payload moves exactly the extension, in world space")


# flatten: place() puts a linear level at host anchor + R(host)·seat (offset 0, i.e. retracted)
def quarter(axis, deg):
    k = round(deg / 90) % 4
    c, s = [1, 0, -1, 0][k], [0, 1, 0, -1][k]
    if axis is None or k == 0:
        return [[1, 0, 0], [0, 1, 0], [0, 0, 1]]
    if axis == "x":
        return [[1, 0, 0], [0, c, -s], [0, s, c]]
    if axis == "y":
        return [[c, 0, s], [0, 1, 0], [-s, 0, c]]
    return [[c, -s, 0], [s, c, 0], [0, 0, 1]]


ok_flat = True
for axis, deg in itertools.product("xyz", (0, 90, 180, 270)):
    root = Node(axis=axis, angle=deg, anchor=(10, 64, -3))
    boom = Node(root, (0, 2, 1), travel="east", angle=0.0)
    landed = boom.to_global((2.5, 0.5, 0.5))  # block (2,0,0) of the retracted boom level
    hr = quarter(axis, deg)
    at = add(root.anchor, app(hr, boom.seat))
    want = add(add(at, app(hr, (2, 0, 0))), C)
    ok_flat &= max(abs(a - b) for a, b in zip(landed, want)) < 1e-6
check(ok_flat, "flatten at 90°: a retracted boom level lands where place() puts it (host anchor + R·seat)")

# ---- 4 obstruction probe on a toy world -------------------------------------------------------------------------------
PROBE = 0.45


def blocked(blocks, offset, delta, wall):
    """1D along +x: leading blocks (next cell not own) probed at centre + delta + PROBE; wall = solid cells."""
    for b in blocks:
        if (b + 1) in blocks:
            continue
        p = b + 0.5 + offset + delta + PROBE
        if math.floor(p) in wall:
            return True
    return False


payload = {0, 1, 2}  # three blocks in a row in front of the tip, local x
wall = {7}  # solid world cell
offset, steps = 0.0, 0
while steps < 400:
    nxt = min(16, offset + 0.1)
    if blocked(payload, offset, nxt - offset, wall):
        break
    offset, steps = nxt, steps + 1
front = max(payload) + 1 + offset
check(front <= 7 + 1e-9 and front > 7 - 0.2, f"stops in front of the wall (front face {front:.2f}, wall at 7)")
check(not blocked(payload, 0.0, 0.1, set()), "free path is never blocked")
check(blocked({0}, 0.0, 0.1, {1}), "a block right ahead stops the first step")
check(not blocked({0, 1}, 0.0, 0.1, {1}), "own blocks are not obstacles (only leading blocks probe)")

# review 11-03: a leading face turned against the world grid. The 3x3 FACE_SAMPLES (inset 0.45) find every cell the
# face enters by more than a sliver; the centre alone (the C1 probe) misses the cells its corners swing into.
SAMPLES = [(a, b) for a in (-0.45, 0.0, 0.45) for b in (-0.45, 0.0, 0.45)]
DENSE = [(i / 40 - 0.4875, j / 40 - 0.4875) for i in range(40) for j in range(40)]  # 1600 area samples of the full face


def face_points(cx, cy, th, grid):
    c, s = math.cos(th), math.sin(th)
    return [(cx + a * c - b * s, cy + a * s + b * c) for a, b in grid]


def cells(points):
    return {(math.floor(x), math.floor(y)) for x, y in points}


rnd2 = random.Random(3)
worst_missed, centre_misses = 0.0, 0
for trial in range(300):
    th = math.radians(rnd2.uniform(0.0, 90.0))
    cx, cy = rnd2.uniform(0.0, 1.0), rnd2.uniform(0.0, 1.0)
    area = {}
    for x, y in face_points(cx, cy, th, DENSE):
        k = (math.floor(x), math.floor(y))
        area[k] = area.get(k, 0.0) + 1.0 / len(DENSE)
    hit = cells(face_points(cx, cy, th, SAMPLES))
    centre = cells(face_points(cx, cy, th, [(0.0, 0.0)]))
    for k, a in area.items():
        if k not in hit:
            worst_missed = max(worst_missed, a)
        if a >= 0.1 and k not in centre:
            centre_misses += 1
check(worst_missed < 0.1, f"3x3 face samples: no cell the face covers by >= 0.1 block² is missed (worst {worst_missed:.3f})")
check(centre_misses > 0, "the centre-only probe (C1) misses such cells on a turned structure")
check(cells(face_points(0.5, 0.5, 0.0, SAMPLES)) == {(0, 0)}, "axis-aligned face on a cell centre: all samples in that one cell (assembly pose unchanged)")

# ---- 5 source contracts ------------------------------------------------------------------------------------------------
check("KIND_BOOM = 4" in HUB and "kind != KIND_BOOM && kind != KIND_HOIST && face != null" in HUB, "hub kind 4, never a yaw axis")
cut = body(OPS, "public static Direction cutFace(BlockState state) {")
check("TelescopicBoomBlock.isTip(state)" in cut, "only the boom tip has a cut face (sections behind are plain blocks)")
check("TelescopicBoomBlock.isTip(state)" in body(OPS, "public static int kindOf(BlockState state) {"), "kindOf: tip -> KIND_BOOM")
check("kind == OrdinanceTelNestHub.KIND_TEL || kind == OrdinanceTelNestHub.KIND_BOOM" in body(OPS, "static boolean structural(int kind) {"),
      "structural = TEL or boom")
check(OPS.count("if (structural(hub.kind)) {") >= 5 and "peelAll(parent, parent.nests, world);" in OPS
      and "peelAll(c, c.nests, world);" in OPS, "spawn / peel sites take boom hubs like turrets (both peels via peelAll)")
# user 11-03 (screenshot: glue box over boom tip + boom head, "选择的方块必须是相连的"): crane hubs take glue across
# their cut face; the level split comes from peelAll, which drops deeper hubs pulled in by that glue
_boot = body(OPS, "public static void boot() {")
check("if (cut == null || gluesAcross(state)) {" in _boot, "the not-supportive face check passes for crane hubs")
_ga = body(OPS, "static boolean gluesAcross(BlockState state) {")
check("TelescopicBoomBlock.isTip(state)" in _ga and "BoomLuffHingeBlock.isHinge(state)" in _ga and "CraneBoomHeadBlock.hoists(state)" in _ga
      and "OrdinanceTelBlock" not in _ga and "CannonMount" not in _ga, "only boom tip / luff hinge / hooked boom head; turret and gun mounts keep the bearing rule")
_pa = body(OPS, "private static void peelAll(Contraption c, List<OrdinanceTelNestHub> nests, @Nullable Level world) {")
check("structural(h.kind) ? 0 : 1" in _pa and "h.localPos.distSqr(BlockPos.ZERO)" in _pa,
      "peel order: structural hubs first, nearest the level's anchor first, gun mounts last")
check("!c.getBlocks().containsKey(hub.localPos)" in _pa and "gone.add(hub);" in _pa and "nests.removeAll(gone);" in _pa,
      "a hub already peeled into another hub's front is skipped and not spawned on this level")
check("peelWorldFront(world, root, hub);" in _pa, "root level still peels the world in front of its hubs")
check(not re.search(r"KIND_TEL\)\s*\{\s*(spawnTel|peelInFront)\(", OPS), "no spawn / peel site left TEL-only")
check(OPS.count("hub.kind == OrdinanceTelNestHub.KIND_TEL") == 1 and "e.blockPosition().closerThan(hub.worldPos, 4)" in OPS,
      "only the free-turret parking stays TEL-only (a boom level never exists outside its host)")
check("kind == 0 || structural(kind)" in OPS and "!structural(hub.kind) && e.blockPosition().closerThan(hub.worldPos, 6)" in OPS,
      "CBC discovery / parking never takes a boom tip (it has a block entity)")
st = body(OPS, "private static void spawnTel(")
check("if (!boom) {" in st and "child.setRotationAxis(" in st.split("if (!boom) {")[1].split("}")[0]
      and st.count("child.setRotationAxis(") == 1, "a boom level keeps a null rotation axis (only non-boom levels get one)")
check("boom ? hub.face : null, boom ? boomSections(oc, hub.localPos) : 0" in st, "boom controller: travel = tip facing, reach = sections")
check("atAssemblyPose(parent, hub.localPos)" in body(OPS, "private static BearingContraption assembleTelSub("),
      "assembly pose guard still in front of any world search (11-03)")
cf = body(OPS, "private static OrdinanceTelNestControl controlFor(")
check("boomLink(nested)" in cf and "link == null ? null : link.travel" in cf and "link == null ? 0 : link.sections" in cf
      and "RESTORED.remove(nested)" in cf, "controlFor makes boom controllers (reload keeps RESTORED)")
check(OPS.count("new OrdinanceTelNestControl(") == 4, "still exactly the four controller construction sites (TK-005)")
check("KIND_LINEAR" not in OPS and "crane_trolley_drive" not in OPS.lower(), "no residue of the withdrawn crane drive code")
tk = body(OPS, "public static void tick(OrdinanceTelBlockEntity tel) {")
check("ctrl.makeBoom(link.travel, link.sections)" in tk, "client: a controller made before the host was known turns linear")
check(tk.index("boomServer(world, host, nested, ctrl)") < tk.index("ctrl.tickServo();"), "obstruction probe runs before the servo step")
check("if (!client && ctrl.boom())" in tk, "probe / redstone only on the server (client follows the synced target)")
bs = body(OPS, "private static void boomServer(")
check("ctrl.stopHere()" in bs and "ctrl.setForwardLimit(angle)" in bs, "blocked: stop and drop the rest of the travel")
check("atAssemblyPose(host, tip)" in bs and "% 4L == 0L" in bs, "redstone only at the assembly pose, every 4 ticks")
check("warnOnce(\"boom tick\", t)" in bs, "boom tick failures are logged once, not swallowed")
# BOOM-3: the probe body is shared with the hoist (blockedAlong); boomBlocked passes the boom direction in the world
bb = body(OPS, "static String boomBlockedWhy(") + body(OPS, "static String blockedWhy(")
check("return blockedWhy(world, host, child, host.applyRotation(Vec3.atLowerCornerOf(travel.getNormal()), 1.0F).normalize()," in OPS,
      "boom probes along the boom's world direction")
check("getCollisionShape(world, at).isEmpty()" in bb and "!world.isLoaded(at)" in bb, "world blocks with collision / unloaded chunks block")
check("!ours.contains(e)" in bb and "tree(root)" in bb, "other Create structures block, the own tree does not")
check("TelescopicBoomMath.PROBE" in bb and "movers.addAll(tree(child))" in bb, "everything riding the boom level is probed too")
check("removeBlock" not in bb and "destroyBlock" not in bb and "setBlock" not in bb, "the probe never edits the world")
# 11-03 in game (crane on a tracked VS vehicle): "伸缩会原地来回鬼畜"
check("VS2ReflectionHelper.isShipyardClaimChunk(world, at.getX() >> 4, at.getZ() >> 4)" in bb
      and bb.index("isShipyardClaimChunk") < bb.index('return "unloaded chunk at "'),
      "on a ship the probe runs in the shipyard: an unloaded shipyard chunk is empty space, not an obstacle")
bsv = body(OPS, "private static void boomServer(")
check("ctrl.stall(gt);" in bsv and "gt - ctrl.stalledAt() >= STALL_RETRY_TICKS" in bsv and "ctrl.clearStall();" in bsv
      and 'probeStop("boom", child, angle, next, why, gt);' in bsv,
      "blocked going out: stall, re-probe every second, clear when the way is free; probe line says what blocked")
dbm = body(OPS, "public static void driveBooms(")
dch = body(OPS, "public static void driveChannel(")
check("if (dir > 0 && ctrl.stalled()) {" in dbm and "(ctrl.boom() || ctrl.hoist()) && toMax && ctrl.stalled()" in dch
      and "if (dir < 0 && ctrl.stalled()) {" in body(OPS, "public static void driveHoists("),
      "keys / drive do not re-command a stalled level the blocked way (no lurch-and-snap every tick)")
check("private boolean stalled;" in (J / "ordnance/OrdinanceTelNestControl.java").read_text(encoding="utf-8")
      and "stall" not in body((J / "ordnance/OrdinanceTelNestControl.java").read_text(encoding="utf-8"), "public CompoundTag save() {"),
      "stall is not saved")
check("TelescopicBoomMath.FACE_SAMPLES" in bb and "faceAxes(n, u)" in bb and "leading++" in bb,
      "review: every leading face is sampled on the 3x3 grid, cap counts leading blocks")
fa = body(OPS, "private static Vec3[] faceAxes(")
check("n.reverseRotation(u, 1.0F)" in fa and "n.applyRotation(aL, 1.0F)" in fa and "n.applyRotation(bL, 1.0F)" in fa,
      "review: face axes come from the mover's own block grid (its reverse / apply rotation)")
check("BOOM_PROBES = 1024" in OPS, "review: at most 1024 leading blocks per step")
ns = body(OPS, "public static Vec3 nestSeat(")
check("boomTravel(lin)" in ns and "getAngle(partialTicks)" in ns, "seat slides by the interpolated extension")
an = body(OPS, "private static List<ControlledContraptionEntity> aimNodes(")
check("ctrl.boom() || boomLevel(p)" in an, "aim (gunner / TAOV / CC yaw-pitch) never drives a boom level")
rp = body(OPS, "public static void bakeRestPose(")
check("hub.kind == OrdinanceTelNestHub.KIND_BOOM" in rp and "boomLevel(nested)" in rp, "rest pose ignores boom levels")
check("nested == null || boomLevel(nested)" in body(OPS, "private static boolean childYawAxis("), "a vertical boom is not a yaw level")
ss = body(OPS, "private static void stashServo(")
check("!structural(kindOf(info.state()))" in ss and "NBT_REDSTONE" in ss, "boom settings go back into its tip block on disassembly")
pl = body(OPS, "private static void place(")
check("quarter(c.getRotationAxis()" in pl and "apply(hr, seat == null" in pl, "flatten places on the bare seat (boom retracted to 0)")
check("c.setAngle(0.0F);" in body(OPS, "private static void park("), "parked levels at angle / offset 0")
check("hubBlockAt(contraptionEntity, localPos)" in INTER, "clicks on boom sections behind the tip stay Create's")
check("TELESCOPIC_BOOM.get()" in body(OPS, "public static void boot() {"), "boom tip gets the nested assemble / GUI interaction")

c_ts = body(CTRL, "public void tickServo() {")
check("TelescopicBoomMath.step(angle, target, slew, min, max, forwardLimit)" in c_ts and "forwardLimit = Float.POSITIVE_INFINITY" in c_ts,
      "linear servo uses the shared step and the per-tick forward limit")
check("TelescopicBoomMath.RESNAP" in body(CTRL, "public void applySync(float[] s, float resnap) {"),
      "client re-snaps a boom by 0.25 block, not 12")
check("clampLimits" in body(CTRL, "public void setLimits(float minDeg, float maxDeg) {") and "clampSlew" in body(CTRL, "public void setSlew(float dps) {"),
      "linear limits / slew clamps")
rs = body(CTRL, "public boolean redstoneSignal(int signal) {")
check("prev < 0 || prev == signal" in rs, "redstone is edge-triggered; the first reading after load only records")
check("if (t.contains(\"TelMin\") && t.contains(\"TelMax\"))" in body(CTRL, "public void load(CompoundTag t) {"),
      "load() no longer freezes on missing limits (R13)")
mk = body(CTRL, "public void makeBoom(Direction dir, int sections) {")
check("min == -180.0F && max == 180.0F" in mk, "late linear binding keeps saved limits")
c3 = body(CTRL, "public OrdinanceTelNestControl(BlockPos controllerPos, boolean yawAxis, CompoundTag nbt) {")
check("NBT_REDSTONE" in c3 and "NBT_REDSTONE" in body(CTRL, "public void load(CompoundTag t) {"),
      "review: the saved redstone flag survives a controller made before the boom link was known")
check("nestBoomReach(tel, local)" in body(OPS, "public static float nestMax(") and "nestBoom(tel, local) ? 0.0F" in body(OPS, "public static float nestMin(")
      and "TelescopicBoomMath.DEFAULT_SLEW" in body(OPS, "public static float nestSlew("),
      "review: GUI of a boom tip not yet assembled shows 0..reach blocks and the boom rate, not degrees")

check("BooleanProperty.create(\"tip\")" in BLOCK and "dir == state.getValue(FACING)" in body(BLOCK, "public BlockState updateShape("),
      "TIP follows the block in front")
check("rotation.rotate(state.getValue(FACING))" in BLOCK, "structure transforms turn the boom")
check("NBT_REDSTONE" in BE and all(k in BE for k in ("TelTarget", "TelSlew", "TelMin", "TelMax")), "block entity keeps the TEL servo keys")
check("\"telescopic_boom\", com.yourname.radaraddon.crane.TelescopicBoomBlock::new" in MOD and "TELESCOPIC_BOOM_BE" in MOD,
      "registered block / item / block entity (new IDs only)")
bs_json = json.loads((RES / "assets/radaraddon/blockstates/telescopic_boom.json").read_text(encoding="utf-8"))
check(len(bs_json["variants"]) == 12, "blockstate: 6 facings x tip")
for f in ("models/block/telescopic_boom.json", "models/block/telescopic_boom_tip.json", "models/item/telescopic_boom.json",
          "textures/block/telescopic_boom_chord.png", "textures/block/telescopic_boom_lattice.png",
          "textures/block/telescopic_boom_inner_chord.png", "textures/block/telescopic_boom_inner_lattice.png",
          "textures/block/telescopic_boom_tip.png", "textures/block/telescopic_boom_lug.png"):
    check((RES / "assets/radaraddon" / f).exists(), "resource " + f)
check((RES / "data/radaraddon/loot_tables/blocks/telescopic_boom.json").exists(), "loot table")
for lang in ("zh_cn", "en_us"):
    d = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    for k in ("block.radaraddon.telescopic_boom", "radaraddon.telescopic_boom.status", "radaraddon.telescopic_boom.tooltip"):
        check(k in d, f"{lang} {k}")
    check(d.get("radaraddon.telescopic_boom.status", "").count("%s") == 4, f"{lang} status has 4 args")

# ---- C2: controls, GUI, render -----------------------------------------------------------------------------------------
GUN = (J / "ordnance/OrdinanceTelGunner.java").read_text(encoding="utf-8")
GCL = (J / "client/TelGunnerClient.java").read_text(encoding="utf-8")
KEYS = (J / "client/KeyBindings.java").read_text(encoding="utf-8")
EXT = (J / "network/ExtNetwork.java").read_text(encoding="utf-8")
MENU = (J / "menu/OrdinanceTelMenu.java").read_text(encoding="utf-8")
NDATA = (J / "menu/OrdinanceTelNestData.java").read_text(encoding="utf-8")
SCR = (J / "client/screen/OrdinanceTelScreen.java").read_text(encoding="utf-8")
REN = (J / "client/TelescopicBoomRenderer.java").read_text(encoding="utf-8")
TREN = (J / "client/OrdinanceTelRenderer.java").read_text(encoding="utf-8")
check(re.search(r'PROTOCOL = "1[1-9]"', EXT) is not None and "BOOM_OUT = 3, BOOM_IN = 4, BOOM_HOLD = 5" in GUN, "boom actions 3/4/5 on ext protocol 11+")
act = body(GUN, "public static void action(ServerPlayer p, int action) {")
check("root(p.getVehicle())" in act and "driveBooms(root, dir)" in act, "boom keys only reach the structure the sender rides (no coordinates)")
check("BOOM_TIMEOUT" in body(GUN, "public static void tick(OrdinanceTelBlockEntity tel) {") and "driveBooms(parent, 0)" in GUN,
      "server stops the booms when the held key stops refreshing")
db = body(OPS, "public static void driveBooms(")
check("ctrl.max()" in db and "ctrl.min()" in db and "ctrl.angle()" in db and "tree(root)" in db, "out = far limit, in = near limit, hold = here, whole tree")
check("BOOM_REFRESH" in GCL and "TEL_BOOM_OUT.isDown()" in GCL and "BOOM_HOLD" in GCL, "client: press / refresh while held / release = hold")
check("GLFW.GLFW_KEY_UP" in KEYS and "GLFW.GLFW_KEY_DOWN" in KEYS and "event.register(TEL_BOOM_OUT);" in KEYS
      and "event.register(TEL_BOOM_IN);" in KEYS, "boom keys registered (UP / DOWN by default, rebindable)")
check("nestBoom(tel, nestLocal) ? 2" in NDATA and "YAW_AXIS) == 2" in MENU and "YAW_AXIS) == 1" in MENU,
      "GUI: boom flagged in the existing axis slot (no new data slot)")
check("Mth.clamp(dps, 0.1F, 180.0F)" in MENU, "GUI speed packs boom rates below 1")
check("gui.radaraddon.telescopic_boom." in SCR and "menu.boom()" in SCR, "GUI shows blocks for a boom")
check("TelescopicBoomRenderer.render(" in TREN and "warnRender(e)" in TREN, "sleeves drawn by the never-culled TEL renderer, failures logged")
check("TelescopicBoomMath.sleeves(link.sections, child.getAngle(pt))" in REN and "host.toGlobalVector(l, pt)" in REN,
      "sleeves follow the interpolated extension through the host's full rotation chain")
check("RenderLevelStageEvent" not in REN and "Tesselator" not in REN, "no world-stage drawing / shared tesselator")
check("textures/block/telescopic_boom_inner_lattice.png" in REN and "textures/block/telescopic_boom_inner_chord.png" in REN
      and "BAR = 1.5 / 16.0" in REN, "renderer draws the inner section with its lattice / chord textures, 1.5 px chords")
GEN = (ROOT / "tools/ai/gen_telescopic_boom_art.py").read_text(encoding="utf-8")
lo, hi = map(int, re.search(r"INNER_LO, INNER_HI, INNER_BAR = (\d+), (\d+)", GEN).groups())
span = hi - lo
mh = float(re.search(r"SLEEVE_HALF = ([0-9.]+)F", MATH).group(1))
check(abs(span / 16 / 2 - mh) < 1e-6 and mh < 0.5, f"inner section 14 px, inside the 16 px outer chords (half {mh}; user 11-03)")
check(span >= 14, "inner section barely thinner than the outer one (user 11-03): >= 14 of 16 px")
BR = (J / "client/TelescopicBoomBlockRenderer.java").read_text(encoding="utf-8")
CS = (J / "client/screen/ClientSetup.java").read_text(encoding="utf-8")
check("TELESCOPIC_BOOM_BE.get()" in CS and "TelescopicBoomBlockRenderer::new" in CS, "loose sections render their share of the inner section")
check("getBlockEntity(be.getBlockPos()) != be" in BR and "{-1.0F, 0.0F, TelescopicBoomMath.SLEEVE_HALF, 0.0F}" in BR,
      "loose block: one cell inside it; a structure's copy draws nothing (the TEL draws the sliding section)")
check("TelescopicBoomRenderer.panels(" in BR and "TelescopicBoomRenderer.chords(" in BR, "one cell drawing for both renderers")
check("SLEEVE_STEP" not in MATH, "the extension does not taper (user 11-03): one size for every cell")
check("vertex(vc, m, p0, 0.0F, v0, light, n);" in REN and "cells[i]" in REN, "renderer draws every cell of the inner section")
try:
    from PIL import Image
    same = all(Image.open(RES / f"assets/radaraddon/textures/block/telescopic_boom_{a}.png").convert("RGBA").tobytes()
               == Image.open(RES / f"assets/radaraddon/textures/block/telescopic_boom_{b}.png").convert("RGBA").tobytes()
               for a, b in (("chord", "inner_chord"), ("lattice", "inner_lattice")))
    check(same, "inner lattice in the same steel as the outer one (user 11-03)")
except ImportError:
    pass
for lang in ("zh_cn", "en_us"):
    d = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    for k in ("key.radaraddon.tel_boom_out", "key.radaraddon.tel_boom_in", "gui.radaraddon.telescopic_boom.current",
              "gui.radaraddon.telescopic_boom.target", "gui.radaraddon.telescopic_boom.speed",
              "gui.radaraddon.telescopic_boom.min", "gui.radaraddon.telescopic_boom.max"):
        check(k in d, f"{lang} {k}")
# C4 art (user 11-03: "学习一下机械动力和 MC 的风格"): Create-style industrial iron + brass, multi-element models
try:
    from PIL import Image
    brass_seen = False
    for f in ("chord", "lattice", "inner_chord", "inner_lattice", "tip", "lug"):
        im = Image.open(RES / f"assets/radaraddon/textures/block/telescopic_boom_{f}.png").convert("RGBA")
        check(im.size == (16, 16), f"texture {f}: 16x16")
        px = [im.getpixel((x, y)) for x in range(16) for y in range(16)]
        check(all(p[3] in (0, 255) for p in px), f"texture {f}: cutout alpha only")
        cols = {p[:3] for p in px if p[3]}
        check(3 <= len(cols) <= 6, f"texture {f}: flat steel plus shadow tones, 3-6 colours (user 11-03: no stray colours, add shadow; {len(cols)})")
        edge = [im.getpixel((0, y)) for y in range(16)] + [im.getpixel((15, y)) for y in range(16)]
        check(sum(sum(p[:3]) / 3 for p in edge) / len(edge) < 110, f"texture {f}: dark 1px outline on the edges")
        brass_seen |= any(p[0] - p[2] > 50 for p in px if p[3])
    check(brass_seen, "brass accents present (Create palette)")
    for f in ("lattice", "inner_lattice", "tip"):
        im = Image.open(RES / f"assets/radaraddon/textures/block/telescopic_boom_{f}.png").convert("RGBA")
        clear = sum(1 for x in range(16) for y in range(16) if im.getpixel((x, y))[3] == 0)
        check(clear >= 60, f"texture {f}: open (see-through) lattice, {clear} clear pixels")
except ImportError:
    print("skip: no PIL - textures not checked")
for name in ("telescopic_boom", "telescopic_boom_tip"):
    m = json.loads((RES / f"assets/radaraddon/models/block/{name}.json").read_text(encoding="utf-8"))
    els = m.get("elements", [])
    check(len(els) >= 3, f"{name}: multi-element model ({len(els)} elements)")
    grid = all(abs(v * 2 - round(v * 2)) < 1e-9 for el in els for v in el["from"] + el["to"])
    check(grid, f"{name}: elements on the half-pixel grid")
    uvok = all(0 <= u <= 16 for el in els for fc in el["faces"].values() for u in fc["uv"])
    check(uvok, f"{name}: UVs inside the texture")
    for key, path in m["textures"].items():
        check((RES / "assets/radaraddon/textures" / (path.split(":")[1] + ".png")).exists(), f"{name}: texture {key} exists")
tipm = json.loads((RES / "assets/radaraddon/models/block/telescopic_boom_tip.json").read_text(encoding="utf-8"))
check(sum(1 for el in tipm["elements"] if el.get("name") == "ear") == 2 and tipm["textures"]["tip"].endswith("_tip")
      and any(el.get("name") == "head frame" for el in tipm["elements"]), "tip: open head frame and two brass lifting ears")
body_m = json.loads((RES / "assets/radaraddon/models/block/telescopic_boom.json").read_text(encoding="utf-8"))
check(sum(1 for el in body_m["elements"] if el["name"] == "chord") == 4
      and sum(1 for el in body_m["elements"] if el["name"].startswith("lattice")) == 4
      and not any(el["name"].startswith("inner") for el in body_m["elements"]),
      "section model: open outer lattice only (the inner section slides, so renderers draw it)")
check((ROOT / "tools/ai/gen_telescopic_boom_art.py").exists(), "art is regenerated by a script (GPT replaces PNGs only)")
for f in ("telescopic-boom-retracted.png", "telescopic-boom-half.png", "telescopic-boom-full.png", "telescopic-boom-demo.html"):
    check((ROOT / "docs/ai/previews/telescopic-boom" / f).exists(), "preview " + f)

# user 11-03 (screenshot: the tip's brass ears against the luff hinge, glue "must be connected"): built outward from a
# hinge / turret face, a section must point away from it - the old look-direction rule reversed it (you look at the face
# you click). Source contract only (needs Minecraft classes); in-game check on the card.
pf = BLOCK.split("static Direction placedFacing(", 1)[1].split("\n\t}\n", 1)[0] if "static Direction placedFacing(" in BLOCK else ""
check("getNearestLookingDirection" not in BLOCK, "no look-direction facing (it pointed booms back into their hinge)")
check("against.getValue(FACING).getAxis() == clicked.getAxis()" in pf and "return against.getValue(FACING);" in pf,
      "placing on a boom end continues that boom")
check("clicked.getAxis().isHorizontal() || com.yourname.radaraddon.ordnance.OrdinanceTelNestOps.cutFace(against) == clicked" in pf
      and "return clicked;" in pf and "return horizontalLook;" in pf,
      "on a hub face or a side face: away from it; on a top / bottom face: flat along the look")
HEADB = (J / "crane/CraneBoomHeadBlock.java").read_text(encoding="utf-8")
check("if (clicked.getAxis().isHorizontal()) {" in HEADB and "s = s.setValue(FACING, clicked);" in HEADB,
      "boom head clicked onto the tip's front faces out along the boom")
_zh = json.loads((ROOT / "src/main/resources/assets/radaraddon/lang/zh_cn.json").read_text(encoding="utf-8"))
check("跨过铰座也行" in _zh["radaraddon.boom_luff_hinge.tooltip"] and "不能上胶" not in _zh["radaraddon.boom_luff_hinge.tooltip"],
      "hinge tooltip: one glue selection may span the whole crane (crane hubs take glue across their face)")
# ---- 11-03 in game: a boom built out from a luff hinge before 0a03f46c pointed back into it; its level never built ----
trb = body(OPS, "static int turnReversedBooms(")
check("BlockPos mount = BlockPos.ZERO.relative(facing.getOpposite());" in trb
      and "!TelescopicBoomBlock.isTip(info.state()) || !e.getKey().relative(f).equals(mount)" in trb,
      "only a tip pointing straight into the hub that carries this level is turned (anything else is the builder's choice)")
check("chain.size() < MAX_BOOM_CHAIN" in trb and "TelescopicBoomBlock.facingOf(i.state()) != f" in trb
      and ".setValue(TelescopicBoomBlock.FACING, f.getOpposite())" in trb and ".setValue(TelescopicBoomBlock.TIP, at.equals(newTip))" in trb
      and "be.setBlockState(st);" in trb, "the whole section chain turns; the far end becomes the tip; BEs follow")
check("turnReversedBooms(parent, parent.getFacing());" in body(OPS, "public static void peelAndPrepare(")
      and body(OPS, "public static void peelAndPrepare(").index("turnReversedBooms(") < body(OPS, "public static void peelAndPrepare(").index("listHubs(parent)")
      and "turnReversedBooms(c, c.getFacing());" in body(OPS, "private static void peelHost("),
      "turned before hubs are listed, on the turret and on every nested level")
ats = body(OPS, "private static BearingContraption assembleTelSub(")
check("live.getBlocks().size() >= hub.peeled.size()" in ats and "peelHost(nest, world);" in ats
      and ats.index("peelHost(nest, world);") < ats.index("nest.removeBlocksFromWorld(world, BlockPos.ZERO);"),
      "a world search that came back short (glue already discarded above) yields to the peeled set, which gets its own hubs")
check('WARNED.add("empty level " + hub.worldPos)' in body(OPS, "private static void spawnTel("),
      "a crane hub that builds nothing says so once in the log (it used to vanish silently)")
print(f"test_telescopic_boom: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
