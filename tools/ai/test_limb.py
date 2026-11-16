#!/usr/bin/env python3
"""LIMB-1 mechanical limb prototype (user 11-16 「先大概做一条 手指结构 3 个关节 4 段（每段一个方块） 要能上下弯曲 也能支持小幅度左右动」).

The real LimbChain / LimbKinematics / LimbJoints (with the flat crane's CraneRigMath / CraneRigServo they use) through
javac: the finger layout and its errors, forward kinematics in all four facings (rest = as built, bending up / down,
curling, small sideways turn, segment lengths kept, every child carried by its parent, limits), the joint table (limits,
speed, redstone mapping). Mutants of the kinematics must be caught. Source checks of the game wiring (crane part entity
owner hook, assembly order, tick order, sync, registration, assets, lang, top-level types).
Run: python tools/ai/test_limb.py [--jdk <JDK>]
"""
import json
import math
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources"
PURE = ["limb/LimbChain.java", "limb/LimbKinematics.java", "limb/LimbJoints.java", "crane/rig/CraneRigMath.java",
        "crane/rig/CraneRigServo.java", "crane/rig/CraneRigLayout.java", "crane/CraneHoistMath.java", "crane/TelescopicBoomMath.java"]
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


HARNESS = r'''
package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.crane.rig.CraneRigServo;
import java.util.Arrays;

public class LimbHarness {
 static void p(String k, double[] v) { StringBuilder sb = new StringBuilder("V " + k); for (double d : v) sb.append(' ').append(d); System.out.println(sb); }
 static void chain(String k, int... cells) {
  LimbChain c = LimbChain.parse(cells);
  StringBuilder sb = new StringBuilder("C " + k + " " + c.error + " " + c.errorAt + " j=" + Arrays.toString(c.joints).replace(" ", "") + " f=" + Arrays.toString(c.fixed).replace(" ", ""));
  for (int[] s : c.segments) sb.append(" s=").append(Arrays.toString(s).replace(" ", ""));
  System.out.println(sb);
 }
 public static void main(String[] a) {
  int B = LimbChain.BLOCK, Jt = LimbChain.JOINT, E = LimbChain.END, X = LimbChain.BAD_JOINT;
  chain("finger", B, Jt, B, Jt, B, Jt, B, E);
  chain("bare", Jt, B, Jt, B, Jt, B);
  chain("long_seg", B, B, Jt, B, B, Jt, B);
  chain("end_mid", B, Jt, B, E, Jt, B);
  chain("nojoint", B, B, B);
  chain("axis", B, Jt, B, X, B);
  chain("many", Jt, Jt, Jt, Jt, Jt, Jt, Jt);
  int[] longc = new int[LimbChain.MAX_CELLS + 1]; Arrays.fill(longc, B); longc[2] = Jt;
  chain("toolong", longc);
  int[] max = new int[LimbChain.MAX_CELLS + 1]; Arrays.fill(max, B); max[2] = Jt; max[LimbChain.MAX_CELLS] = E;
  chain("maxlen", max);
  int[] js = {2, 4, 6};
  for (int f = 0; f < 4; f++) {
   p("fwd" + f, LimbKinematics.forward(f));
   p("right" + f, LimbKinematics.right(f));
   double[][] r = LimbKinematics.rest(f, js);
   for (int j = 0; j < 3; j++) p("rest" + f + "_" + j, r[j]);
   double[][] up = LimbKinematics.solve(f, js, new double[] {90, 0});
   for (int j = 0; j < 3; j++) p("up" + f + "_" + j, up[j]);
   double[][] curl = LimbKinematics.solve(f, js, new double[] {-90, 0, -90, 0, -90, 0});
   for (int j = 0; j < 3; j++) p("curl" + f + "_" + j, curl[j]);
   double[][] yaw = LimbKinematics.solve(f, js, new double[] {0, 20});
   for (int j = 0; j < 3; j++) p("yaw" + f + "_" + j, yaw[j]);
   double[][] lim = LimbKinematics.solve(f, js, new double[] {120, 50, -200, -50});
   double[][] at = LimbKinematics.solve(f, js, new double[] {90, 20, -90, -20});
   for (int j = 0; j < 3; j++) { p("lim" + f + "_" + j, lim[j]); p("atlim" + f + "_" + j, at[j]); }
   java.util.Random rnd = new java.util.Random(7 + f);
   for (int t = 0; t < 20; t++) {
    double[] v = new double[6];
    for (int i = 0; i < 6; i++) v[i] = (rnd.nextDouble() * 2 - 1) * (i % 2 == 0 ? 90 : 20);
    double[][] s = LimbKinematics.solve(f, js, v);
    for (int j = 0; j < 3; j++) p("rnd" + f + "_" + t + "_" + j, s[j]);
    // the next pivot (rest centre of joint j + 1) carried by segment j
    for (int j = 0; j + 1 < 3; j++) {
     double[] fw = LimbKinematics.forward(f);
     p("carry" + f + "_" + t + "_" + j, LimbKinematics.carry(s, js, f, j, 0.5 + fw[0] * js[j + 1], 0.5, 0.5 + fw[2] * js[j + 1]));
    }
   }
  }
  // joint table
  CraneRigServo s = LimbJoints.fresh(3);
  double[] lims = new double[s.size() * 2];
  for (int i = 0; i < s.size(); i++) { lims[2 * i] = s.min(i); lims[2 * i + 1] = s.max(i); }
  p("lims", lims);
  p("speed", new double[] {s.speed(0), s.speed(1), s.size()});
  p("clamp", new double[] {s.setTarget(0, 200), s.setTarget(1, -50), s.setTarget(2, -95), s.setTarget(3, 7)});
  int ticks = 0;
  while (s.moving() && ticks < 1000) { s.step(); ticks++; }
  p("run", new double[] {ticks, s.value(0), s.value(1), s.value(2), s.value(3)});
  p("red", new double[] {LimbJoints.pitchFromRedstone(15, 0), LimbJoints.pitchFromRedstone(0, 15), LimbJoints.pitchFromRedstone(7, 7),
    LimbJoints.pitchFromRedstone(20, -3), LimbJoints.yawFromRedstone(15, 0), LimbJoints.yawFromRedstone(0, 15), LimbJoints.yawFromRedstone(15, 15)});
  CraneRigServo t = LimbJoints.fresh(3);
  LimbJoints.all(t, 60, -20);
  p("all", new double[] {t.target(0), t.target(1), t.target(2), t.target(3), t.target(4), t.target(5)});
 }
}
'''


