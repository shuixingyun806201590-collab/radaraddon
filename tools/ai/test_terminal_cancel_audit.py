#!/usr/bin/env python3
"""TC-1 terminal-cancel audit (2026-11-03): rounds that arrive and do nothing, or whose event is cancelled / doses 0.

Report: docs/ai/reviews/2026-11-03-terminal-cancel-audit.md. Offline only (no Minecraft / VS / Forge on this machine).

  C  source contracts: every refused / cancelled / silent exit named in the report logs a throttled reason line
     (TerminalDiag / refused / FleetBurstDiag), and the own-ship / arming guards are byte-identical to the baseline.
  S1 DestructionTrace (real class, javac): a blast whose ship was gone (TAOV pool recycle) is verdict ship-gone with
     gone=[id], not no-dose; every old overload keeps its old text.
  S2 ShipAimContact.closestOnSegment (real method text, javac + Vec3 stub): an HE anchor-proximity pass at 10-14 b/t.
     Old: burst at the round's current position, 6-15+ blocks off the anchor (log 11-02). New: burst at the closest
     approach, within the fuze radius.
  S3 TerminalDiag.format (real method text): reason, source, age, position and launchShip in one line.
  M  mutants: each must be caught by C/S1/S2.

Run: python tools/ai/test_terminal_cancel_audit.py                (current tree: must PASS)
     python tools/ai/test_terminal_cancel_audit.py --rev 05f2ca79  (integrate head before TC-1: must FAIL)
     python tools/ai/test_terminal_cancel_audit.py --mutants       (every mutant caught)
"""
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = "src/main/java/com/yourname/radaraddon/"
BASE = "05f2ca79"  # integrate-20261014 head this audit branched from (guards must stay identical to it)
# TC-2 (user 11-03) deliberately redid the own-ship blast window and canDetonate; those two stay checked here as TC-1
# left them (its commit vs the base), and tools/ai/test_own_ship_guard.py owns the new rules and their mutants.
TC1 = "cca2c5cd"
SUPERSEDED = ("isOwnShipBlast", "ownShipBlastWindow")
_TC1_CACHE = {}


def tc1():
    if not _TC1_CACHE:
        _TC1_CACHE.update(load(TC1))
    return _TC1_CACHE
P = {
    "mgs": J + "MissileGuidanceSystem.java",
    "safety": J + "BreadMissileVsSafety.java",
    "aim": J + "vs2/ShipAimContact.java",
    "wd": J + "destruction/WeaponDestruction.java",
    "svc": J + "destruction/WeaponDestructionService.java",
    "trace": J + "destruction/DestructionTrace.java",
    "diag": J + "destruction/TerminalDiag.java",
    "throttle": J + "destruction/DiagThrottle.java",
    "aicm": J + "munitions/AiCombatMass.java",
    "runtime": J + "munition/runtime/MunitionRuntime.java",
    "spike": J + "fleet/SpikeWarhead.java",
    "gas": J + "munitions/big_cannon/GasShellProjectile.java",
    "emp": J + "munitions/big_cannon/EMPProjectile.java",
    "shell": J + "munitions/big_cannon/NavalWarhead.java",
    "rule": J + "MunitionArmingRule.java",
    "agm": J + "bread/procedures/AgmexplodeProcedure.java",
    "agm2": J + "bread/procedures/Agm2explodeProcedure.java",
    "missile": J + "bread/procedures/MissileexplodeProcedure.java",
    "missile2": J + "bread/procedures/Missile2explodeProcedure.java",
    "ground": J + "bread/procedures/GroundMissileexplodeProcedure.java",
    "close": J + "bread/procedures/CloseMissileexplodeProcedure.java",
    "far": J + "bread/procedures/FarMissileexplodeProcedure.java",
    "medium": J + "bread/procedures/MediumBombexplodeProcedure.java",
    "glide": J + "bread/procedures/GlideBombexplodeProcedure.java",
    "fire": J + "bread/procedures/FireBombexplodeProcedure.java",
    "gasbomb": J + "bread/procedures/GasBombexplodeProcedure.java",
    "bomb": J + "bread/procedures/BombexplodeProcedure.java",
    "agm1e": J + "bread/entity/Agm1tansheEntity.java",
    "agm2e": J + "bread/entity/Agm2tansheEntity.java",
    "agm3e": J + "bread/entity/Agm3tansheEntity.java",
    "agm4e": J + "bread/entity/Agm4tansheEntity.java",
}


