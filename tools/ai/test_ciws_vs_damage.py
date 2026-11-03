#!/usr/bin/env python3
"""CV-1 CIWS damage on VS ship targets (user 11-03: "近防炮失去对目标VS实体的伤害"). Offline, no Minecraft.

  S1 old hull search (real constants from CiwsVsTargeting.findHullBlock: 8 steps x 0.55 from the AABB point nearest the
     muzzle toward the centre of mass) against sparse airframes (fighter cross, biplane, helicopter with tail boom,
     frame-only drone) seen from many directions: how often it finds no block (= a counted hit that did nothing on a
     non-TAOV ship, e.g. a player's aircraft under an AI CIWS). New: the first voxel on muzzle -> centre (then -> aim).
  S2 TaovAllyIff.isAircraftType (real method text, javac): helicopters are aircraft (they were skipped by player CIWS
     unless "engage hostile VS" was on, and took the 0.2 % surface share instead of 1.2 %).
  W  wiring: both CIWS kinds pass the muzzle; ray first, walk fallback; a no-effect hit is logged; TAOV debit kept.
  M  mutants.

Run: python tools/ai/test_ciws_vs_damage.py            (must PASS)
     python tools/ai/test_ciws_vs_damage.py --rev REV  (pre-CV-1 tree: must FAIL)
"""
import math
import re
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = "src/main/java/com/yourname/radaraddon/"
FILES = {"t": "aps/CiwsVsTargeting.java", "iff": "compat/taov/TaovAllyIff.java",
         "ciws": "block/entity/CiwsBlockEntity.java", "ai": "block/entity/AiCiwsBlockEntity.java"}


def read(rev, rel):
    if rev is None:
        f = ROOT / J / rel
        return f.read_text(encoding="utf-8") if f.exists() else ""
    r = subprocess.run(["git", "show", f"{rev}:{J}{rel}"], cwd=ROOT, capture_output=True, text=True, encoding="utf-8")
    return r.stdout if r.returncode == 0 else ""


def airframes():
    """Voxel sets (local integer cells) and centre of mass."""
    out = {}
    s = set()
    for x in range(-6, 7): s.add((x, 0, 0))               # fuselage
    for z in range(-7, 8): s.add((1, 0, z))               # wing
    for z in range(-3, 4): s.add((-6, 0, z))              # tailplane
    s.add((-6, 1, 0)); s.add((-6, 2, 0))                  # fin
    out["fighter"] = s
    s = set()
    for x in range(-3, 4): s.add((x, 0, 0))
    for z in range(-8, 9): s.add((0, 1, z)); s.add((0, 4, z))   # two wings, struts gap
    s.add((0, 2, -8)); s.add((0, 3, -8)); s.add((0, 2, 8)); s.add((0, 3, 8))
    out["biplane"] = s
    s = set()
    for x in range(-2, 3):
        for y in range(0, 3):
            for z in range(-1, 2): s.add((x, y, z))           # cabin
    for x in range(-12, -2): s.add((x, 1, 0))                 # tail boom
    for z in range(-7, 8): s.add((0, 4, z))                   # rotor blade (one block thick)
    s.add((0, 3, 0))
    out["helicopter"] = s
    s = set()
    for a in range(-5, 6):
        s.add((a, 0, -5)); s.add((a, 0, 5)); s.add((-5, 0, a)); s.add((5, 0, a))   # square frame
        s.add((a, 0, a)); s.add((a, 0, -a))                                         # cross braces
    out["drone"] = s
    return out


def solid(vox, p):
    return (math.floor(p[0]), math.floor(p[1]), math.floor(p[2])) in vox


def com(vox):
    n = len(vox)
    return tuple(sum(c[i] + 0.5 for c in vox) / n for i in range(3))


def aabb(vox):
    lo = [min(c[i] for c in vox) for i in range(3)]
    hi = [max(c[i] for c in vox) + 1 for i in range(3)]
    return lo, hi


def old_walk(vox, muzzle, steps, step):
    lo, hi = aabb(vox)
    hit = [min(max(muzzle[i], lo[i]), hi[i]) for i in range(3)]   # closestOnAabb
    c = com(vox)
    d = [c[i] - hit[i] for i in range(3)]
    L = math.sqrt(sum(x * x for x in d))
    inward = [x / L for x in d] if L > 1e-2 else [0, 1, 0]
    for i in range(steps):
        p = [hit[k] + inward[k] * i * step for k in range(3)]
        if solid(vox, p):
            return True
    return solid(vox, hit)      # fallback BlockPos.containing(yard)


def ray_first(vox, a, b):
    d = [b[i] - a[i] for i in range(3)]
    L = math.sqrt(sum(x * x for x in d))
    n = int(L / 0.05) + 1
    for k in range(n + 1):
        p = [a[i] + d[i] * k / n for i in range(3)]
        if solid(vox, p):
            return True
    return False


def new_ray(vox, muzzle):
    lo, hi = aabb(vox)
    c = com(vox)
    reach = max(hi[i] - lo[i] for i in range(3)) + 4.0
    aim = [min(max(muzzle[i], lo[i]), hi[i]) for i in range(3)]
    for through in (c, aim, (c[0], c[1] + 1.5, c[2]), (c[0], c[1] - 1.5, c[2])):
        d = [through[i] - muzzle[i] for i in range(3)]
        L = math.sqrt(sum(x * x for x in d))
        if L < 1e-4:
            continue
        to = [through[i] + d[i] / L * reach for i in range(3)]
        if ray_first(vox, muzzle, to):
            return True
    return False