def run_harness(javac, java, srcs):
    with tempfile.TemporaryDirectory(prefix="radar-limb-") as d:
        files = []
        for rel, text in dict(srcs, **{"limb/LimbHarness.java": HARNESS}).items():
            p = Path(d, "src", rel)
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
            files.append(str(p))
        out = Path(d, "out")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-nowarn", "-d", str(out), *files], capture_output=True, text=True)
        if r.returncode:
            return None, r.stdout + r.stderr
        r = subprocess.run([java, "-cp", str(out), "com.yourname.radaraddon.limb.LimbHarness"], capture_output=True, text=True)
        if r.returncode:
            return None, r.stdout + r.stderr
        return r.stdout, ""


def parse(out):
    V, C = {}, {}
    for line in out.splitlines():
        if line.startswith("V "):
            f = line.split()
            V[f[1]] = [float(x) for x in f[2:]]
        elif line.startswith("C "):
            f = line.split()
            C[f[1]] = {"err": int(f[2]), "at": int(f[3]), "j": f[4][2:], "f": f[5][2:], "s": [x[2:] for x in f[6:]]}
    return V, C


def close(a, b, eps=1e-6):
    return len(a) == len(b) and all(abs(x - y) <= eps for x, y in zip(a, b))


def add(a, b, k=1.0):
    return [x + k * y for x, y in zip(a, b)]


