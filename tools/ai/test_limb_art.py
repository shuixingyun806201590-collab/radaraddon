#!/usr/bin/env python3
"""LIMB-4 in-game hinge look (user 11-17 「趁早把刚做完的铰链推上去吧」; approved art/limb/preview/hinge.html @4aff4b53).

- The part data the game reads (assets/radaraddon/limb/hinge_art.json) is what the preview defines
  (node tools/ai/limb/hinge_art_export.mjs, when node is there).
- The real LimbHingePose (pure) through javac gives the preview's own body matrices (tools/ai/limb/hinge_pose_fixture.json:
  the preview's hingeRig() / pose() on three.js r128) at every fixture pose. Mutants must be caught.
- The loader models (radaraddon:limb_hinge) stay inside Minecraft's -16..32 px: every vertex at rest and over the joint's
  range; between bodies no box sinks into another past the preview's tolerance (rigid groups, the preview's own pairs allowed)
  and no two faces of different bodies lie on each other (flicker) - the preview's checks, here on the game's matrices.
- Source wiring: loader registered (client, top-level), the model hidden inside contraptions and drawn per joint angle,
  textures present.
Run: python tools/ai/test_limb_art.py [--jdk <JDK>]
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
POSE = "limb/art/LimbHingePose.java"
ART = RES / "assets/radaraddon/limb/hinge_art.json"
FIX = ROOT / "tools/ai/limb/hinge_pose_fixture.json"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def harness(art, poses, kind="std"):
    c = art["kinds"][kind]["cfg"]
    ya = art["kinds"][kind].get("yawCyl", [])
    arr = lambda v: "new double[] {" + ", ".join(repr(float(x)) for x in v) + "}"
    a = "new double[][] {" + ", ".join(arr(k["A"]) for k in ya) + "}"
    b = "new double[][] {" + ", ".join(arr(k["B"]) for k in ya) + "}"
    lines = [f'  p({x!r}, {y!r});' for x, y in poses]
    return f'''
package com.yourname.radaraddon.limb.art;
public final class LimbArtHarness {{
 static final LimbHingePose H = new LimbHingePose({arr(c["F"])}, {float(c["rM"])!r}, {float(c["phi0"])!r}, {float(c["rod"])!r}, {a}, {b}, {float(art["kinds"][kind].get("yawRodLen", 0))!r}, {"true" if c.get("flip") else "false"});
 static void p(double pitch, double yaw) {{
  double[][] m = H.bodies(pitch, yaw);
  StringBuilder s = new StringBuilder("M " + pitch + " " + yaw + " " + H.cylinderLength(pitch));
  for (int i = 0; i < LimbHingePose.COUNT; i++) {{
   if (m[i] == null) continue;
   s.append(" ").append(LimbHingePose.NAMES[i]);
   for (double v : m[i]) s.append(",").append(v);
  }}
  System.out.println(s);
  double[][] c = H.inChild(pitch, yaw);
  double[] back = LimbHingePose.mul(m[LimbHingePose.L], c[LimbHingePose.F]);
  double e = 0; for (int i = 0; i < 16; i++) e = Math.max(e, Math.abs(back[i] - m[LimbHingePose.F][i]));
  System.out.println("C " + pitch + " " + yaw + " " + e);
  // R3h: turned over at the negated angles, the joint frame (the link) is the same one
  double[] r = {{-1, 0, 0, 0, 0, 1, 0, 0, 0, 0, -1, 0, 0, 0, 0, 1}};
  double[] lu = LimbHingePose.mul(LimbHingePose.turnedOver(H.bodies(-pitch, -yaw))[LimbHingePose.L], r);
  double u = 0; for (int i = 0; i < 16; i++) u = Math.max(u, Math.abs(lu[i] - m[LimbHingePose.L][i]));
  System.out.println("U " + pitch + " " + yaw + " " + u);
 }}
 public static void main(String[] a) {{
{chr(10).join(lines)}
 }}
}}
'''


def run(javac, java, src, art, poses, kind="std"):
    with tempfile.TemporaryDirectory(prefix="radar-limb-art-") as d:
        files = []
        for rel, text in ((POSE, src), ("limb/art/LimbArtHarness.java", harness(art, poses, kind))):
            p = Path(d, "src", rel)
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
            files.append(str(p))
        out = Path(d, "out")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-nowarn", "-d", str(out), *files], capture_output=True, text=True)
        if r.returncode:
            return None, r.stdout + r.stderr
        r = subprocess.run([java, "-cp", str(out), "com.yourname.radaraddon.limb.art.LimbArtHarness"], capture_output=True, text=True)
        if r.returncode:
            return None, r.stdout + r.stderr
        return r.stdout, ""


def parse(out):
    M, C = {}, {}
    U = parse.U = {}
    for line in out.splitlines():
        f = line.split()
        if f[0] == "M":
            key = (float(f[1]), float(f[2]))
            bodies = {}
            for tok in f[4:]:
                name, *vals = tok.split(",")
                bodies[name] = [float(v) for v in vals]
            M[key] = (float(f[3]), bodies)
        elif f[0] == "C":
            C[(float(f[1]), float(f[2]))] = float(f[3])
        elif f[0] == "U":
            U[(float(f[1]), float(f[2]))] = float(f[3])
    return M, C


def compare(M, fixture):
    """Worst difference between the Java matrices and the preview's (three.js), and the cylinder lengths."""
    worst, where = 0.0, ""
    for p in fixture:
        key = (float(p["pitch"]), float(p["yaw"]))
        if key not in M:
            return 1e9, f"pose {key} missing"
        length, bodies = M[key]
        if abs(length - p["cylLen"]) > worst:
            worst, where = abs(length - p["cylLen"]), f"cylinder length at {key}"
        for name, ref in p["m"].items():
            got = bodies.get(name)
            if got is None:
                return 1e9, f"{name} missing at {key}"
            d = max(abs(a - b) for a, b in zip(got, ref))
            if d > worst:
                worst, where = d, f"{name} at {key}"
    return worst, where