def git_show(rev, path):
    r = subprocess.run(["git", "show", f"{rev}:{path}"], cwd=ROOT, capture_output=True, text=True, encoding="utf-8")
    return r.stdout if r.returncode == 0 else None


def load(rev=None):
    out = {}
    for k, p in P.items():
        if rev is None:
            f = ROOT / p
            out[k] = f.read_text(encoding="utf-8") if f.exists() else None
        else:
            out[k] = git_show(rev, p)
    return out


def body(src, signature):
    """Text of the method starting at `signature`, braces balanced."""
    if src is None:
        return ""
    i = src.find(signature)
    if i < 0:
        return ""
    j = src.index("{", i)
    depth = 0
    for k in range(j, len(src)):
        if src[k] == "{":
            depth += 1
        elif src[k] == "}":
            depth -= 1
            if depth == 0:
                return src[i:k + 1]
    return src[i:]


def contracts(s, base):
    d = "TerminalDiag.declined"
    mgs, aim, wd, svc = s["mgs"] or "", s["aim"] or "", s["wd"] or "", s["svc"] or ""
    det = body(mgs, "private static void detonateGuidedMissile(")
    guide = body(mgs, "private static String guideMissile(") or mgs
    ret = guide.rfind('"he_anchor_proximity"')
    prox = guide[max(0, ret - 1200):ret + 40] if ret >= 0 else ""
    # Older --rev targets have no dedicated-feedback overload.
    living = (body(wd, "private static boolean withEntityDamage(LevelAccessor world,Entity source,double x,double y,double z,double power,boolean blocksAllowed,boolean customFeedback)")
              or body(wd, "public static boolean withEntityDamage(LevelAccessor world,Entity source,double x,double y,double z,double power,boolean blocksAllowed)"))
    submit = body(wd, "private static boolean submitChecked(LevelAccessor world,Entity source,Vec3 center,Vec3 direction,WarheadDestructionProfile profile,UUID childEvent,boolean startChecked,boolean inheritedBlocksAllowed")
    checks = [
        # --- the silent bread-procedure exit (the main finding) ---
        ("terminalBegan(missile)" in det and "bread_procedure_declined" in det
         and det.find("invokeBreadExplodeProcedure") < det.find("terminalBegan(missile)") < det.rfind("missile.discard()"),
         "R1 MGS: a bread procedure that returned early is detected before the round is discarded"),
        ('"radaraddon_destruction_terminal"' in body(mgs, "static boolean terminalBegan(") and "MissileDetonateGate.NBT" in body(mgs, "static boolean terminalBegan("),
         "R1 terminalBegan = beginTerminal stamp or AAM detonate claim"),
        ("mgs_runtime_dud" in det and "mgs_foreign_discard" in det and "mgs_nan_discard" in det,
         "R1 MGS: runtime dud/freefall, foreign discard and NaN discard log a reason"),
        ("own_ship_blast:" in body(mgs, "public static void onExplosionStart(") and d in body(mgs, "public static void onExplosionStart("),
         "R2 ExplosionEvent.Start own-ship cancel logs which rule held"),
        # --- proximity burst point (11-02 he_anchor_proximity 6-15 blocks) ---
        ("public static Vec3 proximityPoint(" in aim and "return closest.distanceToSqr(aim) <= radius * radius ? closest : null;" in aim
         and "return proximityPoint(level, missile, shipId, radius) != null;" in aim,
         "R3 ShipAimContact.proximityPoint returns the closest approach; proximity() is that != null"),
        ("ShipAimContact.proximityPoint(sl, missile, sid, radius)" in prox and "missile.setPos(closest.x, closest.y, closest.z);" in prox
         and prox.find("missile.setPos(closest.x") < prox.rfind('"he_anchor_proximity"'),
         "R3 MGS anchor proximity bursts at the closest approach (setPos before the reason is returned)"),
        # --- procedures and entities: no silent early return left on the terminal path ---
        (all(d in (s[k] or "") and "unarmed:" in (s[k] or "") for k in ("agm", "agm2", "missile", "ground")),
         "R4 Agm/Agm2/Missile/GroundMissile explode: unarmed exit logs the guard"),
        ('"own_ship_blast:"' in (s["ground"] or "") and '"already_claimed"' in (s["ground"] or ""),
         "R4 GroundMissile: own-ship blast and duplicate SAM claim log"),
        (all(d in (s[k] or "") and '"already_claimed"' in (s[k] or "") for k in ("close", "far")) and d in (s["missile2"] or ""),
         "R4 Close/Far/Missile2: dud/freefall and duplicate claim log"),
        (all('"drop_fuse"' in (s[k] or "") for k in ("medium", "glide", "fire", "gasbomb")),
         "R4 bombs: drop fuse exit logs"),
        (all("in_ground_unarmed:" in (s[k] or "") for k in ("agm1e", "agm2e", "agm3e", "agm4e")),
         "R4 AGM entities: unarmed in-ground discard logs"),
        ("spike_unarmed:" in (s["spike"] or ""), "R4 SpikeWarhead: unarmed exit logs"),
        ("gas_shell_unarmed" in (s["gas"] or "") and "emp_shell_unarmed" in (s["emp"] or "")
         and "naval_shell_no_world_point" in (s["shell"] or ""),
         "R4 own CBC shells: unarmed soft-dud / no world point log"),
        # --- WeaponDestruction / service ---
        (all(k in living for k in ("living:no_power", "living:foreign", "living:nuclear_own_path", "living:no_world_center",
                                     "living:start_cancelled", "living:already_applied")),
         "R5 withEntityDamage: every early false logs"),
        (all(k in submit for k in ("submit:foreign", "submit:nuclear_own_path", "submit:non_finite", "submit:no_world_center",
                                     "submit:start_cancelled")),
         "R5 submitChecked: every early false logs"),
        ("service_duplicate" in svc and "service_not_live" in svc and "service_start_cancelled" in svc
         and 'DiagThrottle.allow("refusal:"+why)' in svc and "lastRefusalLog" not in svc,
         "R5 service submit: duplicate / not live / start cancel log; refusal throttled per reason, not 1/min global"),
        ("job.goneShips" in body(svc, "private static void trace(") and "gone.toString()" in body(svc, "private static void trace("),
         "R6 trace passes the gone (recycled) ships"),
        ('"ai_combat_mass"' in (s["aicm"] or "") and "TerminalDiag.note" in body(s["aicm"] or "", "static double applyFraction(long shipId, double vsMass, double fraction,\n\t\t\t@Nullable"),
         "R7 AiCombatMass: a hull debit leaves a throttled line"),
        ("runtime_no_record" in (s["runtime"] or "") and "runtime_lifetime" in (s["runtime"] or ""),
         "R8 MunitionRuntime: no-record swallow and lifetime self-destruct log"),
        ("DiagThrottle.allow(\"declined:\" + reason)" in (s["diag"] or ""), "TerminalDiag throttles per reason"),
    ]
    # --- gameplay guards must not move (any change belongs in the report's gameplay list, for review) ---
    if base is not None:
        for key, sig in (("safety", "public static boolean isArmed(Entity entity)"),
                         ("safety", "public static boolean isOwnShipBlast(Entity entity, Vec3 pos)"),
                         ("safety", "static boolean ownShipBlastWindow(Entity entity, Vec3 pos, long launch)"),
                         ("safety", "public static boolean shouldIgnoreImpact(Entity projectile, HitResult hit)"),
                         ("safety", "public static void rememberLaunchContext(Entity entity)"),
                         ("safety", "public static int armingTicks(Entity entity)"),
                         ("mgs", "public static void onExplosionStart(ExplosionEvent.Start event)")):
            name = sig.split('(')[0].split()[-1]
            a, b = body((tc1() if name in SUPERSEDED else s)[key], sig), body(base[key], sig)
            if key == "mgs":  # the listener only gained a log call inside the same if
                a = re.sub(r"\s*// TC-1:.*?\n", "\n", a)
                a = re.sub(r"\s*com\.yourname\.radaraddon\.destruction\.TerminalDiag\.declined\(src,\s*\"own_ship_blast:\" \+ BreadMissileVsSafety\.ownShipBlastReason\(src, pos\), pos\);", "", a)
                a, b = re.sub(r"\s+", " ", a), re.sub(r"\s+", " ", b)
            checks.append((a != "" and a == b, f"G unchanged: {sig.split('(')[0].split()[-1]}"))
        checks.append(((s["rule"] or "") == (base["rule"] or "x"), "G unchanged: MunitionArmingRule"))
        ab = re.sub(r"\s+", " ", body(tc1()["mgs"], "private static String guideMissile("))
        bb = re.sub(r"\s+", " ", body(base["mgs"], "private static String guideMissile("))
        canon = lambda t: t[t.find("boolean armed ="):t.find("boolean canDetonate =") + 60]
        checks.append((canon(ab) != "" and canon(ab) == canon(bb), "G unchanged: canDetonate = armed && !ownHull"))
    return checks