def kin_checks(V, label=""):
    """Kinematics gates; returns how many failed (mutants must fail some)."""
    bad = []

    def c(ok, msg):
        if not ok:
            bad.append(msg)
    up = [0.0, 1.0, 0.0]
    js = [2, 4, 6]
    for f in range(4):
        fw, rt = V[f"fwd{f}"], V[f"right{f}"]
        c(close(rt, [fw[1] * up[2] - fw[2] * up[1], fw[2] * up[0] - fw[0] * up[2], fw[0] * up[1] - fw[1] * up[0]]), f"right = forward x up (facing {f})")
        pivot0 = [fw[0] * js[0], 0.0, fw[2] * js[0]]   # anchor of joint 0 (pivot - 0.5, relative to the base corner)
        for j in range(3):
            r = V[f"rest{f}_{j}"]
            c(close(r[:3], [fw[0] * js[j], 0.0, fw[2] * js[j]]) and close(r[3:], [1, 0, 0, 0]), f"rest: part {j} where it was built, not turned (facing {f})")
        # joint 0 at +90: the rest of the finger points straight up from joint 0
        u = V[f"up{f}_1"]
        c(close(u[:3], add(pivot0, up, 2.0)), f"pitch +90 at joint 0: joint 1 two blocks above joint 0 (facing {f})")
        c(close(V[f"up{f}_2"][:3], add(pivot0, up, 4.0)), f"pitch +90 at joint 0: joint 2 four blocks above (facing {f})")
        # all three at -90: down, then back toward the base, then up (a curl)
        c(close(V[f"curl{f}_0"][:3], pivot0), f"curl: joint 0 does not move (facing {f})")
        j1 = add(pivot0, up, -2.0)
        c(close(V[f"curl{f}_1"][:3], j1), f"curl: joint 1 two below joint 0 (facing {f})")
        j2 = add(j1, fw, -2.0)
        c(close(V[f"curl{f}_2"][:3], j2), f"curl: joint 2 two back toward the base from joint 1 (facing {f})")
        # yaw +20 at joint 0: the next joint swings right
        a = math.radians(20)
        y1 = add(pivot0, add([x * math.cos(a) for x in fw], [x * math.sin(a) for x in rt]), 2.0)
        c(close(V[f"yaw{f}_1"][:3], y1), f"yaw +20 at joint 0: joint 1 swings 20 deg to the right (facing {f})")
        # limits: past them = at them
        for j in range(3):
            c(close(V[f"lim{f}_{j}"], V[f"atlim{f}_{j}"]), f"limits: pitch / yaw past +-90 / +-20 act as at the limit (facing {f}, part {j})")
        for t in range(20):
            for j in range(3):
                s = V[f"rnd{f}_{t}_{j}"]
                c(abs(math.sqrt(sum(x * x for x in s[3:])) - 1.0) < 1e-9, f"unit quaternion (facing {f})")
            for j in range(2):
                a0, a1 = V[f"rnd{f}_{t}_{j}"][:3], V[f"rnd{f}_{t}_{j + 1}"][:3]
                c(abs(math.dist(a0, a1) - (js[j + 1] - js[j])) < 1e-9, f"segment length kept (facing {f}, part {j})")
                car = V[f"carry{f}_{t}_{j}"]
                c(close([x - 0.5 for x in car], a1, 1e-9), f"joint {j + 1} is where segment {j} carries it (facing {f})")
    return bad


