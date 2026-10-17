"""J7/J8/J5/J2 review fixes: fan scope, xgetl auto-bind yielding, ARM/PGM launch stamping, envelope cost.

Compiles the real deadlystrike/v2 package (pure, no Minecraft) for the fan and binding rules; the launch paths
live in Minecraft classes, so they get source guards. Every check has a mutation demo that must fail.
"""
import os
import re
import shutil
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
V2 = SRC / "deadlystrike/v2"
JDK = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\BellSoft\LibericaJDK-17")) / "bin"


def tool(name):
    for exe in (JDK / (name + ".exe"), JDK / name):
        if exe.exists():
            return str(exe)
    return name


HARNESS = r"""
import com.yourname.radaraddon.deadlystrike.v2.*;
import java.util.*;
public class StrikeFixTest {
  static int n;
  static void check(boolean v, String m) { n++; if (!v) throw new AssertionError(m + " (check " + n + ")"); }
  static DsBrainSpec spec(DsModuleInstance... in) {
    List<String> order = new ArrayList<>();
    for (DsModuleInstance i : in) order.add(i.instanceId);
    return new DsBrainSpec(new DsAirframeProfile(DsAirframeKind.SURFACE, 12, 8, "x"), in[0].instanceId, List.of(in), order);
  }
  public static void main(String[] args) {
    // J5 fan stations steer only the torpedo run.
    DsModuleInstance gun = new DsModuleInstance("gun", "radaraddon:heli_gun", 1, true, "MAIN", null, 60, Map.of(), "");
    DsModuleInstance agm = new DsModuleInstance("agm", "radaraddon:agm", 1, true, "TASK",
        new DsWeaponBinding("AGM", "rack", "PHYSICAL_MOUNT"), 55, Map.of(), "");
    DsModuleInstance torp = new DsModuleInstance("torp", "radaraddon:torpedo_fan", 1, true, "TASK", null, 60, Map.of(), "");
    DsModuleInstance bound = new DsModuleInstance("t2", "user:anything", 1, true, "TASK",
        new DsWeaponBinding(DsWeaponBinding.TORPEDO, "tube", "PHYSICAL_MOUNT"), 60, Map.of(), "");
    DsBrainSpec team = spec(gun, agm, torp, bound);
    check(!DsFanLogic.wanted(team, "gun"), "gun face/fly_to_target is not fanned (2-ship team would sit 45 deg off and never align)");
    check(!DsFanLogic.wanted(team, "agm"), "AGM approach is not fanned");
    check(DsFanLogic.wanted(team, "torp"), "torpedo_fan program (reads fan_bearing_ok) is fanned");
    check(DsFanLogic.wanted(team, "t2"), "a module bound to a torpedo is fanned");
    check(!DsFanLogic.wanted(team, "missing") && !DsFanLogic.wanted(null, "torp") && !DsFanLogic.wanted(team, null), "unknown instance is not fanned");
    check(Math.abs(DsFanLogic.offsetDeg(0, 2, DsFanLogic.SPAN_DEG)) > 40, "fan offset in a pair is large enough to break nose alignment");

    // J2 auto xgetl brain yields to any real design.
    DsV2Bindings.clear();
    DsBrainSpec xg = new DsBrainSpec(new DsAirframeProfile(DsAirframeKind.SURFACE, 12, 8, "radaraddon:ship_steer"), "xgetl",
        List.of(new DsModuleInstance("xgetl", "radaraddon:xgetl", 1, true, "MAIN", null, 55, Map.of(), "")), List.of("xgetl"));
    DsCompiledBrain xb = DsModuleCompiler.compile(xg).brain;
    DsCompiledBrain user = DsModuleCompiler.compile(DsBrainSpec.bomber()).brain;
    check(xb != null && user != null, "both brains compile");
    DsV2Bindings.queueAuto(7L, xb);
    check(DsV2Bindings.engaged(7L) && DsV2Bindings.auto(7L), "auto brain pending is engaged + auto");
    check(DsV2Bindings.poll(7L) && DsV2Bindings.auto(7L), "poll keeps the auto mark");
    DsV2Bindings.bind(7L, new DsBrainRuntime(user));
    check(!DsV2Bindings.auto(7L) && DsV2Bindings.get(7L).compiled == user, "console attach (bind) replaces the auto brain");
    DsV2Bindings.queueAuto(7L, xb);
    check(!DsV2Bindings.auto(7L) && !DsV2Bindings.poll(7L) && DsV2Bindings.get(7L).compiled == user, "auto never overwrites a player design");

    DsV2Bindings.queueAuto(8L, xb);
    DsV2Bindings.bind(8L, new DsBrainRuntime(user));
    check(!DsV2Bindings.poll(8L) && DsV2Bindings.get(8L).compiled == user, "attach before poll drops the pending auto brain");

    DsV2Bindings.queueAuto(9L, xb);
    DsV2Bindings.poll(9L);
    DsV2Bindings.queue(9L, user, null);
    check(!DsV2Bindings.auto(9L), "workshop queue clears the auto mark");
    DsV2Bindings.unbind(9L);
    DsV2Bindings.queueAuto(10L, xb);
    DsV2Bindings.clear();
    check(!DsV2Bindings.auto(10L) && !DsV2Bindings.engaged(10L), "clear forgets auto ships");
    System.out.println("PASS " + n + " strike fixes");
  }
}
"""