# ---- the preview's own checks (art/limb/preview/hinge.html checkRig / zfight), on the game's matrices ----
ALLOW = {frozenset(p.split("|")) for p in ("mainPin|lever", "pinP|dogbone", "pinR|rocker", "pinK|dogbone", "pinK|bigRod", "pinC|bigBarrel", "bigBarrel|bigRod",
                                           "mainPin|cheek", "pinF|barrel", "pinM|rod", "barrel|rod", "yawPinA|ybarrel", "yawPinB|yrod",
                                           "ybarrel|yrod", "cradle|saddle")}
EPS = 0.1 / 16
# the preview's rigid bodies: the crank is one body with the link (keyed on the pin end) or, flipped (v14), with the fork
RIGID = {"LEVER": "L"}


def rigid_for(art, kind="std"):
    return {"LEVER": "F"} if art["kinds"][kind]["cfg"].get("flip") else {"LEVER": "L"}
BODY_KEYS = [("P", "parent"), ("F", "fork"), ("L", "link"), ("LEVER", "lever"), ("BARREL_L", ("barrel", "-1")), ("BARREL_R", ("barrel", "1")),
             ("ROD_L", ("rod", "-1")), ("ROD_R", ("rod", "1")), ("YB0", "yawBarrel"), ("YR0", "yawRod"), ("YB1", "yawBarrel"), ("YR1", "yawRod")]


def mat_apply(m, v):
    return [m[0] * v[0] + m[4] * v[1] + m[8] * v[2] + m[12], m[1] * v[0] + m[5] * v[1] + m[9] * v[2] + m[13], m[2] * v[0] + m[6] * v[1] + m[10] * v[2] + m[14]]


def mat_dir(m, v):
    return [m[0] * v[0] + m[4] * v[1] + m[8] * v[2], m[1] * v[0] + m[5] * v[1] + m[9] * v[2], m[2] * v[0] + m[6] * v[1] + m[10] * v[2]]


def elem_rot(e):
    """The element's own turn: (origin in blocks, 3x3 columns) - three.js rotation[axis] = a."""
    if "r" not in e:
        return None
    a = math.radians(e["r"]["a"])
    c, s = math.cos(a), math.sin(a)
    ax = e["r"]["axis"]
    cols = {"x": [[1, 0, 0], [0, c, s], [0, -s, c]], "y": [[c, 0, -s], [0, 1, 0], [s, 0, c]], "z": [[c, s, 0], [-s, c, 0], [0, 0, 1]]}[ax]
    return [(v - 8) / 16 for v in e["r"]["o"]], cols


def obb(e, m):
    """Center, 3 unit axes, half sizes (blocks) of element e in body matrix m."""
    c = [((e["f"][k] + e["t"][k]) / 2 - 8) / 16 for k in range(3)]
    axes = [[1, 0, 0], [0, 1, 0], [0, 0, 1]]
    r = elem_rot(e)
    if r:
        o, cols = r
        d = [c[k] - o[k] for k in range(3)]
        c = [o[k] + cols[0][k] * d[0] + cols[1][k] * d[1] + cols[2][k] * d[2] for k in range(3)]
        axes = cols
    cw = mat_apply(m, c)
    aw = [mat_dir(m, a) for a in axes]
    aw = [[x / math.sqrt(sum(y * y for y in a)) for x in a] for a in aw]
    return cw, aw, [(e["t"][k] - e["f"][k]) / 32 for k in range(3)]