VEC3_STUB = """package net.minecraft.world.phys;
public class Vec3 {
  public final double x, y, z;
  public Vec3(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }
  public Vec3 add(Vec3 o) { return new Vec3(x + o.x, y + o.y, z + o.z); }
  public Vec3 subtract(Vec3 o) { return new Vec3(x - o.x, y - o.y, z - o.z); }
  public Vec3 scale(double k) { return new Vec3(x * k, y * k, z * k); }
  public double dot(Vec3 o) { return x * o.x + y * o.y + z * o.z; }
  public double lengthSqr() { return dot(this); }
  public double distanceToSqr(Vec3 o) { return subtract(o).lengthSqr(); }
}
"""


def javac_run(files, main, tmp):
    srcs = []
    for rel, text in files.items():
        f = tmp / rel
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(text, encoding="utf-8")
        srcs.append(str(f))
    out = tmp / "out"
    out.mkdir(exist_ok=True)
    r = subprocess.run(["javac", "-nowarn", "-d", str(out)] + srcs, capture_output=True, text=True)
    if r.returncode != 0:
        return None, r.stderr[-1500:]
    r = subprocess.run(["java", "-cp", str(out), main], capture_output=True, text=True)
    return r.stdout, r.stderr[-1500:]


def sim_trace(s):
    """S1: real DestructionTrace."""
    if s["trace"] is None:
        return [(False, "S1 DestructionTrace present")]
    harness = r"""package t;
import com.yourname.radaraddon.destruction.DestructionTrace;
public class TraceMain {
  public static void main(String[] a) {
    // ship 1329 recycled by the TAOV pool between submit and the first job step: cells went to air, nothing dosed.
    String gone = null;
    try {
      gone = (String) DestructionTrace.class.getMethod("line", String.class, double.class, double.class, double.class, double.class,
        int.class, String.class, String.class, int.class, int.class, int.class, int.class, int.class, int.class, long.class,
        double.class, double.class, double.class, int.class, double.class, double.class, String.class, String.class)
        .invoke(null, "abcd1234", 1.0, 2.0, 3.0, 20.0, 512, "1329", "", 0, 0, 0, 0, 0, 0, 3L, 0.0, 0.0, 0.0, 0, 0.0, 0.0, "nostack", "1329");
    } catch (NoSuchMethodException e) { gone = "NO_OVERLOAD"; } catch (Exception e) { gone = "ERR " + e; }
    System.out.println("GONE " + gone);
    System.out.println("OLD " + DestructionTrace.line("abcd1234", 1, 2, 3, 20, 512, "1329", "", 0, 0, 0, 0, 0, 0, 3L, 0, 0, 0, 0, 0, 0, "nostack"));
    System.out.println("AIR " + DestructionTrace.line("abcd1234", 1, 2, 3, 20, 512, "", "", 0, 0, 0, 0, 0, 0, 3L, 0, 0, 0, 0, 0, 0, "nostack"));
    System.out.println("OK " + DestructionTrace.line("abcd1234", 1, 2, 3, 20, 512, "1329", "", 9, 9, 0, 0, 9, 9, 3L));
  }
}
"""
    with tempfile.TemporaryDirectory() as td:
        out, err = javac_run({"com/yourname/radaraddon/destruction/DestructionTrace.java": s["trace"],
                              "t/TraceMain.java": harness}, "t.TraceMain", Path(td))
    if out is None:
        return [(False, "S1 DestructionTrace compiles: " + err)]
    lines = dict(l.split(" ", 1) for l in out.strip().splitlines())
    return [
        (lines.get("GONE", "").endswith("-> ship-gone") and "gone=[1329]" in lines.get("GONE", ""),
         "S1 recycled target ship: verdict ship-gone, gone=[1329] (was no-dose)"),
        (lines.get("OLD", "").endswith("-> no-dose") and "gone=" not in lines.get("OLD", ""),
         "S1 old overload unchanged: no gone list, no-dose"),
        (lines.get("AIR") == "null", "S1 air burst that touched nothing still prints nothing (TerminalDiag/AiCombatMass cover it)"),
        (lines.get("OK", "").endswith("-> ok"), "S1 normal ship hit still ok"),
    ]