def sim(src):
    m = re.search(r"for \(int i = 0; i < (\d+); i\+\+\) \{\s*BlockPos p = BlockPos\.containing\(yard\.add\(inward\.scale\(i \* ([0-9.]+)\)\)\);", src["t"])
    if not m:
        return [(False, "S1 findHullBlock constants found")]
    steps, step = int(m.group(1)), float(m.group(2))
    uses_ray = "struckVoxel(level, ship, shipId, muzzle, worldHit)" in src["t"]
    res = []
    total_old = total_new = total = 0
    for name, vox in airframes().items():
        c = com(vox)
        miss_old = miss_new = n = 0
        for az in range(0, 360, 15):
            for el in (-60, -30, 0, 30, 60):
                r = 60.0
                mz = (c[0] + r * math.cos(math.radians(el)) * math.cos(math.radians(az)),
                      c[1] + r * math.sin(math.radians(el)),
                      c[2] + r * math.cos(math.radians(el)) * math.sin(math.radians(az)))
                n += 1
                o = old_walk(vox, mz, steps, step)
                w = (new_ray(vox, mz) or o) if uses_ray else o
                miss_old += not o
                miss_new += not w
        total_old += miss_old; total_new += miss_new; total += n
        res.append((miss_new <= n * 0.02, f"S1 {name}: no-block hits old {miss_old}/{n}, now {miss_new}/{n}"))
    res.append((total_old > total * 0.2, f"S1 old walk leaves {total_old}/{total} counted hits with no block (the bug)"))
    return res


def sim_iff(src):
    m = re.search(r"public static boolean isAircraftType\(String type\) \{.*?\n    \}", src["iff"], re.S)
    if not m:
        return [(False, "S2 isAircraftType present")]
    harness = "public class T {\n" + m.group(0) + """
  public static void main(String[] a) {
    String[] q = {"taov:helicopter", "taov:attack_helicopter", "taov:plane", "taov:seaplane", "taov:aircraft", "taov:ship", "taov:tank", ""};
    StringBuilder b = new StringBuilder();
    for (String s : q) b.append(s).append('=').append(isAircraftType(s)).append(' ');
    System.out.println(b.toString().trim());
  }
}
"""
    with tempfile.TemporaryDirectory() as td:
        f = Path(td) / "T.java"
        f.write_text(harness, encoding="utf-8")
        r = subprocess.run(["javac", "-d", td, str(f)], capture_output=True, text=True)
        if r.returncode != 0:
            return [(False, "S2 compiles: " + r.stderr[-400:])]
        out = subprocess.run(["java", "-cp", td, "T"], capture_output=True, text=True).stdout.strip()
    kv = dict(x.split("=") for x in out.split() if "=" in x)
    return [
        (kv.get("taov:helicopter") == "true" and kv.get("taov:attack_helicopter") == "true", "S2 helicopters are aircraft"),
        (all(kv.get(k) == "true" for k in ("taov:plane", "taov:seaplane", "taov:aircraft")), "S2 planes still aircraft"),
        (kv.get("taov:ship") == "false" and kv.get("taov:tank") == "false", "S2 ships / tanks still not aircraft"),
    ]


def wiring(src):
    t = src["t"]
    hit = t[t.find("public static void applyHit(ServerLevel level, @Nullable Vec3 muzzle"):]
    return [
        ("CiwsVsTargeting.applyHit(level, muzzle, p, threat.shipId(), threat.aircraft());" in src["ciws"],
         "W player CIWS passes its muzzle"),
        ("CiwsVsTargeting.applyHit(level, muzzle, p, threat.shipId(), true);" in src["ai"], "W AI CIWS passes its muzzle"),
        ("AiCombatMass.onCiwsHitApplied(level, shipId, aircraft)" in hit, "W TAOV HP share unchanged (same call)"),
        (hit.find("struckVoxel(") < hit.find("findHullBlock(level, ship, worldHit)") and "ShipAimContact.raycast(level, shipId, muzzle, to)" in t,
         "W real voxel by ray first, old walk as fallback"),
        ('"ciws:" + why' in t and "cell_refused_" in t and "no_hull_block" in t, "W a counted hit that did nothing is logged"),
    ]


MUTANTS = [
    ("ray not used", "t", "BlockPos hull = struckVoxel(level, ship, shipId, muzzle, worldHit);", "BlockPos hull = null;"),
    ("heli not aircraft", "iff", ' || t.contains("heli");', ";"),
    ("AI CIWS no muzzle", "ai", "CiwsVsTargeting.applyHit(level, muzzle, p, threat.shipId(), true);", "CiwsVsTargeting.applyHit(level, p, threat.shipId(), true);"),
]


def run(src, quiet=False):
    res = sim(src) + sim_iff(src) + wiring(src)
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
    print(f"test_ciws_vs_damage: {'PASS' if rc == 0 else 'FAIL'} ({len(failed)} failed); compile/live NOT_RUN")
    return rc


if __name__ == "__main__":
    sys.exit(main())