def dot(a, b):
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def cross(a, b):
    return [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]


def depth(A, B):
    T = [B[0][k] - A[0][k] for k in range(3)]
    axes = list(A[1]) + list(B[1])
    for a in A[1]:
        for b in B[1]:
            x = cross(a, b)
            n = dot(x, x)
            if n > 1e-9:
                n = math.sqrt(n)
                axes.append([x[0] / n, x[1] / n, x[2] / n])
    best = math.inf
    for L in axes:
        ra = sum(A[2][k] * abs(dot(A[1][k], L)) for k in range(3))
        rb = sum(B[2][k] * abs(dot(B[1][k], L)) for k in range(3))
        o = ra + rb - abs(dot(T, L))
        best = min(best, o)
        if best <= 0:
            return best
    return best


def parts(art, kind="std"):
    """Every element per body, with the players' blocks the preview checks against (the previous one in P, the next in L)."""
    k = art["kinds"][kind]
    out = []
    for body, key in BODY_KEYS:
        els = k[key[0]][key[1]] if isinstance(key, tuple) else k.get(key, [])
        for e in els:
            out.append((body, e))
    out.append(("P", {"f": [0.1, -15.9, 0.1], "t": [15.9, -0.1, 15.9], "m": "block", "n": "parentBlock"}))
    out.append(("L", {"f": [0.1, 16.1, 0.1], "t": [15.9, 31.9, 15.9], "m": "block", "n": "childBlock"}))
    return out


def clipping(art, mats, kind="std"):
    """{pair: (count, worst px)} of boxes of different bodies sunk into each other past 0.1 px (the preview's checkRig).
    Past 90° the next block itself runs into the previous one (a 1x1 joint's geometry, R3h's wide joint): the previous block
    is not counted there, as in the preview."""
    hits = {}
    ps = parts(art, kind)
    RIGID.clear()
    RIGID.update(rigid_for(art, kind))
    for key, bodies in mats.items():
        boxes = [(b, e, obb(e, bodies[b])) for b, e in ps if b in bodies and not (abs(key[0]) > 90 and e["n"] == "parentBlock")]
        for i in range(len(boxes)):
            for j in range(i + 1, len(boxes)):
                bi, ei, A = boxes[i]
                bj, ej, B = boxes[j]
                if RIGID.get(bi, bi) == RIGID.get(bj, bj) or frozenset((ei["n"], ej["n"])) in ALLOW:
                    continue
                if math.dist(A[0], B[0]) > 2.5:
                    continue
                d = depth(A, B)
                if d > EPS:
                    k2 = " x ".join(sorted((ei["n"], ej["n"])))
                    n, w = hits.get(k2, (0, 0.0))
                    hits[k2] = (n + 1, max(w, d * 16))
    return hits


PLANE_EPS, AREA_MIN, COVER_EPS = 2e-3 / 16, 1e-3 / 256, 0.02 / 16


def inside(q, b):
    d = [q[k] - b[0][k] for k in range(3)]
    return all(abs(dot(d, b[1][k])) < b[2][k] - 1e-7 for k in range(3))


def clip(poly, nx, ny, lim):
    out = []
    for i in range(len(poly)):
        a, b = poly[i], poly[(i + 1) % len(poly)]
        da, db = nx * a[0] + ny * a[1] - lim, nx * b[0] + ny * b[1] - lim
        if da <= 0:
            out.append(a)
        if (da < 0) != (db < 0):
            t = da / (da - db)
            out.append([a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1])])
    return out