def sim_proximity(s):
    """S2: the anchor-proximity burst point, with the real closestOnSegment text."""
    m = re.search(r"private static Vec3 closestOnSegment\(Vec3 a, Vec3 b, Vec3 point\) \{.*?\n    \}", s["aim"] or "", re.S)
    if not m:
        return [(False, "S2 closestOnSegment present")]
    fixed = "ShipAimContact.proximityPoint(sl, missile, sid, radius)" in (s["mgs"] or "") \
        and "missile.setPos(closest.x, closest.y, closest.z);" in (s["mgs"] or "")
    harness = """package t;
import net.minecraft.world.phys.Vec3;
public class ProxMain {
  %s
  public static void main(String[] a) {
    boolean moveToClosest = %s;
    double radius = 6.0; // HE anchor fuze (MissileGuidanceSystem)
    double worstOld = 0, worstNew = 0; int fired = 0;
    for (double speed = 10.0; speed <= 14.0; speed += 1.0)
      for (double miss = 0.0; miss <= 5.5; miss += 0.5)
        for (double phase = 0.0; phase < 1.0; phase += 0.125) {
          Vec3 aim = new Vec3(0, 0, 0);
          Vec3 vel = new Vec3(speed, 0, 0);
          Vec3 now = new Vec3(-speed * (0.5 + phase), miss, 0); // a tick before the pass: the anchor lies ahead
          Vec3 old = now.subtract(vel), next = now.add(vel);
          Vec3 c = closestOnSegment(old, next, aim);
          if (c.distanceToSqr(aim) > radius * radius) continue;
          fired++;
          Vec3 burst = moveToClosest ? c : now;
          worstOld = Math.max(worstOld, Math.sqrt(now.distanceToSqr(aim)));
          worstNew = Math.max(worstNew, Math.sqrt(burst.distanceToSqr(aim)));
        }
    System.out.println(fired + " " + worstOld + " " + worstNew);
  }
}
""" % (m.group(0).replace("private static", "static"), "true" if fixed else "false")
    with tempfile.TemporaryDirectory() as td:
        out, err = javac_run({"net/minecraft/world/phys/Vec3.java": VEC3_STUB, "t/ProxMain.java": harness}, "t.ProxMain", Path(td))
    if out is None:
        return [(False, "S2 compiles: " + err)]
    fired, worst_old, worst_new = out.split()
    fired, worst_old, worst_new = int(fired), float(worst_old), float(worst_new)
    return [
        (fired > 0 and worst_old > 6.0, f"S2 old burst point (current position) reaches {worst_old:.1f} blocks off the anchor (log: 6-15)"),
        (worst_new <= 6.0 + 1e-9, f"S2 burst point within the 6-block fuze radius (worst {worst_new:.1f})"),
    ]


