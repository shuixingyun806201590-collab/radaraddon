"""AIRC-1 physical air chambers, pure core (PL-019): classification into exterior / units / openings, the box-clip kernel, hydrostatics,
equilibrium and stability.

Layers, all on the real production classes of src/main/java/com/yourname/radaraddon/airc (no Minecraft types, compiled alone):
  1. tools/ai/airc/AircCoreChecks.java: the clip kernel against an independent column integral and a 60-digit closed form; the
     classifier against a naive re-implementation of the card's rule and brute-force invariants; hydrostatics against the wedge
     formulas; equilibrium, GM, the free-surface correction and the angle of loll against closed forms.
     tools/ai/airc/AircFlowChecks.java (AIRC-2a, run from the same main): the flooding network against closed forms (an orifice,
     Boyle's law, a chain of full rooms), the leak from an upper cabin into a lower one, and real segmented hulls with holes.
  2. Mutations of the production source: each must make the checks fail.
  3. --bench: tools/ai/airc/AircBench.java, the budgets of the card.

Run: python tools/ai/test_airc_core.py [--bench] [--no-mutations] [--only <part of a mutation's name>]
"""
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/airc"
TESTS = ROOT / "tools/ai/airc"
PASS = FAIL = 0


def check(ok, what):
    global PASS, FAIL
    if ok:
        PASS += 1
        print("PASS", what)
    else:
        FAIL += 1
        print("FAIL", what)


def tools():
    home = os.environ.get("JAVA_HOME")
    for cand in ([Path(home) / "bin"] if home else []) + [Path(p).parent for p in filter(None, [shutil.which("javac")])]:
        for exe in ("javac", "javac.exe"):
            if (cand / exe).exists():
                return str(cand / exe), str(cand / exe.replace("javac", "java"))
    return None, None


def build(javac, out, sources, main):
    """Compile the (possibly mutated) production sources with one test main; returns the compiler's stderr or ''."""
    files = [str(p) for p in sources] + [str(TESTS / "AircTestShips.java"), str(TESTS / "AircPoolChecks.java"), str(TESTS / "AircFlowChecks.java"), str(TESTS / "AircCoreChecks.java")]
    if main != "AircCoreChecks":
        files.append(str(TESTS / (main + ".java")))
    r = subprocess.run([javac, "-nowarn", "-encoding", "UTF-8", "--release", "17", "-d", str(out)] + files, capture_output=True, text=True)
    return "" if r.returncode == 0 else (r.stdout + r.stderr)


def run(java, out, main, timeout=900):
    r = subprocess.run([java, "-Xss16m", "-cp", str(out), main], capture_output=True, text=True, timeout=timeout)
    return r.returncode, r.stdout + r.stderr


