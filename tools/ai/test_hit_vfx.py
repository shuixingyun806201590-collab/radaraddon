"""VFX-HIT-1 (docs/ai/tasks/2026-11-18-vfx-hit1-impact-visuals.md, acceptance 4a-4c): offline tests.

Compiles the REAL pure classes from src/main/java/com/yourname/radaraddon/sfx/hit/ (HitVfxPlan, HitVfxMath, HitSfxEvent and
the enums they use; no Minecraft types) with a Java test main and runs it.
  (default)   : checks on the working tree + source contract (4b) -> all must pass
  --mutate    : apply each source mutation to a copy, recompile, run -> every mutation must be KILLED
  --only=NAME : run just the mutation(s) whose name contains NAME and print the failing checks
  --src=DIR   : use another checkout's src/main/java/com/yourname/radaraddon (regression demo on the old code, 4c)
Offline harness only: "harness passes", never "game verified".
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SRC = os.path.join(ROOT, "src", "main", "java", "com", "yourname", "radaraddon")
PURE = ["HitSfxKind.java", "HitSfxMaterial.java", "HitSfxCaliber.java", "HitSfxEvent.java", "HitVfxMath.java", "HitVfxPlan.java"]

HARNESS = r'''
import com.yourname.radaraddon.sfx.hit.*;

public class HitVfxChecks {
  static int pass, fail;
  static void ok(boolean c, String m){ if(c) pass++; else { fail++; System.out.println("FAIL " + m); } }
  static boolean near(double a, double b, double e){ return Math.abs(a - b) <= e; }
  static double[] v(double x, double y, double z){ return new double[]{x, y, z}; }
  static final double[] UP = v(0, 1, 0), DOWNISH = HitVfxMath.unit(1, -0.15, 0);
  static HitVfxPlan plan(HitSfxKind k, HitSfxMaterial m, HitSfxCaliber c, int count, double dist, int setting, double inten){
    return HitVfxPlan.of(k, m, c, count, DOWNISH, UP, dist, setting, inten);
  }
  static HitVfxPlan near(HitSfxKind k, HitSfxMaterial m, HitSfxCaliber c){ return plan(k, m, c, 1, 10, HitVfxPlan.SETTING_ALL, 1.0); }
  static int bits(HitVfxPlan p){ return p.sparks + p.embers + p.chips + p.tracer + p.fire + p.smoke + p.debris + p.dust + (p.hotLife > 0 ? 1 : 0); }

  public static void main(String[] a){
    // 4a reflection = CBC 5.8.2 clipAndDamage BOUNCE: v - n (n.v) 1.7, normalised
    double[] d = DOWNISH, n = UP;
    double[] r = HitVfxMath.reflect(d, n);
    double[] e = HitVfxMath.unit(d[0] - n[0] * HitVfxMath.dot(n, d) * 1.7, d[1] - n[1] * HitVfxMath.dot(n, d) * 1.7, d[2] - n[2] * HitVfxMath.dot(n, d) * 1.7);
    ok(near(r[0], e[0], 1e-9) && near(r[1], e[1], 1e-9) && near(r[2], e[2], 1e-9), "4a reflect = CBC formula");
    ok(r[1] > 0 && r[0] > 0.9, "4a glancing bounce keeps going forward and lifts");
    double[] head = HitVfxMath.reflect(v(0, -1, 0), UP);
    ok(near(head[1], 1, 1e-9), "4a head-on bounce comes straight back");
    // normal fixing
    double[] fn = HitVfxMath.fixNormal(v(1, 0, 0), v(0, 0, 0));
    ok(near(fn[0], -1, 1e-9), "4a unknown normal = -dir");
    fn = HitVfxMath.fixNormal(v(0, -1, 0), v(0, -1, 0));
    ok(near(fn[1], 1, 1e-9), "4a normal facing along the shot is flipped");
    fn = HitVfxMath.fixNormal(v(0, 0, 0), v(0, 0, 0));
    ok(near(fn[1], 1, 1e-9), "4a both unknown = up");
    double[] fd = HitVfxMath.fixDir(v(0, 0, 0), v(0, 0, 1));
    ok(near(fd[2], -1, 1e-9), "4a unknown dir = into the face");
    // cone / hemisphere / basis
    java.util.Random rnd = new java.util.Random(7);
    boolean inCone = true, unitOk = true, hemi = true;
    for (int i = 0; i < 2000; i++) {
      double[] ax = HitVfxMath.unit(rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian());
      double[] c = HitVfxMath.cone(ax, Math.toRadians(30), rnd.nextDouble(), rnd.nextDouble());
      if (HitVfxMath.dot(c, ax) < Math.cos(Math.toRadians(30)) - 1e-9) inCone = false;
      if (!near(HitVfxMath.len(c), 1, 1e-9)) unitOk = false;
      double[] h = HitVfxMath.cone(ax, Math.PI / 2, rnd.nextDouble(), rnd.nextDouble());
      if (HitVfxMath.dot(h, ax) < -1e-9) hemi = false;
    }
    ok(inCone, "4a cone stays within its half angle");
    ok(unitOk, "4a cone samples are unit");
    ok(hemi, "4a hemisphere stays on the face side");
    double[][] b = HitVfxMath.basis(UP);
    ok(near(HitVfxMath.dot(b[0], UP), 0, 1e-9) && near(HitVfxMath.dot(b[1], UP), 0, 1e-9) && near(HitVfxMath.dot(b[0], b[1]), 0, 1e-9)
       && near(HitVfxMath.len(b[0]), 1, 1e-9) && near(HitVfxMath.len(b[1]), 1, 1e-9), "4a basis orthonormal");
    // quantisation round trip <= 1/127
    double worst = 0;
    for (int i = -1000; i <= 1000; i++) { double x = i / 1000.0; worst = Math.max(worst, Math.abs(HitVfxMath.dq(HitVfxMath.q(x)) - x)); }
    ok(worst <= 1.0 / 127 + 1e-6, "4a quantisation error " + worst);
    ok(HitVfxMath.q(Double.NaN) == 0 && HitVfxMath.q(5) == 127 && HitVfxMath.q(-5) == -127, "4a quantisation clamps");
    ok(near(HitVfxMath.dq(HitVfxMath.q(-1) & 255), -1, 1e-6), "4a dq reads an unsigned wire byte as signed");
    // distance bands, both sides of every bound
    ok(HitVfxPlan.lod(48, HitSfxCaliber.SMALL) == 1.0 && HitVfxPlan.lod(48.01, HitSfxCaliber.SMALL) == 0.6, "4a lod 48");
    ok(HitVfxPlan.lod(96, HitSfxCaliber.SMALL) == 0.6 && HitVfxPlan.lod(96.01, HitSfxCaliber.SMALL) == 0.3, "4a lod 96");
    ok(HitVfxPlan.lod(192, HitSfxCaliber.MEDIUM) == 0.3 && HitVfxPlan.lod(192.01, HitSfxCaliber.MEDIUM) == 0, "4a lod 192 medium");
    ok(HitVfxPlan.lod(192.01, HitSfxCaliber.LARGE) == 0.15 && HitVfxPlan.lod(320, HitSfxCaliber.LARGE) == 0.15
       && HitVfxPlan.lod(320.01, HitSfxCaliber.LARGE) == 0, "4a lod 320 large");
    ok(HitVfxPlan.lod(Double.NaN, HitSfxCaliber.LARGE) == 0, "4a lod NaN");
    HitVfxPlan farL = plan(HitSfxKind.PENETRATE, HitSfxMaterial.STEEL, HitSfxCaliber.LARGE, 1, 250, 0, 1.0);
    ok(!farL.empty && farL.flashSize > 0 && farL.glowSize > 0 && bits(farL) == 0, "4a far large = flash + glow only");
    ok(plan(HitSfxKind.PENETRATE, HitSfxMaterial.STEEL, HitSfxCaliber.MEDIUM, 1, 250, 0, 1.0).empty, "4a far medium = nothing");
    ok(plan(HitSfxKind.PENETRATE, HitSfxMaterial.STEEL, HitSfxCaliber.LARGE, 1, 330, 0, 1.0).empty, "4a beyond 320 = nothing");
    HitVfxPlan pNear = near(HitSfxKind.PENETRATE, HitSfxMaterial.STEEL, HitSfxCaliber.LARGE);
    HitVfxPlan pMid = plan(HitSfxKind.PENETRATE, HitSfxMaterial.STEEL, HitSfxCaliber.LARGE, 1, 60, 0, 1.0);
    ok(pMid.sparks == Math.round(pNear.sparks * 0.6), "4a 60 blocks = 0.6 of the sparks " + pMid.sparks + "/" + pNear.sparks);
    // particle setting
    for (HitSfxKind k : new HitSfxKind[]{HitSfxKind.RICOCHET, HitSfxKind.NONPEN, HitSfxKind.PENETRATE}) {
      HitVfxPlan m = plan(k, HitSfxMaterial.STEEL, HitSfxCaliber.LARGE, 1, 10, HitVfxPlan.SETTING_MINIMAL, 1.0);
      ok(!m.empty && m.flashSize > 0 && m.glowSize > 0 && bits(m) == 0, "4a minimal = flash + glow only " + k);
      HitVfxPlan dec = plan(k, HitSfxMaterial.STEEL, HitSfxCaliber.LARGE, 1, 10, HitVfxPlan.SETTING_DECREASED, 1.0);
      HitVfxPlan all = near(k, HitSfxMaterial.STEEL, HitSfxCaliber.LARGE);
      ok(dec.sparks == Math.round(all.sparks * 0.5), "4a decreased = half the sparks " + k);
    }
    // flyby / water
    ok(near(HitSfxKind.FLYBY_SUB, HitSfxMaterial.STEEL, HitSfxCaliber.LARGE).empty && near(HitSfxKind.FLYBY_SUPER, HitSfxMaterial.STEEL, HitSfxCaliber.SMALL).empty, "4a flyby = nothing");
    ok(near(HitSfxKind.SURFACE, HitSfxMaterial.WATER, HitSfxCaliber.LARGE).empty, "4a water = nothing (CBC splash)");
    ok(HitVfxPlan.of(null, HitSfxMaterial.STEEL, HitSfxCaliber.LARGE, 1, DOWNISH, UP, 1, 0, 1).empty, "4a null kind");
    // calibre order
    for (HitSfxKind k : new HitSfxKind[]{HitSfxKind.RICOCHET, HitSfxKind.NONPEN, HitSfxKind.PENETRATE}) {
      HitVfxPlan s = near(k, HitSfxMaterial.STEEL, HitSfxCaliber.SMALL), m = near(k, HitSfxMaterial.STEEL, HitSfxCaliber.MEDIUM),
                 l = near(k, HitSfxMaterial.STEEL, HitSfxCaliber.LARGE);
      ok(s.sparks <= m.sparks && m.sparks <= l.sparks && s.total() <= m.total() && m.total() <= l.total(), "4a calibre order " + k);
      ok(s.flashSize <= m.flashSize && m.flashSize <= l.flashSize, "4a flash grows with calibre " + k);
    }
    for (HitSfxMaterial mt : new HitSfxMaterial[]{HitSfxMaterial.EARTH, HitSfxMaterial.WOOD, HitSfxMaterial.CONCRETE}) {
      HitVfxPlan s = near(HitSfxKind.SURFACE, mt, HitSfxCaliber.SMALL), l = near(HitSfxKind.SURFACE, mt, HitSfxCaliber.LARGE);
      ok(s.debris <= l.debris && s.total() <= l.total(), "4a calibre order surface " + mt);
    }
    // cap
    HitVfxPlan big = plan(HitSfxKind.PENETRATE, HitSfxMaterial.STEEL, HitSfxCaliber.LARGE, 255, 5, 0, 5.0);
    ok(big.total() <= 160 && big.total() >= 152, "4a cap 160 per event: " + big.total());
    ok(big.sparks > big.embers, "4a cap keeps the proportions");
    // intensity clamp, merged count
    ok(plan(HitSfxKind.RICOCHET, HitSfxMaterial.STEEL, HitSfxCaliber.MEDIUM, 1, 10, 0, 5.0).sparks == plan(HitSfxKind.RICOCHET, HitSfxMaterial.STEEL, HitSfxCaliber.MEDIUM, 1, 10, 0, 2.0).sparks, "4a intensity clamps at 2");
    ok(plan(HitSfxKind.RICOCHET, HitSfxMaterial.STEEL, HitSfxCaliber.MEDIUM, 1, 10, 0, 0.0).sparks == plan(HitSfxKind.RICOCHET, HitSfxMaterial.STEEL, HitSfxCaliber.MEDIUM, 1, 10, 0, 0.25).sparks, "4a intensity clamps at 0.25");
    ok(plan(HitSfxKind.NONPEN, HitSfxMaterial.STEEL, HitSfxCaliber.SMALL, 4, 10, 0, 1.0).sparks == 2 * near(HitSfxKind.NONPEN, HitSfxMaterial.STEEL, HitSfxCaliber.SMALL).sparks, "4a merged x4 = sqrt -> x2");
    ok(plan(HitSfxKind.NONPEN, HitSfxMaterial.STEEL, HitSfxCaliber.SMALL, 100, 10, 0, 1.0).sparks == 3 * near(HitSfxKind.NONPEN, HitSfxMaterial.STEEL, HitSfxCaliber.SMALL).sparks, "4a merged count capped at 9");
    // ricochet (user's main reference): warm radial sparks leaning to the bounce, dark chips, deflected tracer, hot spot
    HitVfxPlan ric = near(HitSfxKind.RICOCHET, HitSfxMaterial.STEEL, HitSfxCaliber.LARGE);
    ok(ric.style == HitVfxPlan.STYLE_RICOCHET && ric.sparks == 45 && ric.chips == 10 && ric.tracer == 1 && ric.hotLife == 16, "4a ricochet large layers");
    ok(ric.sparkBias > 0 && near(ric.r[0], r[0], 1e-9) && near(ric.r[1], r[1], 1e-9), "4a ricochet leans to CBC's bounce");
    ok(plan(HitSfxKind.RICOCHET, HitSfxMaterial.STEEL, HitSfxCaliber.LARGE, 1, 10, HitVfxPlan.SETTING_MINIMAL, 1).tracer == 0, "4a no tracer on minimal");
    ok(plan(HitSfxKind.RICOCHET, HitSfxMaterial.STEEL, HitSfxCaliber.LARGE, 1, 150, 0, 1).tracer == 1, "4a tracer still at 150");
    HitVfxPlan pen = near(HitSfxKind.PENETRATE, HitSfxMaterial.STEEL, HitSfxCaliber.MEDIUM);
    ok(pen.style == HitVfxPlan.STYLE_PENETRATE && pen.sparkForward > 0.3 && pen.fire > 0 && pen.smoke > 0 && pen.tracer == 0, "4a penetration layers");
    ok(pen.hotLife > near(HitSfxKind.NONPEN, HitSfxMaterial.STEEL, HitSfxCaliber.MEDIUM).hotLife, "4a penetration hot spot lasts longer");
    HitVfxPlan land = near(HitSfxKind.SURFACE, HitSfxMaterial.STEEL, HitSfxCaliber.MEDIUM), np = near(HitSfxKind.NONPEN, HitSfxMaterial.STEEL, HitSfxCaliber.MEDIUM);
    ok(land.style == HitVfxPlan.STYLE_NONPEN && land.sparks < np.sparks && land.sparks > 0, "4a steel landing = weak non-pen");
    // surfaces
    HitVfxPlan earth = near(HitSfxKind.SURFACE, HitSfxMaterial.EARTH, HitSfxCaliber.MEDIUM);
    ok(earth.debris > 0 && earth.dust > 0 && earth.sparks == 0 && earth.flashSize == 0, "4a earth = debris + dust");
    ok(near(HitSfxKind.SURFACE, HitSfxMaterial.EARTH, HitSfxCaliber.LARGE).flashSize > 0, "4a earth large small flash");
    ok(near(HitSfxKind.SURFACE, HitSfxMaterial.CONCRETE, HitSfxCaliber.MEDIUM).sparks > 0, "4a stone sparks");
    ok(near(HitSfxKind.SURFACE, HitSfxMaterial.WOOD, HitSfxCaliber.SMALL).debris > 0, "4a wood splinters");
    ok(plan(HitSfxKind.SURFACE, HitSfxMaterial.EARTH, HitSfxCaliber.SMALL, 1, 250, 0, 1).empty, "4a far small earth = nothing");
    HitVfxPlan farEarth = plan(HitSfxKind.SURFACE, HitSfxMaterial.EARTH, HitSfxCaliber.LARGE, 1, 250, 0, 1);
    ok(!farEarth.empty && farEarth.flashSize > 0 && bits(farEarth) == 0, "4a far large earth = flash only");
    // event geometry
    HitSfxEvent ev = new HitSfxEvent(HitSfxKind.RICOCHET, HitSfxMaterial.STEEL, HitSfxCaliber.LARGE, 0, 1, 1, 2, 3, 4f, 77L, 10, 20, 30, 0.5f, Float.NaN, 0.1f, 0f, 1f, 0f);
    ok(ev.shipId == 77L && ev.lx == 10 && ev.lz == 30 && ev.dx == 0.5f && ev.dy == 0f && ev.ny == 1f, "4a event keeps the geometry, NaN -> 0");
    HitSfxEvent old = new HitSfxEvent(HitSfxKind.NONPEN, HitSfxMaterial.STEEL, HitSfxCaliber.SMALL, 0, 1, 1, 2, 3, 4f);
    ok(old.shipId == 0L && old.dx == 0f && old.nx == 0f, "4a old constructor = no geometry");
    System.out.println("CHECKS pass=" + pass + " fail=" + fail);
    System.exit(fail == 0 ? 0 : 1);
  }
}
'''

MUTATIONS = [
    ("elasticity-2", "HitVfxMath.java", "CBC_ELASTICITY = 1.7;", "CBC_ELASTICITY = 2.0;"),
    ("normal-not-flipped", "HitVfxMath.java", "if (known(d) && dot(m, d) > 0) m = new double[]{-m[0], -m[1], -m[2]};", ""),
    ("unknown-normal-up", "HitVfxMath.java", "if (!known(m)) m = known(d) ? new double[]{-d[0], -d[1], -d[2]} : new double[]{0, 1, 0};", "if (!known(m)) m = new double[]{0, 1, 0};"),
    ("cone-wrong-angle", "HitVfxMath.java", "double c = 1.0 - u1 * (1.0 - cosMax);", "double c = 1.0 - u1 * (1.2 - cosMax);"),
    ("q-scale-100", "HitVfxMath.java", "long r = Math.round(v * 127.0);", "long r = Math.round(v * 100.0);"),
    ("dq-unsigned", "HitVfxMath.java", "return (byte) b / 127f;", "return b / 127f;"),
    ("lod-near-64", "HitVfxPlan.java", "NEAR = 48.0,", "NEAR = 64.0,"),
    ("lod-any-calibre-far", "HitVfxPlan.java", "if (distance <= LIMIT && c == HitSfxCaliber.LARGE) return 0.15;", "if (distance <= LIMIT) return 0.15;"),
    ("minimal-keeps-some", "HitVfxPlan.java", "SETTING_DECREASED ? 0.5 : 0.0;", "SETTING_DECREASED ? 0.5 : 0.2;"),
    ("cap-400", "HitVfxPlan.java", "MAX_PER_EVENT = 160;", "MAX_PER_EVENT = 400;"),
    ("cap-off", "HitVfxPlan.java", "if (t <= MAX_PER_EVENT) return p;", "if (true) return p;"),
    ("flyby-draws", "HitVfxPlan.java", "|| kind.flyby() ||", "||"),
    ("water-draws", "HitVfxPlan.java", "|| material == HitSfxMaterial.WATER) return EMPTY;", ") return EMPTY;"),
    ("count-linear", "HitVfxPlan.java", "Math.sqrt(Math.max(1, Math.min(9, count)))", "Math.max(1, Math.min(9, count))"),
    ("far-keeps-sparks", "HitVfxPlan.java", "if (far) f = 0;", ""),
    ("tracer-on-minimal", "HitVfxPlan.java", "c[3] = far || minimal || lod < 0.3 ? 0 : 1;", "c[3] = far || lod < 0.3 ? 0 : 1;"),
    ("hot-on-minimal", "HitVfxPlan.java", "return far || minimal ? 0 : life;", "return far ? 0 : life;"),
    ("pen-no-forward", "HitVfxPlan.java", "pick(caliber, 0.14, 0.22, 0.32), 0.4, 0.0, speed));", "pick(caliber, 0.14, 0.22, 0.32), 0.0, 0.0, speed));"),
    ("ricochet-no-bias", "HitVfxPlan.java", "pick(caliber, 0.12, 0.18, 0.26), 0.0, 0.45, speed));", "pick(caliber, 0.12, 0.18, 0.26), 0.0, 0.0, speed));"),
    ("intensity-unclamped", "HitVfxPlan.java", "Math.max(0.25, Math.min(2.0,", "Math.max(0.0, Math.min(9.0,"),
    ("event-nan-kept", "HitSfxEvent.java", "return Float.isFinite(v) ? v : 0f;", "return v;"),
    ("steel-landing-full", "HitVfxPlan.java", "double weak = steel && kind == HitSfxKind.SURFACE ? 0.6 : 1.0;", "double weak = 1.0;"),
]


def pkg(src):
    return os.path.join(src, "sfx", "hit")


def run(pkg_dir, label):
    tmp = tempfile.mkdtemp(prefix="hitvfx_")
    try:
        files = [os.path.join(pkg_dir, f) for f in PURE]
        missing = [f for f in files if not os.path.exists(f)]
        if missing:
            return False, "%s: missing %s" % (label, ", ".join(os.path.basename(m) for m in missing))
        with open(os.path.join(tmp, "HitVfxChecks.java"), "w") as f:
            f.write(HARNESS)
        r = subprocess.run(["javac", "-nowarn", "-encoding", "UTF-8", "-d", tmp] + files + [os.path.join(tmp, "HitVfxChecks.java")],
                           capture_output=True, text=True)
        if r.returncode != 0:
            return False, "%s: compile failed\n%s" % (label, r.stderr[-3000:])
        r = subprocess.run(["java", "-cp", tmp, "HitVfxChecks"], capture_output=True, text=True, timeout=120)
        return r.returncode == 0, "%s:\n%s" % (label, (r.stdout + r.stderr).strip())
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def mutated_copy(mut):
    name, fname, old, new = mut
    d = tempfile.mkdtemp(prefix="hitvfx_mut_")
    for f in PURE:
        shutil.copy(os.path.join(pkg(SRC), f), d)
    p = os.path.join(d, fname)
    s = open(p, encoding="utf-8").read()
    if old not in s:
        raise SystemExit("mutation %s: pattern not found in %s" % (name, fname))
    open(p, "w", encoding="utf-8").write(s.replace(old, new, 1))
    return d


def read(rel, src=SRC):
    with open(os.path.join(src, rel), encoding="utf-8") as f:
        return f.read()


def source_contract():
    """Acceptance 4b (supplementary to the tests above)."""
    out = []
    net = read("sfx/hit/HitSfxNetwork.java")
    if 'PROTOCOL = "2"' not in net:
        out.append("hitsfx protocol is not 2")
    main = read("network/RadarAddonNetwork.java")
    if not re.search(r'PROTOCOL(?:_VERSION)?\s*=\s*"377"', main):
        out.append("main protocol changed")
    if len(re.findall(r"\bregisterMessage\s*\(|\.messageBuilder\s*\(", main)) != 251:
        out.append("main channel registrations changed")
    if 'PROTOCOL = "13"' not in read("network/ExtNetwork.java"):
        out.append("ext protocol changed")
    for f in ["HitVfxMath.java", "HitVfxPlan.java", "HitSfxEvent.java"]:
        if re.search(r"^import\s+net\.minecraft", read("sfx/hit/" + f), re.M):
            out.append(f + " imports Minecraft (must stay pure)")
    pkt = read("sfx/hit/HitSfxBatchPacket.java")
    if "ShipAnchorCodec.write" not in pkt or "ShipAnchorCodec.read" not in pkt or pkt.count("HitVfxMath.q(") != 6 or pkt.count("HitVfxMath.dq(") != 6:
        out.append("packet does not carry anchor + 6 quantised components both ways")
    for f in ["client/HitVfxClient.java", "client/HitVfxRenderType.java", "client/particle/HitSparkParticle.java",
              "client/particle/HitGlowParticle.java", "client/particle/HitSparkParticleProvider.java", "client/particle/HitGlowParticleProvider.java"]:
        try:
            s = read(f)
        except FileNotFoundError:
            out.append("missing " + f)
            continue
        if re.search(r"\n\s+(?:public |private |protected )?(?:static )?(?:final )?(?:class|record|enum|interface) \w+", s):
            out.append(f + " has a nested type (AGENTS: top-level types for render / EventBus)")
    rcv = read("client/HitSfxClient.java")
    i, j = rcv.find("HitVfxClient.spawn(mc, e)"), rcv.find("HitSfxClientConfig.enabled()")
    if i < 0 or j < 0 or i > j:
        out.append("HitSfxClient.receive must spawn the visuals before (and regardless of) the sound switch")
    mp = read("init/ModParticles.java")
    cs = read("client/screen/ClientSetup.java")
    for pid, prov in (("hit_spark", "HitSparkParticleProvider"), ("hit_glow", "HitGlowParticleProvider")):
        if '"%s"' % pid not in mp:
            out.append("ModParticles lacks " + pid)
        if prov not in cs:
            out.append("ClientSetup does not register " + prov)
        js = os.path.join(ROOT, "src", "main", "resources", "assets", "radaraddon", "particles", pid + ".json")
        if not os.path.exists(js):
            out.append("missing particles/%s.json" % pid)
            continue
        for tex in re.findall(r'"radaraddon:([a-z_]+)"', open(js).read()):
            if not os.path.exists(os.path.join(ROOT, "src", "main", "resources", "assets", "radaraddon", "textures", "particle", tex + ".png")):
                out.append("particles/%s.json -> missing texture %s" % (pid, tex))
    r = subprocess.run([sys.executable, os.path.join(ROOT, "tools", "ai", "sfx_hit", "vfx_textures.py"), "--check"], capture_output=True, text=True)
    if r.returncode != 0:
        out.append("textures: " + r.stdout.strip())
    return out


def main():
    args = sys.argv[1:]
    only = next((x.split("=", 1)[1] for x in args if x.startswith("--only=")), None)
    src = next((x.split("=", 1)[1] for x in args if x.startswith("--src=")), None)
    if "--mutate" in args or only:
        killed = 0
        muts = [m for m in MUTATIONS if not only or only in m[0]]
        for m in muts:
            d = mutated_copy(m)
            try:
                good, text = run(d, m[0])
            finally:
                shutil.rmtree(d, ignore_errors=True)
            killed += 0 if good else 1
            print(("SURVIVED " if good else "KILLED ") + m[0])
            if only:
                print(text)
        print(f"MUTATIONS killed={killed}/{len(muts)}")
        sys.exit(0 if killed == len(muts) else 1)
    if src:
        good, text = run(pkg(src), "other source " + src)
        print(text)
        sys.exit(0 if good else 1)
    good, text = run(pkg(SRC), "working tree")
    print(text)
    bad = source_contract()
    print("SOURCE contract (4b): " + ("; ".join(bad) if bad else "ok"))
    sys.exit(0 if good and not bad else 1)


if __name__ == "__main__":
    main()