def zfight(art, bodies, kind="std"):
    """Faces of different boxes in one plane, facing one way, overlapping and not hidden (the preview's zfight)."""
    boxes = [(e, obb(e, bodies[b])) for b, e in parts(art, kind) if b in bodies]
    faces = []
    for bi, (e, b) in enumerate(boxes):
        for k in range(3):
            for sgn in (1, -1):
                u, v = (k + 1) % 3, (k + 2) % 3
                n = [b[1][k][q] * sgn for q in range(3)]
                p = [b[0][q] + b[1][k][q] * sgn * b[2][k] for q in range(3)]
                faces.append((bi, e, b, n, p, dot(n, p), b[1][u], b[1][v], b[2][u], b[2][v]))
    hits = {}
    for i in range(len(faces)):
        Ai, Ae, Ab, An, Ap, Ad, AU, AV, Ahu, Ahv = faces[i]
        for j in range(i + 1, len(faces)):
            Bi, Be, Bb, Bn, Bp, Bd, BU, BV, Bhu, Bhv = faces[j]
            if Ai == Bi or dot(An, Bn) < 1 - 1e-6 or abs(Ad - Bd) > PLANE_EPS:
                continue
            if math.dist(Ap, Bp) > Ahu + Ahv + Bhu + Bhv:
                continue
            poly = []
            for su, sv in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
                c = [Bp[q] + BU[q] * su * Bhu + BV[q] * sv * Bhv - Ap[q] for q in range(3)]
                poly.append([dot(c, AU), dot(c, AV)])
            for nx, ny, lim in ((1, 0, Ahu), (-1, 0, Ahu), (0, 1, Ahv), (0, -1, Ahv)):
                poly = clip(poly, nx, ny, lim)
                if not poly:
                    break
            if len(poly) < 3:
                continue
            area = sum(poly[q][0] * poly[(q + 1) % len(poly)][1] - poly[(q + 1) % len(poly)][0] * poly[q][1] for q in range(len(poly)))
            if abs(area) / 2 < AREA_MIN:
                continue
            cx, cy = sum(p[0] for p in poly) / len(poly), sum(p[1] for p in poly) / len(poly)
            samples = [(cx, cy)] + [(cx + (x - cx) * 0.8, cy + (y - cy) * 0.8) for x, y in poly]
            shown = False
            for x, y in samples:
                q = [Ap[r] + AU[r] * x + AV[r] * y + An[r] * COVER_EPS for r in range(3)]
                if not any(o is not Ab and o is not Bb and inside(q, o) for _, o in boxes):
                    shown = True
                    break
            if shown:
                k2 = " / ".join(sorted((Ae["n"], Be["n"])))
                hits[k2] = hits.get(k2, 0) + 1
    return hits


def cell_harness(art):
    """Java source: the std hinge's boxes (from hinge_art.json), at rest, shared among the cells of every size."""
    k = art["kinds"]["std"]
    def box(e):
        r = e.get("r")
        arr = lambda v: "new double[] {" + ", ".join(repr(float(x)) for x in v) + "}"
        return (f'new LimbHingeBox({arr(e["f"])}, {arr(e["t"])}, \'{r["axis"] if r else "0"}\', {float(r["a"]) if r else 0.0!r}, '
                f'{arr(r["o"] if r else [8, 8, 8])}, "{e["m"]}", {"true" if e.get("flat") else "false"}, "{e.get("n", "")}")')
    bodies = []
    for _, key in BODY_KEYS:
        els = k[key[0]][key[1]] if isinstance(key, tuple) else k.get(key, [])
        bodies.append("java.util.List.of(" + ", ".join(box(e) for e in els) + ")")
    c = k["cfg"]
    ya = k.get("yawCyl", [])
    arr = lambda v: "new double[] {" + ", ".join(repr(float(x)) for x in v) + "}"
    a = "new double[][] {" + ", ".join(arr(x["A"]) for x in ya) + "}"
    b = "new double[][] {" + ", ".join(arr(x["B"]) for x in ya) + "}"
    lines = "\n".join(f"  java.util.List<LimbHingeBox> b{i} = {src};" for i, src in enumerate(bodies))
    return f"""
package com.yourname.radaraddon.limb.art;
public final class LimbCellHarness {{
 static double area(LimbHingeQuad q) {{
  double[] p = q.pos; double[] u = {{p[9] - p[0], p[10] - p[1], p[11] - p[2]}}, v = {{p[3] - p[0], p[4] - p[1], p[5] - p[2]}};
  double x = u[1] * v[2] - u[2] * v[1], y = u[2] * v[0] - u[0] * v[2], z = u[0] * v[1] - u[1] * v[0];
  return Math.sqrt(x * x + y * y + z * z);
 }}
 public static void main(String[] args) {{
{lines}
  java.util.List<java.util.List<LimbHingeQuad>> bodies = new java.util.ArrayList<>();
  for (java.util.List<LimbHingeBox> l : java.util.List.of({", ".join(f"b{i}" for i in range(len(bodies)))})) bodies.add(LimbHingeMesh.quads(l));
  LimbHingePose h = new LimbHingePose({arr(c["F"])}, {float(c["rM"])!r}, {float(c["phi0"])!r}, {float(c["rod"])!r}, {a}, {b}, {float(k.get("yawRodLen", 0))!r}, {"true" if c.get("flip") else "false"});
  java.util.List<LimbHingeQuad> rest = LimbHingeMesh.restModel(bodies, h.bodies(0, 0));
  double restArea = 0; for (LimbHingeQuad q : rest) restArea += area(q);
  System.out.println("R " + rest.size() + " " + restArea);
  for (int n : new int[] {{1, 2, 3, 5}}) {{
   double total = 0; int count = 0;
   for (int c = 0; c < n * n * n; c++) {{
    double lo = 1e9, hi = -1e9;
    for (LimbHingeQuad q : LimbHingeMesh.cellQuads(rest, n, c)) {{
     total += area(q); count++;
     for (double v : q.pos) {{ lo = Math.min(lo, v); hi = Math.max(hi, v); }}
    }}
    System.out.println("C " + n + " " + c + " " + lo + " " + hi);
   }}
   System.out.println("T " + n + " " + count + " " + total);
  }}
 }}
}}
"""