# (name, file, old, new): each mutation breaks one rule of the card; the checks must notice
MUTATIONS = [
    ("the lift cuts every pool's water out again although it is given it", "AircLift.java",
     "else if (each != null && level != null && 4 * q + 3 < each.length) {", "else if (each == null && q < 0) {"),
    ("the weighing hands on a pool's water unscaled", "AircHydro.java",
     "each[4 * q + 1] = k * px;", "each[4 * q + 1] = px + 1;"),
    ("the lift is reckoned anew at every call", "AircLift.java",
     "&& Math.abs(total - lastTotal) <= WATER * allRoom) return false;", "&& Math.abs(total - lastTotal) < 0) return false;"),
    ("the lift's last reckoning stands for ever while nothing moves", "AircLift.java",
     "t == lastTopology && ++age < MOST_CALLS &&", "t == lastTopology &&"),
    ("the lift solves the levels although it is given them", "AircLift.java",
     "if (level != null && q < level.length) eta = AircHydro.poolBottom(t, q, p) + level[q];", "if (level == null) eta = 0;"),
    ("the lift forgets the pool's own water", "AircLift.java",
     "double v = sea[AircClip.VOL] - own[AircClip.VOL];", "double v = sea[AircClip.VOL];"),
    ("a dry pool wholly under the sea is taken by its box alone, cut or not", "AircLift.java",
     "+ uz * (uz >= 0 ? bx[o + 5] : bx[o + 2]) <= plane;", "+ uz * (uz >= 0 ? bx[o + 5] : bx[o + 2]) <= plane + 1.0e9;"),
    ("a wet pool wholly under the sea brings no moments of its own", "AircLift.java",
     "sea[AircClip.MX] = fm[3 * q];", "sea[AircClip.MX] = 0;"),
    ("a pool taken whole brings its volume but not its moments", "AircLift.java",
     "mx += fm[3 * q];", "mx += 0;"),
    ("inclusion-exclusion sign", "AircClip.java",
     "double sign = (Integer.bitCount(mask) & 1) != 0 ? -1 : 1;", "double sign = 1;"),
    ("no nearly-level path (the closed form divides by a zero slope)", "AircClip.java",
     "double thr = DEGENERATE * span;", "double thr = 0;"),
    ("the upward flood may also go down", "AircSegmenter.java",
     "if (bit == UP) {\n\t\t\t\tif (y < ny - 1) visit(i + layer, bit);\n\t\t\t} else if (y > 0) {\n\t\t\t\tvisit(i - layer, bit);\n\t\t\t}",
     "if (y < ny - 1 && bit == UP) visit(i + layer, bit);\n\t\t\tif (y > 0) visit(i - layer, bit);"),
    ("the exterior is not grown back by the probe's radius", "AircSegmenter.java",
     "boolean c = (flag[i] & T2) != 0 || (lo && (flag[i - layer] & T2) != 0) || (hi && (flag[i + layer] & T2) != 0);\n\t\t\t\t// a probe position",
     "boolean c = (flag[i] & (UP | DOWN)) == (UP | DOWN);\n\t\t\t\t// a probe position"),
    ("the downward flood may also go up", "AircSegmenter.java",
     "if (bit == UP) {\n\t\t\t\tif (y < ny - 1) visit(i + layer, bit);\n\t\t\t} else if (y > 0) {\n\t\t\t\tvisit(i - layer, bit);\n\t\t\t}",
     "if (y < ny - 1) visit(i + layer, bit);\n\t\t\tif (y > 0 && bit == DOWN) visit(i - layer, bit);"),
    ("exterior = reached by either flood instead of both", "AircSegmenter.java",
     "if (round == 0) c = (flag[i] & both) == both || (i > base && (flag[i - 1] & both) == both) || (i < last && (flag[i + 1] & both) == both);",
     "if (round == 0) c = (flag[i] & both) != 0 || (i > base && (flag[i - 1] & both) != 0) || (i < last && (flag[i + 1] & both) != 0);"),
    ("the probe is 3 cells instead of 5 (one erosion round)", "AircSegmenter.java",
     "if (++round < PROBE_RADIUS) {\n\t\t\t\tphase = P_LINE_X;", "if (++round < 1) {\n\t\t\t\tphase = P_LINE_X;"),
    ("pockets given to the exterior whatever their open faces", "AircSegmenter.java",
     "if (tail - compStart <= NOOK_MAX && compFaces >= tail - compStart) {", "if (tail - compStart <= NOOK_MAX) {"),
    ("column cut: wedge moment with the wrong factor", "AircClip.java",
     "out[slotJ] = 0.5 * sj * v - aj * sj * sj * cross / (12 * am);", "out[slotJ] = 0.5 * sj * v - aj * sj * sj * cross / (6 * am);"),
    ("column cut: taken although the plane also crosses an end face", "AircClip.java",
     "if (d < hy && d > hx + hz) {", "if (d < hy + hx && d > hx + hz) {"),
    ("a mirrored axis keeps the unmirrored moment", "AircClip.java",
     "if (nz < 0) out[MZ] = sz * v - out[MZ];", ""),
    ("the nearly level axis ignores the plane's slope", "AircClip.java",
     "double dd = d - (actX ? 0 : ax * px) - (actY ? 0 : ay * py) - (actZ ? 0 : az * pz);", "double dd = d - 0.5 * ((actX ? 0 : ax * sx) + (actY ? 0 : ay * sy) + (actZ ? 0 : az * sz));"),
    ("no necks at all (every connected space one pool)", "AircSegmenter.java",
     "public static final int NECK_MAX = 64;", "public static final int NECK_MAX = 0;"),
    # --- the first cut (r5: by the faces between cells) ---
    # --- r6: the first cut by thickness, the settling ---
    ("the prisms are taken the thinnest first", "AircSegmenter.java",
     "for (int v = MAX_THICK; v >= 0; v--) {\n\t\t\t\tint count = valueStart[v];", "for (int v = 0; v <= MAX_THICK; v++) {\n\t\t\t\tint count = valueStart[v];"),
    ("a prism one cell thick founds a pool too", "AircSegmenter.java",
     "if (pv <= 1) sub = 3;", "if (pv <= 0) sub = 3;"),
    ("a thicker founder inside a prism is only looked for at the three probes", "AircSegmenter.java",
     "if (pieceWidth[g] > pv) {\n\t\t\t\t\t\t\t\tthicker = true;", "if (false) {\n\t\t\t\t\t\t\t\tthicker = true;"),
    ("a founder takes back every remainder cell (the cells under a hatch go with it to the room above)", "AircSegmenter.java",
     "private static final int TAKE_BACK = 3;", "private static final int TAKE_BACK = 1 << 20;"),
    ("a founder takes back no cell of a fatter box (a cabin whose corner a hole reached into is no box any more)", "AircSegmenter.java",
     "private static final int TAKE_BACK = 3;", "private static final int TAKE_BACK = 1;"),
    ("a founder counts as wide as its prism though it left cells of it out", "AircSegmenter.java",
     "if (whole) pieceWhole[pown] = 1;", "pieceWhole[pown] = 1;"),
    ("founders of one thickness that share cells stay two founders", "AircSegmenter.java",
     "pieceParent[g] = pown;\n\t\t\t\t\t\t\t\t\tpieceCells[pown] += pieceCells[g];", "pieceCells[pown] += pieceCells[g];"),
    ("the remainders of a thickness are settled before its founders", "AircSegmenter.java",
     "return 2 * (MAX_THICK - pieceWidth[piece]) + (piece > WIDTH_CAP ? 0 : 1);", "return 2 * (MAX_THICK - pieceWidth[piece]) + (piece > WIDTH_CAP ? 1 : 0);"),
    ("a remainder is given to the pool it touches least", "AircSegmenter.java",
     "else if (touch != bestTouch) better = touch > bestTouch;", "else if (touch != bestTouch) better = touch < bestTouch;"),
    ("a remainder is given to the pool that leaves the most openings that are no necks", "AircSegmenter.java",
     "else if (bad != bestBad) better = bad < bestBad;", "else if (bad != bestBad) better = bad > bestBad;"),
    ("the settling does not count what already lies between two pools", "AircSegmenter.java",
     "for (int e = 0; e < count; e++) if (sGroup[e] == gx) t += between(sNear[e], sNear[q]);", ""),
    ("pools with more between them than a neck may be are not reckoned as one by the settling", "AircSegmenter.java",
     "if (a != b) sDoom[Math.max(a, b)] = Math.min(a, b);", ""),
    ("of two pools equally touched the smaller is the better", "AircSegmenter.java",
     "if (rVol[x] != rVol[y]) return rVol[x] > rVol[y];", "if (rVol[x] != rVol[y]) return rVol[x] < rVol[y];"),
    ("a pool too narrow joins, of two equal openings, the pool numbered first, not the bigger", "AircSegmenter.java",
     "else if (x == best) better = false;\n\t\t\t\telse better = larger(x, best);", "else if (x == best) better = false;\n\t\t\t\telse better = x < best;"),
    ("a pool too narrow for an opening joins the pool across its smallest opening", "AircSegmenter.java",
     "else if (t != bestArea) better = t > bestArea;", "else if (t != bestArea) better = t < bestArea;"),
    # --- the second cut ---
    ("the second cut stops after 8 rounds (a chain of joins is left half done)", "AircSegmenter.java",
     "private static final int REFINE_ROUNDS = 64, OPENING_PARTS = 64;", "private static final int REFINE_ROUNDS = 8, OPENING_PARTS = 64;"),
    ("more than 16 rectangles between two pools are taken as one opening", "AircSegmenter.java",
     "private static final int REFINE_ROUNDS = 64, OPENING_PARTS = 64;", "private static final int REFINE_ROUNDS = 64, OPENING_PARTS = 16;"),
    ("any number of rectangles between two pools are paired (65 single cells stay 65 openings)", "AircSegmenter.java",
     "private static final int REFINE_ROUNDS = 64, OPENING_PARTS = 64;", "private static final int REFINE_ROUNDS = 64, OPENING_PARTS = 1 << 20;"),
    ("an opening over the cap is kept", "AircSegmenter.java",
     "if (t > NECK_MAX) {\n\t\t\t\ttooBig[tooBigN++] = i;\n\t\t\t\tcontinue;\n\t\t\t}", ""),
    ("a pool need only be as wide as its opening, not one and a half times", "AircSegmenter.java",
     "return 2 * rCert[r] >= 3 * t || 2 * rExact[r] >= 3 * t;", "return rCert[r] >= t || rExact[r] >= t;"),
    ("a pool's width is taken from its units alone (no exact search)", "AircSegmenter.java",
     "if (rExact[r] != -1 || 2 * rCert[r] >= 3 * t || 2 * widestPossible(r) < 3 * t) return;", "if (true) return;"),
    ("the exact width takes a square for a box however short the run of planes", "AircSegmenter.java",
     "int side = stackHeight[sp], face = side * Math.min(side, w - stackStart[sp]);", "int side = stackHeight[sp], face = side * side;"),
    ("all the portals between two pools are one opening (six doors make a hole of 12)", "AircSegmenter.java",
     "if (touching(p, portals.get(bet[parts[j]]))) gjoin(parts[i], parts[j]);", "gjoin(parts[i], parts[j]);"),
    ("the pieces of an opening are judged one by one", "AircSegmenter.java",
     "return positive >= 1;", "return false;"),
    ("a bitmap without its margin is taken as it is", "AircSegmenter.java",
     "if (x < nx && grid.solidAt(row + x)) throw new IllegalArgumentException(", "if (false) throw new IllegalArgumentException("),
    ("capsized judged by heel alone", "AircStability.java",
     "e.capsized = p.uy < CAPSIZED_UP;", "e.capsized = Math.abs(heel) > Math.toRadians(80);"),
    ("a box may grow from one room into the next", "AircSegmenter.java",
     "return cell[c] == UNASSIGNED && room[c] == r;", "return cell[c] == UNASSIGNED;"),
    ("trim torque taken about the ship's own axis (nothing when the hull lies on its side)", "AircStability.java",
     "r[2] = k * (arm[1] * sh + arm[2] * ch);", "r[2] = k * arm[2];"),
    ("righting arm without re-solving the height", "AircStability.java",
     "residual(heightFor(a, at.trim), a, at.trim, r);", "residual(at.height, a, at.trim, r);"),
    ("reserve ignores the water inside", "AircStability.java",
     "return density * (envelope - flooded) - mass;", "return density * envelope - mass;"),
    ("warm-start array read past its end", "AircHydro.java",
     "double guess = level == null || q >= level.length ? Double.NaN : level[q] + bottom;", "double guess = level == null ? Double.NaN : level[q] + bottom;"),
    ("water over capacity is not clamped", "AircHydro.java",
     "if (w >= full * (1 - 1.0e-12)) {", "if (w == full) {"),
    ("tree shortcut adds the wrong moment", "AircBvh.java",
     "mx += mom[o];", "mx += mom[o + 1];"),
    ("pool level solve without its bisection bracket", "AircHydro.java",
     "eta = next > lo && next < hi ? next : 0.5 * (lo + hi);\n\t\t}\n\t\treturn 0.5 * (lo + hi);", "eta = next;\n\t\t}\n\t\treturn 0.5 * (lo + hi);"),
    ("pool water weight solve without its bisection bracket", "AircHydro.java",
     "eta = next > lo && next < hi ? next : 0.5 * (lo + hi);\n\t\t\t}\n\t\t\tif (level != null && q < level.length) level[q] = eta - bottom;", "eta = next;\n\t\t\t}\n\t\t\tif (level != null && q < level.length) level[q] = eta - bottom;"),
    ("boxes of any size (a long step of the job)", "AircSegmenter.java",
     "public static final int MAX_RUN = 64, MAX_SLAB = 2048, MAX_BOX = 8192;", "public static final int MAX_RUN = 1 << 30, MAX_SLAB = 1 << 30, MAX_BOX = 1 << 30;"),
    ("box level solve without its bisection bracket", "AircClip.java",
     "d = nd > lo && nd < hi ? nd : 0.5 * (lo + hi);", "d = nd;"),
    ("water centroid frozen at the unit's centre (no free surface)", "AircHydro.java",
     "px += bv * b.x0 + s[AircClip.MX];\n\t\t\t\t\tpy += bv * b.y0 + s[AircClip.MY];\n\t\t\t\t\tpz += bv * b.z0 + s[AircClip.MZ];",
     "px += bv * 0.5 * (b.x0 + b.x1);\n\t\t\t\t\tpy += bv * 0.5 * (b.y0 + b.y1);\n\t\t\t\t\tpz += bv * 0.5 * (b.z0 + b.z1);"),
    ("unit boxes grow in y without checking the whole layer", "AircSegmenter.java",
     "for (int zz = z; zz < z1; zz++) {\n\t\t\t\t\tint row = x + nx * (zz + nz * y1);\n\t\t\t\t\tfor (int k = 0; k < x1 - x; k++) if (!free(row + k, r)) break grow;",
     "for (int zz = z; zz < z + 1; zz++) {\n\t\t\t\t\tint row = x + nx * (zz + nz * y1);\n\t\t\t\t\tfor (int k = 0; k < x1 - x; k++) if (!free(row + k, r)) break grow;"),
    ("shared openings listed from both units", "AircSegmenter.java",
     "if (!positive && other >= 0) other = none;", ""),
    ("pockets never given to the exterior", "AircSegmenter.java",
     "if (tail - compStart <= NOOK_MAX && compFaces >= tail - compStart) {", "if (false) {"),
    ("buoyancy tree skips nodes that start under water", "AircBvh.java",
     "if (lo >= 0) continue;\n\t\t\tdouble hi", "if (lo >= -1) continue;\n\t\t\tdouble hi"),
    ("heel sign of the pose", "AircPose.java",
     "uz = -ct * sh;", "uz = ct * sh;"),
    ("righting arm over the hull's mass only", "AircStability.java",
     "return -r[1] * mass / (mass + density * flooded);", "return -r[1];"),
    ("equilibrium accepts an unstable attitude", "AircStability.java",
     "if (small && restoring) {", "if (small) {"),
    # ---- AIRC-2a: the flooding network (tools/ai/airc/AircFlowChecks.java) ----
    ("2a: the drowned band takes the whole opening's area", "AircFlow.java",
     "k0 * shape.areaBetween(lo, m1) / Math.sqrt(", "k0 * shape.area / Math.sqrt("),
    ("2a: a full pool has no head over its top", "AircFlow.java",
     "z0[q] = mode[q] == FULL ? top[q] + (vol0[q] / cap[q] - 1.0) / par.slot : phase[q];", "z0[q] = phase[q];"),
    ("2a: a squeezed gas is left on its tangent", "AircFlow.java",
     "if (changed == 0 && sysGroups > 0) changed = refine(par, dt, lk, rep);", "if (changed == 0 && sysGroups < 0) changed = refine(par, dt, lk, rep);"),
    ("2a: trapped air does not seep away", "AircFlow.java",
     "lk = Double.isInfinite(par.airLeakSeconds) ? 0 : dt / par.airLeakSeconds;", "lk = 0;"),
    ("2a: an opening under the sea lets the air out", "AircFlow.java",
     "fHi[f] >= Math.max(phase[q], 0)", "fHi[f] >= phase[q]"),
    ("2a: the banded elimination leaves the gas columns out", "AircFlow.java",
     "for (int j = n1; j < m; j++) a[r * m + j] -= f * a[c * m + j];", ""),
    ("2a: trapped gas starts every step at one atmosphere", "AircFlow.java",
     "gP0[k] = (gN0[k] + gEps[k]) / (gVa0[k] + gEps[k]);", "gP0[k] = 1.0;"),
    ("2a: the jet's neutral height forgets the gas pressure", "AircFlow.java",
     "double neutral = wH - gP;", "double neutral = wH;"),
    ("2a: pieces of the level table flatter than the sliver are kept", "AircFlow.java",
     "int gone = j + 1 < cnt - 1 ? j + 1 : j;", "if (true) break;\n\t\t\tint gone = j + 1 < cnt - 1 ? j + 1 : j;"),
    ("2a: the line walk starts after eight solves, settled or not", "AircFlow.java",
     "if (changed == 0) unsettled = 0;\n\t\t\telse unsettled++;", "unsettled++;"),
    ("2a: the root sum drops the slope of the area", "AircPortalFlow.java",
     "sum += (2.0 / 3.0) * alpha * (pow15(x1) - pow15(x0)) - (2.0 / 5.0) * k * (pow25(x1) - pow25(x0));", "sum += (2.0 / 3.0) * alpha * (pow15(x1) - pow15(x0));"),
    ("2a: the level is solved to a loose tolerance", "AircFlow.java",
     "boolean done = Math.abs(next - eta) <= 1.0e-13;", "boolean done = Math.abs(next - eta) <= 1.0e-6;"),
    # ---- AIRC-4: the cut of a level plane through a box (what draws the water's surface) ----
    ("4: the cut polygon loses the ship's shift along x", "AircWaterline.java",
     "corner[3 * c] = m[0] * lx + m[1] * ly + m[2] * lz + m[3];", "corner[3 * c] = m[0] * lx + m[1] * ly + m[2] * lz;"),
    ("4: the cut polygon's corners are not put in order round it", "AircWaterline.java",
     "for (; j >= 0 && angle[j] > a; j--) {", "for (; j >= 0 && angle[j] > a + 9; j--) {"),
    ("2a: gas that comes into a full pool stays in it (it makes a pocket there and leaves it at once, step after step)", "AircFlow.java",
     "			thru[q] = r;", "			thru[q] = q;"),
    ("2b: a hull cut anew has its gas back at one atmosphere (a pocket under the sea floods a little more at every recut)", "AircCarry.java",
     "a[newPool[i]] += Math.max(from.air[oldPool[i]], 0) * share;", "a[newPool[i]] += (old.poolVolume[oldPool[i]] - from.volume(old, oldPool[i])) * share;"),
    ("2b: the water carried into a hull's new pools ignores how the grid moved", "AircCarry.java",
     "final int dx = neu.ox - old.ox, dy = neu.oy - old.oy, dz = neu.oz - old.oz;", "final int dx = 0, dy = neu.oy - old.oy, dz = neu.oz - old.oz;"),
]