def sim_diag(s):
    m = re.search(r"public static String format\(.*?\n\t\}", s["diag"] or "", re.S)
    if not m:
        return [(False, "S3 TerminalDiag.format present")]
    harness = "package t;\nimport java.util.Locale;\npublic class DiagMain {\n" + m.group(0) + """
  public static void main(String[] a) {
    System.out.println(format("bread_procedure_declined:arm_ticks", "radaraddon:groundmissiletanshe", 42, 7, new double[]{1.25, 2, 3}, 1329L, 4));
  }
}
"""
    with tempfile.TemporaryDirectory() as td:
        out, err = javac_run({"t/DiagMain.java": harness}, "t.DiagMain", Path(td))
    if out is None:
        return [(False, "S3 compiles: " + err)]
    return [(out.strip() == "[terminal] declined reason=bread_procedure_declined:arm_ticks source=radaraddon:groundmissiletanshe id=42 age=7 at=1.3,2.0,3.0 launchShip=1329 (+4 similar)"
             or out.strip() == "[terminal] declined reason=bread_procedure_declined:arm_ticks source=radaraddon:groundmissiletanshe id=42 age=7 at=1.2,2.0,3.0 launchShip=1329 (+4 similar)",
             "S3 one line: reason, source, id, age, position, launchShip, swallowed count")]