def run_cells(javac, java, art):
    with tempfile.TemporaryDirectory(prefix="radar-limb-cell-") as d:
        files = []
        for rel in ("LimbHingePose", "LimbHingeMesh", "LimbHingeBox", "LimbHingeQuad"):
            p = Path(d, "src", f"limb/art/{rel}.java")
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text((J / f"limb/art/{rel}.java").read_text(encoding="utf-8"), encoding="utf-8")
            files.append(str(p))
        p = Path(d, "src", "limb/art/LimbCellHarness.java")
        p.write_text(cell_harness(art), encoding="utf-8")
        files.append(str(p))
        out = Path(d, "out")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-nowarn", "-d", str(out), *files], capture_output=True, text=True)
        if r.returncode:
            return None, r.stdout + r.stderr
        r = subprocess.run([java, "-cp", str(out), "com.yourname.radaraddon.limb.art.LimbCellHarness"], capture_output=True, text=True)
        return (r.stdout, "") if r.returncode == 0 else (None, r.stdout + r.stderr)


MUTANTS = [
    ("m[F] = rotZ(yw);", "m[F] = rotZ(-yw);", "yaw the wrong way"),
    ("double phi = Math.toRadians(phi0) + (flip ? -th : th);", "double phi = Math.toRadians(phi0) + (flip ? th : -th);", "crank pin the wrong way"),
    ("m[LEVER] = mul(flip ? m[F] : m[L], rotX(Math.toRadians(phi0)));", "m[LEVER] = mul(flip ? m[L] : m[F], rotX(Math.toRadians(phi0)));", "crank on the wrong body"),
    ("double[] ride = flip ? m[L] : m[F];", "double[] ride = flip ? m[F] : m[L];", "cylinders riding the wrong body"),
    ("double[] rodM = mul(translate(addScaled(mp, d, -rod)), rotQ(q));", "double[] rodM = mul(translate(mp), rotQ(q));", "rod not set back by its length"),
    ("w = r;", "w = -r;", "short arc reversed"),
]