def run_harness(v2_dir):
    work = Path(tempfile.mkdtemp(prefix="ds-strike-"))
    try:
        src = work / "StrikeFixTest.java"
        src.write_text(HARNESS, encoding="utf-8")
        files = [src, *v2_dir.glob("*.java"), *(v2_dir / "blocks").glob("*.java")]
        javac = subprocess.run([tool("javac"), "-encoding", "UTF-8", "-nowarn", "-d", str(work / "out"), *map(str, files)],
                               capture_output=True, text=True)
        if javac.returncode != 0:
            return False, javac.stdout + javac.stderr
        r = subprocess.run([tool("java"), "-ea", "-cp", str(work / "out"), "StrikeFixTest"], capture_output=True, text=True)
        return r.returncode == 0, r.stdout + r.stderr
    finally:
        shutil.rmtree(work, ignore_errors=True)


def mutated_v2(edit_file, old, new):
    tmp = Path(tempfile.mkdtemp(prefix="ds-strike-mut-"))
    dst = tmp / "v2"
    shutil.copytree(V2, dst)
    p = dst / edit_file
    text = p.read_text(encoding="utf-8")
    assert old in text, "mutation anchor missing: " + old
    p.write_text(text.replace(old, new, 1), encoding="utf-8")
    return tmp, dst


def body(text, signature):
    start = text.find(signature)
    assert start >= 0, signature
    depth = 0
    i = text.find("{", start)
    for j in range(i, len(text)):
        if text[j] == "{":
            depth += 1
        elif text[j] == "}":
            depth -= 1
            if depth == 0:
                return text[start:j + 1]
    raise AssertionError("unbalanced " + signature)


def read(rel):
    return (SRC / rel).read_text(encoding="utf-8")


def guards(src):
    """src: rel path -> text. Raises AssertionError on the first broken rule."""
    gate = src["deadlystrike/DsFireGate.java"]
    arm = body(gate, "public static boolean tryArm(")
    assert "NBT_PREFER_SHIP" in arm and "tryAutonomousAcquire" in arm, "ARM hands off the exact admitted round to its radiation seeker"
    assert "tryExact" not in arm and "fireSlot" not in arm, "ARM must not go through fireSlot (stamps target_ship + lock mode)"
    unstamped = body(gate, "private static boolean tryUnstamped(")
    assert "slot, 0L, false, id" in unstamped, "unstamped launch writes no target ship"
    pgm = body(gate, "public static boolean tryPgm(ServerLevel level, BlockPos brainPos, long targetShipId, Vec3 gpsAim)")
    assert "applyGps" in pgm and "radaraddon_gps_only" in pgm and "tryUnstamped" in pgm, "GPS PGM flies to the fix point"
    pilot = src["ai/FighterAirPilot.java"]
    assert re.search(r"tryPgm\(sl, pos, id, gps\)", pilot) and "hint == DsGuidanceHint.GPS ?" in pilot, "pilot passes the GPS fix"
    steer = body(pilot, "private boolean steerComposed(")
    assert "DsFanLogic.wanted(runtime.compiled.spec, proposal.instanceId)" in steer, "pilot fans only the torpedo module"
    apply = body(pilot, "private DsExecutionReceipt applyComposed(")
    assert "rwrTarget ? composedHostile(" in apply, "face_rwr on a localized emitter is not run through the air/ground gate"
    hostile = body(pilot, "private static boolean composedHostile(")
    assert "isFriend" in hostile and "id == myId" in hostile, "RWR target still refuses self and friends"
    extra = body(pilot, "private static DsSenseExtra strikeExtra(")
    assert re.search(r"boolean env = tube &&", extra), "pilot envelope scan only with a torpedo"
    surface = src["deadlystrike/DsSurfaceSense.java"]
    assert re.search(r"boolean env = tube &&", surface), "surface envelope scan only with a torpedo"
    driver = src["deadlystrike/DsSurfaceDriver.java"]
    assert "&& fanned(proposal))" in driver and "DsFanLogic.wanted(" in driver, "surface fans only the torpedo module"
    assert "tryPgm(level, firstHint(), shipOf(proposal.targetId), gps)" in driver, "surface GPS PGM passes the fix"
    xg = src["deadlystrike/DsXgetlBind.java"]
    ens = body(xg, "public static boolean ensure(")
    assert ens.find("launchable(") >= 0 and ens.find("launchable(") < ens.find("queueAuto("), \
        "xgetl binds only when a real AGM mount exists (stock hull keeps AiMissileShip)"
    assert "DsV2Bindings.queue(" not in ens, "auto bind must be marked auto"
    attach = src["deadlystrike/DsBrainV2Attach.java"]
    assert "DsV2Bindings.engaged(ship) && !DsV2Bindings.auto(ship)" in attach, "console design replaces the auto brain"
    ship = src["deadlystrike/DsShipBrain.java"]
    assert "DsXgetlBind.ensure(level, id)" in ship