def run(s, base, quiet=False):
    results = contracts(s, base) + sim_trace(s) + sim_proximity(s) + sim_diag(s)
    failed = [n for ok, n in results if not ok]
    if not quiet:
        for ok, n in results:
            print(("PASS " if ok else "FAIL ") + n)
    return failed


MUTANTS = [
    ("burst at current position again", "mgs", "                    missile.setPos(closest.x, closest.y, closest.z);\n", ""),
    ("procedure decline not checked", "mgs", "if (ok && !terminalBegan(missile)) {", "if (false) {"),
    ("terminalBegan ignores the AAM claim", "mgs", "\n                || tag.getBoolean(com.yourname.radaraddon.munition.MissileDetonateGate.NBT);", ";"),
    ("proximityPoint returns the anchor side", "aim", "return closest.distanceToSqr(aim) <= radius * radius ? closest : null;",
     "return closest.distanceToSqr(aim) <= radius * radius ? missile.position() : null;"),
    ("ship-gone verdict removed", "trace", 'else if (!goneList.isEmpty() && shipBroken == 0) verdict = "ship-gone";\n', ""),
    ("gone ships not passed", "svc", "job.bfWhy,gone.toString());", "job.bfWhy,\"\");"),
    ("silent unarmed AGM", "agm", '{com.yourname.radaraddon.destruction.TerminalDiag.declined(immediatesourceentity,"unarmed:"', '{if(false)com.yourname.radaraddon.destruction.TerminalDiag.declined(immediatesourceentity,"x:"'),
    ("silent living start cancel", "wd", 'return TerminalDiag.declined(source,"living:start_cancelled",at);', "return false;"),
    ("global 1/min refusal throttle back", "svc", 'long dropped=DiagThrottle.allow("refusal:"+why);if(dropped<0)return;', "long dropped=0;"),
    ("arming time changed", "safety", "if (entity.tickCount < armingTicks(entity)) return false;", "if (entity.tickCount < armingTicks(entity) / 2) return false;"),
    ("AiCombatMass silent", "aicm", 'com.yourname.radaraddon.destruction.TerminalDiag.note("ai_combat_mass"', 'java.util.Objects.requireNonNull("ai_combat_mass"'),
]


def main():
    args = sys.argv[1:]
    base = load(BASE)
    if "--rev" in args:
        rev = args[args.index("--rev") + 1]
        failed = run(load(rev), base)
        print(f"test_terminal_cancel_audit @{rev}: {'PASS' if not failed else 'FAIL'} ({len(failed)} failed)")
        return 0 if not failed else 1
    cur = load()
    failed = run(cur, base)
    rc = 0 if not failed else 1
    if "--mutants" in args or not failed:
        missed = 0
        for name, key, old, new in MUTANTS:
            src = cur[key] or ""
            if old not in src:
                print(f"FAIL mutant anchor missing: {name}")
                missed += 1
                continue
            m = dict(cur)
            m[key] = src.replace(old, new, 1)
            caught = run(m, base, quiet=True)
            print(("PASS mutant caught: " if caught else "FAIL mutant survived: ") + name)
            missed += 0 if caught else 1
        if missed:
            rc = 1
    print(f"test_terminal_cancel_audit: {'PASS' if rc == 0 else 'FAIL'} ({len(failed)} failed); compile/live NOT_RUN")
    return rc


if __name__ == "__main__":
    sys.exit(main())