def main():
    jdk = None
    if "--jdk" in sys.argv:
        jdk = sys.argv[sys.argv.index("--jdk") + 1]
    jdk = jdk or os.environ.get("JAVA_HOME")
    javac = str(Path(jdk) / "bin" / "javac") if jdk else shutil.which("javac")
    if not javac or not Path(javac).exists():
        javac = shutil.which("javac")
    java = str(Path(javac).with_name("java"))

    check(ART.exists(), f"{ART.relative_to(ROOT)} present")
    art = json.loads(ART.read_text(encoding="utf-8"))
    node = shutil.which("node")
    if node:
        r = subprocess.run([node, str(ROOT / "tools/ai/limb/hinge_art_export.mjs")], capture_output=True, text=True)
        check(r.returncode == 0 and json.loads(r.stdout) == art, "hinge_art.json is the preview's part data (node tools/ai/limb/hinge_art_export.mjs)")
    else:
        print("note: node not found - hinge_art.json not compared with the preview (run where node is)")
    fixture = json.loads(FIX.read_text(encoding="utf-8"))["kinds"]["std"]["poses"]
    poses = [(float(p["pitch"]), float(p["yaw"])) for p in fixture]
    src = (J / POSE).read_text(encoding="utf-8")
    check(not re.search(r"^import\s", src, flags=re.M), "LimbHingePose imports nothing (pure)")
    out, err = run(javac, java, src, art, poses)
    check(out is not None, "pose harness compiles and runs" + ("" if out else "\n" + err[-2000:]))
    if out is None:
        print(f"limb art: {PASS}/{PASS + FAIL} checks passed")
        return 1
    M, C = parse(out)
    worst, where = compare(M, fixture)
    check(worst < 1e-6, f"LimbHingePose = the preview's hingeRig()/pose() on three.js: every body at {len(fixture)} poses (worst {worst:.2e} {where})")
    check(max(C.values()) < 1e-9, "inChild: the bodies relative to the link, carried back by the link, are the root ones")
    for old, new, what in MUTANTS:
        if old not in src:
            check(False, f"mutant anchor missing ({what})")
            continue
        mo, _ = run(javac, java, src.replace(old, new, 1), art, poses)
        caught = mo is None or compare(parse(mo)[0], fixture)[0] > 1e-6
        check(caught, f"mutant caught: {what}")
    # the block model at rest stays inside what Minecraft allows a model (-16..32 px)
    rest = M[(0.0, 0.0)][1]
    lo, hi = 1e9, -1e9
    for b_, e in parts(art):
        if e["m"] == "block":
            continue
        c, ax, h = obb(e, rest[b_])
        for sx in (-1, 1):
            for sy in (-1, 1):
                for sz in (-1, 1):
                    p = [c[k] + ax[0][k] * sx * h[0] + ax[1][k] * sy * h[1] + ax[2][k] * sz * h[2] for k in range(3)]
                    lo, hi = min(lo, *p), max(hi, *p)
    check(lo * 16 + 8 >= -16 - 1e-6 and hi * 16 + 8 <= 32 + 1e-6, f"the block model at rest stays inside -16..32 px ({lo * 16 + 8:.2f}..{hi * 16 + 8:.2f})")
    # clipping between bodies over the joint's range (pitch -90..90 every 15, yaw -20 / 0 / 20) and flicker at the ends
    sweep = [(float(p), float(y)) for p in range(-90, 91, 15) for y in (-20, 0, 20)]
    so, err = run(javac, java, src, art, sweep)
    check(so is not None, "sweep harness runs" + ("" if so else ": " + err[-500:]))
    if so:
        SM = parse(so)[0]
        mats = {k: v[1] for k, v in SM.items()}
        hits = clipping(art, mats)
        check(not hits, f"no clipping between bodies at {len(mats)} poses (the preview's checkRig, on the game's matrices)"
              + ("" if not hits else ": " + "; ".join(f"{k} {n}x {w:.2f}px" for k, (n, w) in sorted(hits.items())[:6])))
        zh = {}
        for key in ((-90.0, 0.0), (0.0, 0.0), (90.0, 20.0)):
            for k2, n in zfight(art, mats[key]).items():
                zh[f"{k2} ({key[0]:.0f}/{key[1]:.0f})"] = n
        check(not zh, "no flicker (coplanar overlapping faces of different boxes) at the limits and at rest (the preview's zfight)"
              + ("" if not zh else ": " + "; ".join(list(zh)[:6])))
    # every size: each cell's model near its own block (inside -16..32 px), together exactly the scaled whole (user 11-17
    # 「开始做2x2 3x3 5x5」)
    co, err = run_cells(javac, java, art)
    check(co is not None, "cell harness compiles and runs" + ("" if co else ": " + err[-800:]))
    if co:
        rest_area, bad, totals = 0.0, [], {}
        for line in co.splitlines():
            f = line.split()
            if f[0] == "R":
                rest_area = float(f[2])
            elif f[0] == "C":
                n_, c_, lo_, hi_ = int(f[1]), int(f[2]), float(f[3]), float(f[4])
                # 1x1: Minecraft's model range; bigger: the design scaled n times reaches past the cube (the brackets behind
                # the pin 1.3 n blocks) - each cell's share within 8 blocks of its block (Sodium / Embeddium's section range)
                lim = (-16, 32) if n_ == 1 else (-8 * 16, 9 * 16)
                if lo_ < 1e8 and (lo_ * 16 < lim[0] - 1e-6 or hi_ * 16 > lim[1] + 1e-6):
                    bad.append(f"{n_}x{n_} cell {c_}: {lo_ * 16:.1f}..{hi_ * 16:.1f} px")
            elif f[0] == "T":
                totals[int(f[1])] = float(f[3])
        check(not bad, "each cell's model: 1x1 inside -16..32 px, bigger within 8 blocks of its block" + ("" if not bad else ": " + "; ".join(bad[:4])))
        off = {n_: t / (rest_area * n_ * n_) for n_, t in totals.items()}
        check(len(off) == 4 and all(abs(v - 1) < 1e-9 for v in off.values()),
              f"every hinge size: the cells' shares add up to exactly the whole, scaled (area ratio {off})")
    # R3h's wide-angle joint (1x1, one way: pitch -130..0 placed down; user 11-18): the same checks over its range
    wfix = json.loads(FIX.read_text(encoding="utf-8"))["kinds"].get("wide", {}).get("poses", [])
    check(bool(wfix) and "wide" in art["kinds"], "the wide-angle joint's look and its reference poses are there")
    if wfix and "wide" in art["kinds"]:
        wo, err = run(javac, java, src, art, [(float(p["pitch"]), float(p["yaw"])) for p in wfix], "wide")
        check(wo is not None, "wide pose harness runs" + ("" if wo else ": " + err[-500:]))
        if wo:
            WM = parse(wo)[0]
            WU = parse.U
            worst, where = compare(WM, wfix)
            check(worst < 1e-6, f"wide: LimbHingePose = the preview's hingeRig()/pose() at {len(wfix)} poses (worst {worst:.2e} {where})")
            check(WU and max(WU.values()) < 1e-9, "wide placed up (turned over about the leg, negated angles): the same joint frame (LimbHingePose#turnedOver)")
            anchor = "double[] r = {-1, 0, 0, 0, 0, 1, 0, 0, 0, 0, -1, 0, 0, 0, 0, 1};"
            mo, _ = run(javac, java, src.replace(anchor, "double[] r = {-1, 0, 0, 0, 0, -1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};", 1), art,
                        [(float(p["pitch"]), float(p["yaw"])) for p in wfix], "wide") if anchor in src else (None, "")
            check(anchor in src and (mo is None or max(parse(mo) and parse.U.values() or [1.0]) > 1e-6),
                  "mutant caught: turned over about the wrong axis (z instead of the leg)")
            lo, hi = 1e9, -1e9
            for b_, e in parts(art, "wide"):
                if e["m"] == "block" or b_ not in WM[(0.0, 0.0)][1]:
                    continue
                c, ax, h = obb(e, WM[(0.0, 0.0)][1][b_])
                for sx in (-1, 1):
                    for sy in (-1, 1):
                        for sz in (-1, 1):
                            p = [c[k] + ax[0][k] * sx * h[0] + ax[1][k] * sy * h[1] + ax[2][k] * sz * h[2] for k in range(3)]
                            for q in (p, [-p[0], p[1], -p[2]]):   # down, and up (turned over about the leg)
                                lo, hi = min(lo, *q), max(hi, *q)
            check(lo * 16 + 8 >= -16 - 1e-6 and hi * 16 + 8 <= 32 + 1e-6, f"wide (down and up): the block model at rest inside -16..32 px ({lo * 16 + 8:.2f}..{hi * 16 + 8:.2f})")
        wsweep = [(float(p), float(y)) for p in range(-130, 1, 10) for y in (-20, 0, 20)]
        wso, err = run(javac, java, src, art, wsweep, "wide")
        check(wso is not None, "wide sweep harness runs" + ("" if wso else ": " + err[-500:]))
        if wso:
            wmats = {k: v[1] for k, v in parse(wso)[0].items()}
            hits = clipping(art, wmats, "wide")
            check(not hits, f"wide: no clipping between bodies at {len(wmats)} poses, -130..0 (past 90° the next block running into the previous one not counted, as in the preview)"
                  + ("" if not hits else ": " + "; ".join(f"{k} {n}x {w:.2f}px" for k, (n, w) in sorted(hits.items())[:6])))
            zh = {}
            for key in ((-130.0, 0.0), (0.0, 0.0), (0.0, 20.0)):
                for k2, n in zfight(art, wmats[key], "wide").items():
                    if not (abs(key[0]) > 90 and k2 == "childBlock / parentBlock"):
                        zh[f"{k2} ({key[0]:.0f}/{key[1]:.0f})"] = n
            check(not zh, "wide: no flicker at the limits and at rest" + ("" if not zh else ": " + "; ".join(list(zh)[:6])))
    for n_, bid in ((1, "limb_joint"), (2, "limb_joint_2"), (3, "limb_joint_3"), (5, "limb_joint_5")):
        ok_ = True
        for c_ in range(n_ ** 3):
            mm = json.loads((RES / f"assets/radaraddon/models/block/{bid if n_ == 1 else bid + '/c' + str(c_)}.json").read_text(encoding="utf-8"))
            ok_ &= mm.get("loader") == "radaraddon:limb_hinge" and mm.get("size", 1) == n_ and mm.get("cell", 0) == c_
        check(ok_, f"{bid}: every cell's model is the approved look's share (loader, size {n_}, its cell)")
    # textures, models, wiring
    tex = subprocess.run([sys.executable, str(ROOT / "tools/ai/limb/hinge_textures.py"), "--check"], capture_output=True, text=True)
    check(tex.returncode == 0, "hinge textures are what tools/ai/limb/hinge_textures.py writes")
    jm = json.loads((RES / "assets/radaraddon/models/block/limb_joint.json").read_text(encoding="utf-8"))
    check(jm.get("loader") == "radaraddon:limb_hinge" and jm.get("kind") == "std", "limb_joint's block model is the approved look (radaraddon:limb_hinge, std)")
    # R3h (user 11-18): the wide-angle joint is a 1x1 block bending one way - the approved style's 1x1 look (kind wide); placed
    # to bend up, the same turned over about the leg
    wm = json.loads((RES / "assets/radaraddon/models/block/limb_joint_wide.json").read_text(encoding="utf-8"))
    wu = json.loads((RES / "assets/radaraddon/models/block/limb_joint_wide_up.json").read_text(encoding="utf-8"))
    ws = json.loads((RES / "assets/radaraddon/blockstates/limb_joint_wide.json").read_text(encoding="utf-8"))["variants"]
    check(wm.get("loader") == "radaraddon:limb_hinge" and wm.get("kind") == "wide" and wm.get("bend", "down") == "down"
          and wu.get("loader") == "radaraddon:limb_hinge" and wu.get("kind") == "wide" and wu.get("bend") == "up"
          and len(ws) == 8 and all(v["model"].endswith("limb_joint_wide" + ("_up" if k.startswith("bend=up") else "")) for k, v in ws.items()),
          "the wide-angle joint: its own look (loader, kind wide), bend=up its turned-over model, every bend x facing variant")
    # the leg's base (user 11-18 「这个像机械动力的方块的方块还没美化吧」): a fixed block in the same style, inside its own cell,
    # turned as the hinges (south-authored)
    base = art.get("fixed", {}).get("base", [])
    I4 = [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]
    lo, hi = 1e9, -1e9
    for e in base:
        c, ax, h = obb(e, I4)
        for sx in (-1, 1):
            for sy in (-1, 1):
                for sz in (-1, 1):
                    p_ = [c[k] + ax[0][k] * sx * h[0] + ax[1][k] * sy * h[1] + ax[2][k] * sz * h[2] for k in range(3)]
                    lo, hi = min(lo, *p_), max(hi, *p_)
    check(bool(base) and lo * 16 + 8 >= -1e-6 and hi * 16 + 8 <= 16 + 1e-6, f"the leg's base: its boxes inside its own cell ({lo * 16 + 8:.2f}..{hi * 16 + 8:.2f} px)")
    bm = json.loads((RES / "assets/radaraddon/models/block/limb_base.json").read_text(encoding="utf-8"))
    bv = json.loads((RES / "assets/radaraddon/blockstates/limb_base.json").read_text(encoding="utf-8"))["variants"]
    fy = {"south": 0, "west": 90, "north": 180, "east": 270}
    check(bm.get("loader") == "radaraddon:limb_hinge" and bm.get("kind") == "base" and "create:" not in json.dumps(bm)
          and all(bv[f"facing={f}"].get("y", 0) == y and bv[f"facing={f}"]["model"] == "radaraddon:block/limb_base" for f, y in fy.items()),
          "the leg's base model: the style's own (loader, kind base, no Create textures), turned per facing as the hinges")
    rd = lambda rel: (J / rel).read_text(encoding="utf-8")
    loader, model, render, cpr = rd("limb/art/LimbHingeLoader.java"), rd("limb/art/LimbHingeModel.java"), rd("limb/art/LimbHingeRender.java"), rd("client/CranePartRenderer.java")
    check('event.register("limb_hinge", new LimbHingeLoader())' in loader and "Dist.CLIENT" in loader and "Bus.MOD" in loader,
          "loader registered on the client's mod bus")
    check("data.derive().with(IN_CONTRAPTION, true)" in model and "VirtualRenderWorld" in model and "Boolean.TRUE.equals(data.get(IN_CONTRAPTION))" in model,
          "inside a contraption the block model draws nothing (the hinge is drawn per joint angle)")
    check("double pitch = servo.value(2 * j, pt), yaw = servo.value(2 * j + 1, pt);" in render
          and "up(hinge) ? LimbHingePose.turnedOver(art.pose.inChild(-pitch, -yaw)) : art.pose.inChild(pitch, yaw)" in render
          and 'LimbHingeArt.get(hb.wide() ? "wide" : "std")' in render and "parts.get(0) != part" in render
          and "partFrame(p, pt, origin, pivot(p))" in render and "scale(n)" in render,
          "assembled: each hinge (any size, about its cube's centre; the wide joint either way up) drawn from its joint's interpolated angles, by the leg's first part")
    check("LimbHingeRender.render(entity, partialTicks, ms, buffers, overlay);   // LIMB-4" in cpr and "LimbHingeRender.cullBox(entity);   // LIMB-4" in cpr,
          "CranePartRenderer: the hinge drawing and the first part's cull box (LIMB-4 hooks)")
    for f in sorted((J / "limb/art").glob("*.java")):
        body = re.sub(r"//[^\n]*|/\*.*?\*/|\"(?:\\.|[^\"\n])*\"", "", f.read_text(encoding="utf-8"), flags=re.S)
        types = re.findall(r"\b(class|interface|record|enum)\s+\w+", body)
        check(len(types) == 1 and not re.search(r"new\s+\w+(<[^>]*>)?\s*\([^;{()]*\)\s*\{", body), f"{f.name}: one top-level type")
    for t in ("LimbHingePose", "LimbHingeMesh", "LimbHingeBox", "LimbHingeQuad"):
        check(not re.search(r"^import\s+net\.", rd(f"limb/art/{t}.java"), flags=re.M), f"{t} is pure (no game classes)")
    print(f"limb art: {PASS}/{PASS + FAIL} checks passed")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