def main():
    javac, java = tools()
    if not javac:
        print("SKIP no javac")
        return 2
    sources = sorted(SRC.glob("*.java"))
    check(len(sources) >= 11, "production sources present (%d files in airc/)" % len(sources))
    bad = [p.name for p in sources if any(t in p.read_text(encoding="utf-8") for t in ("net.minecraft", "net.minecraftforge", "org.valkyrienskies", "org.joml"))]
    check(not bad, "the core has no Minecraft / Forge / VS / JOML types %s" % bad)
    nested = [p.name for p in sources if any(l.startswith(("\t", " ")) and (" class " in l or " interface " in l or " enum " in l or " record " in l)
                                             and not l.strip().startswith(("*", "//")) for l in p.read_text(encoding="utf-8").splitlines())]
    check(not nested, "top-level classes only %s" % nested)
    statics = []
    for p in sources:
        for l in p.read_text(encoding="utf-8").splitlines():
            s = l.strip()
            if s.startswith(("private static", "static", "public static")) and "final" not in s and "(" not in s and s.endswith(";"):
                statics.append(p.name + ": " + s)
    check(not statics, "no static mutable state %s" % statics)

    with tempfile.TemporaryDirectory(prefix="airc_core_") as tmp:
        tmp = Path(tmp)
        out = tmp / "base"
        out.mkdir()
        err = build(javac, out, sources, "AircCoreChecks")
        check(not err, "production core + checks compile (javac --release 17)" + ("\n" + err[:2000] if err else ""))
        if err:
            return summary()
        code, text = run(java, out, "AircCoreChecks")
        for line in text.splitlines():
            if line.startswith(("PASS", "FAIL", "INFO", "AIRC_CORE")):
                print("  " + line)
            elif line.strip():
                print("  ! " + line)
        tail = [l for l in text.splitlines() if l.startswith("AIRC_CORE")]
        check(code == 0 and tail and tail[-1].endswith("fail=0"), "Java checks: %s" % (tail[-1] if tail else "no summary (exit %d)" % code))

        if "--no-mutations" not in sys.argv:
            only = sys.argv[sys.argv.index("--only") + 1] if "--only" in sys.argv else ""
            for name, file, old, new in MUTATIONS:
                if only not in name:
                    continue
                text = (SRC / file).read_text(encoding="utf-8")
                if text.count(old) != 1:
                    check(False, "mutation '%s': its source text occurs %d times in %s (must be once)" % (name, text.count(old), file))
                    continue
                mdir = tmp / "mut"
                msrc = tmp / "mutsrc"
                for d in (mdir, msrc):
                    shutil.rmtree(d, ignore_errors=True)
                    d.mkdir()
                files = []
                for p in sources:
                    q = msrc / p.name
                    q.write_text(text.replace(old, new) if p.name == file else p.read_text(encoding="utf-8"), encoding="utf-8")
                    files.append(q)
                err = build(javac, mdir, files, "AircCoreChecks")
                if err:
                    check(False, "mutation '%s' does not compile: %s" % (name, err[:300]))
                    continue
                try:
                    code, mtext = run(java, mdir, "AircCoreChecks", timeout=600)
                except subprocess.TimeoutExpired:
                    code, mtext = 1, "FAIL (timed out)"
                first = next((l for l in mtext.splitlines() if l.startswith("FAIL") or "Exception" in l), "")
                check(code != 0, "mutation caught: %s -> %s" % (name, first[:160] if first else "NOT CAUGHT"))

        if "--bench" in sys.argv:
            bdir = tmp / "bench"
            bdir.mkdir()
            err = build(javac, bdir, sources, "AircBench")
            check(not err, "benchmark compiles" + ("\n" + err[:2000] if err else ""))
            if not err:
                r = subprocess.run([java, "-Xss16m", "-Xmx2g", "-cp", str(bdir), "AircBench"], capture_output=True, text=True, timeout=1800)
                for line in (r.stdout + r.stderr).splitlines():
                    if line.strip() and "JAVA_TOOL_OPTIONS" not in line:
                        print("  " + line)
                check(r.returncode == 0, "benchmark budgets met (exit %d)" % r.returncode)
    return summary()


def summary():
    print("test_airc_core: %d passed, %d failed" % (PASS, FAIL))
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