def main():
    jdk = None
    if "--jdk" in sys.argv:
        jdk = sys.argv[sys.argv.index("--jdk") + 1]
    jdk = jdk or os.environ.get("JAVA_HOME")
    javac = str(Path(jdk) / "bin" / "javac") if jdk else shutil.which("javac")
    if not javac or not Path(javac).exists():
        javac = shutil.which("javac")
    java = str(Path(javac).with_name("java"))
    SRC = {k: (J / k).read_text(encoding="utf-8") for k in PURE}
    out, err = run_harness(javac, java, SRC)
    check(out is not None, "harness compiles and runs" + ("" if out else "\n" + err[-3000:]))
    if out is None:
        print(f"limb: {PASS}/{PASS + FAIL} checks passed")
        return 1
    V, C = parse(out)
    # ---- layout ----
    fg = C["finger"]
    check(fg["err"] == 0 and fg["j"] == "[2,4,6]" and fg["f"] == "[1]" and fg["s"] == ["[2,3]", "[4,5]", "[6,7]"],
          f"finger (block, joint, block, joint, block, joint, block): 3 joints at 2/4/6, 4 segments, the first fixed - {fg}")
    b = C["bare"]
    check(b["err"] == 0 and b["j"] == "[1,3,5]" and b["f"] == "[]", f"a joint right at the base: the base is the fixed segment - {b}")
    ls = C["long_seg"]
    check(ls["err"] == 0 and ls["s"] == ["[3,4,5]", "[6,7]"], f"segments longer than one block stay together - {ls}")
    em = C["end_mid"]
    check(em["err"] == 0 and em["j"] == "[2]" and em["s"] == ["[2,3]"], f"the chain ends at the first gap - {em}")
    check(C["nojoint"]["err"] == 1, "no joint: refused (nothing moves)")
    check(C["axis"]["err"] == 2 and C["axis"]["at"] == 4, "a joint turned across the limb: refused, at that cell")
    check(C["many"]["err"] == 3 and C["many"]["at"] == 7, "more than 6 joints: refused")
    check(C["toolong"]["err"] == 4, "more than 16 cells in front of the base: refused")
    check(C["maxlen"]["err"] == 0, "exactly 16 cells: fine")
    # ---- kinematics ----
    bad = kin_checks(V)
    check(not bad, "forward kinematics (4 facings: rest, up, curl, sideways, limits, lengths, carried pivots)" + ("" if not bad else ": " + "; ".join(sorted(set(bad))[:6])))
    # ---- joint table ----
    lims = V["lims"]
    check(close(lims, [-90, 90, -20, 20] * 3), f"joint limits: pitch +-90, yaw +-20 - {lims}")
    check(V["speed"][2] == 6 and V["speed"][0] == 45.0, f"two rows per joint, 45 deg/s by default - {V['speed']}")
    check(close(V["clamp"], [90, -20, -90, 7]), f"targets past the limits are clamped - {V['clamp']}")
    run = V["run"]
    check(abs(run[0] - 40) <= 1 and close(run[1:], [90, -20, -90, 7]), f"90 deg at 45 deg/s takes 2 s (40 ticks), lands exactly - {run}")
    check(close(V["red"], [60, -60, 0, 60, 20, -20, 0]), f"redstone: top +60 / back-bottom -60 per joint, right +20 / left -20 - {V['red']}")
    check(close(V["all"], [60, -20] * 3), "all: every joint's pitch and yaw targets")
    # ---- mutants of the kinematics ----
    kin = SRC["limb/LimbKinematics.java"]
    mutants = [
        ("yaw sign (positive = left)", "CraneRigMath.axisAngle(0.0, 1.0, 0.0, -yaw)", "CraneRigMath.axisAngle(0.0, 1.0, 0.0, yaw)"),
        ("joint turned in the world frame, not the parent's", "q = CraneRigMath.normalize(CraneRigMath.mul(q, CraneRigMath.mul(",
         "q = CraneRigMath.normalize(CraneRigMath.mul(CraneRigMath.mul("),
        ("next pivot not carried by the parent", "double[] d = CraneRigMath.rotate(q, f[0] * step, f[1] * step, f[2] * step);",
         "double[] d = {f[0] * step, f[1] * step, f[2] * step};"),
        ("step from the base instead of from the previous joint", "int step = j == 0 ? joints[0] : joints[j] - joints[j - 1];", "int step = joints[j];"),
        ("pitch about the forward axis", "CraneRigMath.axisAngle(s[0], s[1], s[2], pitch)", "CraneRigMath.axisAngle(f[0], f[1], f[2], pitch)"),
        ("limits ignored", "double pitch = clamp(value(values, 2 * j), PITCH_MAX), yaw = clamp(value(values, 2 * j + 1), YAW_MAX);",
         "double pitch = value(values, 2 * j), yaw = value(values, 2 * j + 1);"),
    ]
    if "--fast" not in sys.argv:
        for name, old, new in mutants:
            if old not in kin:
                check(False, f"mutant '{name}': pattern not found")
                continue
            srcs = dict(SRC)
            srcs["limb/LimbKinematics.java"] = kin.replace(old, new, 1)
            mo, me = run_harness(javac, java, srcs)
            caught = mo is None or bool(kin_checks(parse(mo)[0]))
            check(caught, f"mutant caught: {name}")
    # ---- game wiring (source) ----
    rd = lambda rel: (J / rel).read_text(encoding="utf-8")
    part, base, asm, blk, joint, reg, mod, cmd = (rd("crane/rig/CranePartEntity.java"), rd("limb/LimbBaseBlockEntity.java"), rd("limb/LimbAssembler.java"),
                                                  rd("limb/LimbBaseBlock.java"), rd("limb/LimbJointBlock.java"), rd("limb/LimbRegistry.java"),
                                                  rd("RadarAddonMod.java"), rd("limb/LimbCommands.java"))
    co = part[part.index("private void claimOwner()"):]
    co = co[:co.index("\n\t}\n")]
    check("base.bind(this)" in co and "other.bindPart(this)" in co and co.index("base.bind(this)") < co.index("other.bindPart(this)")
          and co.index("other.bindPart(this)") < co.index("disassemble();"),
          "crane part entity: the crane base is asked first (unchanged), then any CranePartOwner, then the orphan rule")
    check("public boolean bindPart(CranePartEntity part)" in base and "implements CranePartOwner" in base, "the limb base owns its parts through CranePartOwner")
    tk = base[base.index("public void tick() {"):]
    tk = tk[:tk.index("\n\t}\n")]
    check("isLiveMinecraftLevel(level)" in tk and tk.index("s.step()") < tk.index("LimbKinematics.solve(") < tk.index("e.beforePose();")
          < tk.index("e.setPose("), "tick: live level only; servo -> kinematics -> beforePose -> setPose (as the crane base, RIG-S1)")
    check("f.tick(s);" in tk and "follow.onPacket(got, serverTime, System.nanoTime());" in base and "NBT_TIME, level.getGameTime()" in base,
          "client joints follow the server's progress (CraneRigFollow, RIG-S2): packets carry the server's game time")
    check("moving && ++syncAge >= SYNC_TICKS || !moving && wasMoving" in tk and "SYNC_TICKS = 20" in base,
          "server sends the joints while moving (every 20 ticks, within CraneRigFollow's 40) and once when they stop")
    asm_a = asm[asm.index("public static LimbAssembly assemble("):asm.index("public static LimbAssembly disassemble(")]
    check(asm_a.index("c.fillFromWorld(") < asm_a.index("c.removeBlocksFromWorld(") < asm_a.index("level.addFreshEntity(e)")
          and "e.setOwner(base);" in asm_a and "if (!chain.ok())" in asm_a,
          "assembly: laid out first (errors leave the world untouched), every part captures before any removes, then the entities")
    asm_d = asm[asm.index("public static LimbAssembly disassemble("):]
    check("for (int i = present.length - 1; i >= 0; i--)" in asm_d and asm_d.index("e.snapPose(") < asm_d.index("e.setOwner(null);")
          < asm_d.index("e.disassemble();") and "if (!missing.isEmpty() && !force)" in asm_d,
          "putting back: deepest first, snapped to rest, no half limb unless the base was broken")
    rm = base[base.index("public void remove() {"):]
    check("LimbAssembler.disassemble(sl, worldPosition, facing(), parts, joints, boundNow(), true)" in rm[:800], "base broken: the parts go back (forced)")
    check("isMovementAllowed" in asm and "getDestroySpeed(level, p) < 0.0F" in asm and "instanceof LimbBaseBlock" in asm,
          "cells: unbreakable / immovable blocks and another base end the limb (Create's movement rules)")
    check("LimbJointBlock.along(st, facing.getAxis())" in asm, "a joint must lie along the limb")
    check("IBE.onRemove(state, level, pos, newState)" in blk and "be.requestToggle(sp)" in blk and "be.setRedstone(up, down, left, right)" in blk,
          "base block: removal through Create's IBE, click toggles next tick, redstone in a block tick")
    check('register("limb_base"' in reg and 'register("limb_joint"' in reg and "LimbRegistry.register(bus)" in mod, "registry: new ids only, registered on the mod bus")
    check('Commands.literal("radar_limb").requires(s -> s.hasPermission(2))' in cmd and "player.pick(8.0, 1.0F, false)" in cmd, "debug command: operators, the looked-at base")
    # real-game run 11-16: parts went black (Flywheel 0.6.11 never re-allocates a light volume's texture when its box grows)
    lit, flw = rd("crane/rig/CranePartLighter.java"), rd("client/FlwLightVolumeMove.java")
    tl = lit[lit.index("public boolean tickLightListener() {"):]
    tl = tl[:tl.index("\n\t}\n")]
    check(tl.index("growBoundsForEdgeData(bounds);") < tl.index("FlwLightVolumeMove.bind(lightVolume)") < tl.index("lightVolume.move(bounds);")
          < tl.index("FlwLightVolumeMove.fit(lightVolume, was)") < tl.index("} finally {") < tl.index("FlwLightVolumeMove.unbind(lightVolume, was)"),
          "part lighter: the move is wrapped in bind -> move -> fit, unbind in a finally (the texture follows the box's size)")
    fit = flw[flw.index("public static void fit("):]
    fit = fit[:fit.index("\n\t}\n")]
    check("GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, GL30.GL_RG8, nx, ny, nz, 0, GL30.GL_RG, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);" in fit
          and "if (nx != was[0] || ny != was[1] || nz != was[2])" in fit
          and "volume.bind();" in flw and "volume.unbind();" in flw and "GlTextureUnit.fromGlEnum(was[3]).makeActive();" in flw,
          "light texture re-allocated only when the size changed, in Flywheel's own format (RG8 / RG / unsigned byte); texture unit restored")
    # top-level types only
    for f in sorted((J / "limb").glob("*.java")) + [J / "crane/rig/CranePartOwner.java"]:
        body = re.sub(r"//.*|/\*.*?\*/|\"(?:\\.|[^\"])*\"", "", f.read_text(encoding="utf-8"), flags=re.S)
        types = re.findall(r"\b(class|interface|record|enum)\s+\w+", body)
        check(len(types) == 1 and not re.search(r"new\s+\w+(<[^>]*>)?\s*\([^;{]*\)\s*\{", body), f"{f.name}: one top-level type, no nested / anonymous types")
    # assets / lang
    for rel in ("assets/radaraddon/blockstates/limb_base.json", "assets/radaraddon/blockstates/limb_joint.json", "assets/radaraddon/models/block/limb_base.json",
                "assets/radaraddon/models/block/limb_joint.json", "assets/radaraddon/models/item/limb_base.json", "assets/radaraddon/models/item/limb_joint.json",
                "data/radaraddon/loot_tables/blocks/limb_base.json", "data/radaraddon/loot_tables/blocks/limb_joint.json"):
        p = RES / rel
        try:
            json.loads(p.read_text(encoding="utf-8"))
            ok = True
        except Exception:
            ok = False
        check(ok, f"{rel} present and valid JSON")
    bs = json.loads((RES / "assets/radaraddon/blockstates/limb_base.json").read_text(encoding="utf-8"))["variants"]
    check(set(bs) == {f"facing={d}" for d in ("north", "east", "south", "west")}, "base blockstate covers the four facings")
    js = json.loads((RES / "assets/radaraddon/blockstates/limb_joint.json").read_text(encoding="utf-8"))["variants"]
    check(set(js) == {"axis=x", "axis=z"} and js["axis=x"].get("y") == 90, "joint blockstate: limb along z, turned 90 for x")
    jm = json.loads((RES / "assets/radaraddon/models/block/limb_joint.json").read_text(encoding="utf-8"))
    shape = re.findall(r"Block\.box\(([^)]*)\)", joint[joint.index("SHAPE_Z"):joint.index("SHAPE_X")])
    boxes = [[float(x) for x in s.split(",")] for s in shape]
    els = [e["from"] + e["to"] for e in jm["elements"]]
    check(sorted(boxes) == sorted(els), "joint model elements = the joint's outline (limb along z)")
    tag = json.loads((RES / "data/minecraft/tags/blocks/mineable/pickaxe.json").read_text(encoding="utf-8"))["values"]
    check("radaraddon:limb_base" in tag and "radaraddon:limb_joint" in tag, "both mineable with a pickaxe")
    en = json.loads((RES / "assets/radaraddon/lang/en_us.json").read_text(encoding="utf-8"))
    zh = json.loads((RES / "assets/radaraddon/lang/zh_cn.json").read_text(encoding="utf-8"))
    keys = set(re.findall(r'msg\("(\w+)"', asm)) | {"empty_hand"}
    need = {f"message.radaraddon.limb_base.{k}" for k in keys} | {"block.radaraddon.limb_base", "block.radaraddon.limb_joint"}
    miss = sorted(k for k in need if k not in en or k not in zh)
    check(not miss, "every message the limb shows has en / zh text" + (f": {miss}" if miss else ""))
    check(all(en[k].count("%s") == zh[k].count("%s") for k in need if k in en and k in zh), "en / zh placeholders match")
    print(f"limb: {PASS}/{PASS + FAIL} checks passed")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