FILES = ["deadlystrike/DsFireGate.java", "ai/FighterAirPilot.java", "deadlystrike/DsSurfaceSense.java",
         "deadlystrike/DsSurfaceDriver.java", "deadlystrike/DsXgetlBind.java", "deadlystrike/DsBrainV2Attach.java",
         "deadlystrike/DsShipBrain.java"]

SOURCE_MUTANTS = [
    ("ARM back through fireSlot", "deadlystrike/DsFireGate.java",
     "return tryUnstamped(level, brainPos, DsWeaponSlot::arm,", "if (true) return tryExact(level, brainPos, preferShipId, slot -> slot.arm(), true);\n\t\treturn tryUnstamped(level, brainPos, DsWeaponSlot::arm,"),
    ("GPS ignored", "ai/FighterAirPilot.java", "tryPgm(sl, pos, id, gps)", "tryPgm(sl, pos, id)"),
    ("fan on every maneuver", "ai/FighterAirPilot.java",
     "&& DsFanLogic.wanted(runtime.compiled.spec, proposal.instanceId)) {", ") {"),
    ("face_rwr through air gate", "ai/FighterAirPilot.java", "rwrTarget ? composedHostile(", "rwrTarget ? composedLegal(sl, ship, pos, "),
    ("envelope every tick", "deadlystrike/DsSurfaceSense.java", "boolean env = tube &&", "boolean env = true &&"),
    ("xgetl binds a mountless hull", "deadlystrike/DsXgetlBind.java", "if (!launchable(level, shipId)) {", "if (false) {"),
    ("attach blocked by auto", "deadlystrike/DsBrainV2Attach.java", "(DsV2Bindings.engaged(ship) && !DsV2Bindings.auto(ship))", "DsV2Bindings.engaged(ship)"),
]


def main():
    ok, out = run_harness(V2)
    print("\n".join(l for l in out.splitlines() if l.startswith("PASS")))
    assert ok, out
    src = {f: read(f) for f in FILES}
    guards(src)
    print("PASS source guards (ARM/PGM stamping, fan scope, face_rwr gate, envelope cost, xgetl bind)")

    for label, f, new_old, new in [
        ("fan wanted() always true", "DsFanLogic.java", "DsModuleInstance inst = spec == null", "if (true) return true;\n\t\tDsModuleInstance inst = spec == null"),
        ("bind ignores AUTO", "DsV2Bindings.java", "boolean wasAuto = AUTO.remove(shipId);", "boolean wasAuto = false; AUTO.remove(shipId);"),
        ("queueAuto overwrites", "DsV2Bindings.java", "if (shipId == 0L || brain == null || engaged(shipId)) {\n\t\t\treturn;\n\t\t}\n\t\tPENDING.put(shipId, brain);\n\t\tAUTO.add(shipId);",
         "if (shipId == 0L || brain == null) {\n\t\t\treturn;\n\t\t}\n\t\tPENDING.put(shipId, brain);\n\t\tAUTO.add(shipId);"),
    ]:
        tmp, dst = mutated_v2(f, new_old, new)
        try:
            bad, out = run_harness(dst)
            assert not bad, "mutation demo passed but must fail: " + label
            print("demo (" + label + ") fails as expected")
        finally:
            shutil.rmtree(tmp, ignore_errors=True)

    for label, f, old, new in SOURCE_MUTANTS:
        assert old in src[f], "anchor missing for " + label
        mutant = dict(src)
        mutant[f] = src[f].replace(old, new, 1)
        try:
            guards(mutant)
        except AssertionError as e:
            print("demo (" + label + ") fails as expected: " + str(e))
            continue
        raise AssertionError("source mutation passed but must fail: " + label)


if __name__ == "__main__":
    main()
