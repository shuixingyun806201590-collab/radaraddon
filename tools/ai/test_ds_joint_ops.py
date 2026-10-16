"""J0-J3: block VM ticks, maneuver args, bite geometry, salvo window."""
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
V2 = ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/v2"
import os
JDK = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\BellSoft\LibericaJDK-17")) / "bin"


def tool(name):
    for exe in (JDK / (name + ".exe"), JDK / name):
        if exe.exists():
            return str(exe)
    return name

HARNESS = r"""
import com.yourname.radaraddon.deadlystrike.v2.*;
import com.yourname.radaraddon.deadlystrike.v2.blocks.*;
public class JointOpsTest {
  static int n;
  static void check(boolean v, String m) { n++; if (!v) throw new AssertionError(m + " (check " + n + ")"); }
  public static void main(String[] args) throws Exception {
    DsSalvoWindows.clear();
    DsMountStock.clear();
    DsBrainSpec bomber = DsBrainSpec.bomber();
    DsCompileResult compiled = DsModuleCompiler.compile(bomber);
    check(compiled.brain != null && compiled.brain.plan("bomb") != null, "J0 bombing_run compiles to a plan");
    DsBrainRuntime rt = new DsBrainRuntime(compiled.brain);
    boolean[] moved = new boolean[1];
    rt.tick(DsSituationSnapshot.cruise(3), (p, s) -> {
      if (p.resources.contains("LOCOMOTION")) moved[0] = true;
      return DsExecutionReceipt.accepted(p);
    });
    check(moved[0], "J0 builtin bombing_run requests locomotion");

    String turn = "B1\n[(on_tick#t1 priority=40) (turn#t2 dir=LEFT deg=90)]\n";
    var turnProg = DsBlockCodec.decode(turn);
    check(turnProg != null, "turn program decodes");
    var turnPlan = DsBlockCompiler.compile(turnProg);
    check(turnPlan.ok(), "turn program compiles: " + (turnPlan.diagnostics.isEmpty() ? "" : turnPlan.diagnostics.get(0).message));
    DsBlockVmState vm = new DsBlockVmState();
    DsSnapshotSense sense = new DsSnapshotSense(DsSituationSnapshot.cruise(8));
    var emits = DsBlockVm.tick(turnPlan.plan, vm, sense);
    check(!emits.isEmpty() && emits.get(0).kind == DsActionKind.GRAPH_TURN && emits.get(0).arg == -90, "J0 turn arg is -90");

    check(DsJointLogic.bitten(0, 0, 0, 0, 0, 1, 0, 0, -50, 0, 0, 1, 400), "J1 rear + pointed-at is bitten");
    check(!DsJointLogic.bitten(0, 0, 0, 0, 0, 1, 0, 0, 50, 0, 0, 1, 400), "J1 nose-on contact is not bitten");
    // Tail cone: nose +z, enemy behind within 45 deg and 150 blocks.
    check(DsJointLogic.inTailCone(0, 0, 0, 0, 0, 1, 0, 0, -100, 150, 45), "tail cone: dead six at 100");
    check(DsJointLogic.inTailCone(0, 0, 0, 0, 0, 1, 60, 0, -100, 150, 45), "tail cone: 31 deg off six");
    check(!DsJointLogic.inTailCone(0, 0, 0, 0, 0, 1, 120, 0, -100, 150, 45), "tail cone: 50 deg off six is outside");
    check(!DsJointLogic.inTailCone(0, 0, 0, 0, 0, 1, 0, 0, -160, 150, 45), "tail cone: 160 blocks is too far");
    check(!DsJointLogic.inTailCone(0, 0, 0, 0, 0, 1, 0, 0, 100, 150, 45), "tail cone: in front is not the tail");
    // Fairness gate: unseen, unheld, unlocalized enemies never count.
    check(!DsJointLogic.known(false, false, 100, false), "fair: behind a hill and not held is unknown");
    check(!DsJointLogic.known(false, false, 250, true), "fair: beyond visual range and not held is unknown");
    check(DsJointLogic.known(false, false, 100, true), "fair: visible within 200 is known");
    check(DsJointLogic.known(true, false, 390, false), "fair: held air contact is known");
    check(DsJointLogic.known(false, true, 390, false), "fair: localized RWR emitter is known");
    // Tail hold: 3 s (60 ticks) continuous; a gap > 40 ticks restarts; leaving the cone resets.
    DsTailHold.clearAll();
    long held = 0;
    for (long t = 100; t <= 160; t += 10) held = DsTailHold.update(1L, 2L, true, t);
    check(held == 60 && held >= DsJointLogic.TAIL_HOLD_TICKS, "tail hold reaches 60 ticks at 10-tick cadence");
    check(DsTailHold.update(1L, 2L, true, 150 + 10) == 60, "same tick again keeps the count");
    check(DsTailHold.update(1L, 2L, true, 260) == 0, "gap over 40 ticks restarts");
    check(DsTailHold.update(1L, 2L, false, 270) == -1, "leaving the cone resets");
    check(DsTailHold.update(1L, 2L, true, 280) == 0, "re-entering starts from zero");
    DsTailHold.prune(1L, 400);
    check(DsTailHold.size() == 0, "stale entries pruned");
    DsTailHold.update(1L, 2L, true, 10);
    DsTailHold.clearAll();
    check(DsTailHold.size() == 0, "clearAll empties");

    String pair = "B1\n[(on_tick#p1 priority=75) (if#p2 :cond (wingman_engaged#p3 dist=400) :then [(cover_wingman#p4)])]\n";
    var pairRes = DsBlockCompiler.compile(DsBlockCodec.decode(pair));
    check(pairRes.ok(), "J1 pair script compiles: " + (pairRes.diagnostics.isEmpty() ? "" : pairRes.diagnostics.get(0).message));

    DsJointView joint = new DsJointView("overworld|7", 1, 80, true, true,
        new DsTargetRef("minecraft:overworld", "AIR", "99", 20, true, false), false);
    DsSituationSnapshot bitten = DsSituationSnapshot.cruise(20).withJoint(joint);
    DsSnapshotSense bittenSense = new DsSnapshotSense(bitten);
    check(Boolean.TRUE.equals(bittenSense.flag(DsBlockSense.WINGMAN_ENGAGED)), "J1 wingman flag");
    check(Boolean.TRUE.equals(bittenSense.flag(DsBlockSense.BITTEN)), "J1 bitten flag");
    var coverEmits = DsBlockVm.tick(pairRes.plan, new DsBlockVmState(), bittenSense);
    check(!coverEmits.isEmpty() && "BITER".equals(coverEmits.get(0).target), "J1 cover_wingman aims at biter");

    String salvo = "B1\n[(on_tick#s1 priority=50) (wait_salvo#s2 sec=2) (if#s3 :cond (in_salvo_window#s4) :then [(aam_far#s5)])]\n";
    var salvoRes = DsBlockCompiler.compile(DsBlockCodec.decode(salvo));
    check(salvoRes.ok(), "J3 salvo script compiles: " + (salvoRes.diagnostics.isEmpty() ? "" : salvoRes.diagnostics.get(0).message));
    DsBrainSpec fox = new DsBrainSpec(bomber.airframe, "fox",
        java.util.List.of(new DsModuleInstance("fox", "radaraddon:fox2", 1, true, "MAIN", null, 55,
            java.util.Map.of("b1", salvo), "")), java.util.List.of("fox"));
    DsCompiledBrain foxBrain = DsModuleCompiler.compile(fox).brain;
    check(foxBrain != null && foxBrain.plan("fox") != null, "J3 instance b1 overrides builtin");
    DsBrainRuntime salvoRt = new DsBrainRuntime(foxBrain);
    DsTargetRef air = new DsTargetRef("minecraft:overworld", "AIR", "A", 40, true, false);
    DsSituationSnapshot waiting = new DsSituationSnapshot(40, "minecraft:overworld", null, air, false, false, false, true, true, -1, 0, 0, 0)
        .withJoint(new DsJointView("dim|1", 1, 10, false, false, null, false));
    salvoRt.tick(waiting, (p, s) -> DsExecutionReceipt.accepted(p));
    check(DsSalvoWindows.inWindow("dim|1", 40) == false, "J3 still closed at arm tick");
    check(DsSalvoWindows.inWindow("dim|1", 40 + 40), "J3 window opens after wait");

    check(Math.abs(DsFanLogic.offsetDeg(1, 3, 90)) < 1e-9, "J5 n=3 middle offset 0");
    check(Math.abs(DsFanLogic.offsetDeg(0, 3, 90) + 45) < 1e-9, "J5 n=3 left -45");
    check(Math.abs(DsFanLogic.offsetDeg(2, 3, 90) - 45) < 1e-9, "J5 n=3 right +45");

    DsWeaponStock ok = new DsWeaponStock("G", "src", true, true, -1, 0);
    check(DsActionPrereq.check(new DsActionPrereqInput(DsActionKind.ARM_FIRE, ok, DsGuidanceHint.NONE, false, false, false, false, true, false)) == DsActionVerdict.NEED_EMITTER, "J7 ARM no cue");
    check(DsActionPrereq.check(new DsActionPrereqInput(DsActionKind.PGM_RELEASE, ok, DsGuidanceHint.GPS, false, false, false, false, true, false)) == DsActionVerdict.NEED_FIX_POINT, "J7 PGM no fix");
    check(DsActionPrereq.check(new DsActionPrereqInput(DsActionKind.TORPEDO_RELEASE, ok, DsGuidanceHint.NONE, false, false, false, false, false, false)) == DsActionVerdict.OUT_OF_ENVELOPE, "J7 torpedo envelope");

    DsMineLines.clear();
    DsMineLines.freeze("team", 1, 0, 0, 0, 1);
    check(DsMineLines.onLine("team", 1, 5, 100), "J8 on line");
    check(!DsMineLines.onLine("team", 1, 80, 100), "J8 lateral miss");
    check(DsMineLines.spacingOk("team", 1, 0, 10, 24), "J8 first drop");

    String dir = args.length > 0 ? args[0] : "";
    String[] files = {"sead_weasel.blk","sead_striker.blk","torpedo_fan.blk","minelayer_air.blk","xgetl.blk","bombing_run.blk"};
    for (String name : files) {
      var decoded = DsBlockCodec.decode(java.nio.file.Files.readString(java.nio.file.Path.of(dir, name)));
      var blk = DsBlockCompiler.compile(decoded);
      check(blk.ok(), name + " compiles: " + (blk.diagnostics.isEmpty() ? "" : blk.diagnostics.get(0).message));
    }
    DsBrainSpec xg = new DsBrainSpec(new DsAirframeProfile(DsAirframeKind.SURFACE, 12, 8, "radaraddon:ship_steer"), "xgetl",
        java.util.List.of(new DsModuleInstance("xgetl", "radaraddon:xgetl", 1, true, "MAIN", null, 55, java.util.Map.of(), "")),
        java.util.List.of("xgetl"));
    check(DsModuleCompiler.compile(xg).ok(), "J2 xgetl module compiles");
    check(DsActionKind.values().length == 25 && DsActionKind.values()[24] == DsActionKind.MINE_DROP, "MINE_DROP appended");
    System.out.println("PASS " + n + " joint");
  }
}
"""


def main():
    work = Path(tempfile.mkdtemp(prefix="ds-joint-"))
    src = work / "JointOpsTest.java"
    src.write_text(HARNESS, encoding="utf-8")
    files = [src, *V2.glob("*.java"), *(V2 / "blocks").glob("*.java")]
    javac = subprocess.run([tool("javac"), "-encoding", "UTF-8", "-d", str(work), *map(str, files)],
                           capture_output=True, text=True)
    if javac.returncode != 0:
        print(javac.stdout)
        print(javac.stderr)
        raise SystemExit("javac failed")
    subprocess.run([tool("java"), "-cp", str(work), "JointOpsTest", str(ROOT / "src/main/resources/data/radaraddon/ai_v2/blocks")], check=True)


if __name__ == "__main__":
    main()


def fairness_guard():
    sense = (ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/DsJointSense.java").read_text(encoding="utf-8")
    gate = sense.find("DsJointLogic.known(")
    assert gate > 0 and gate < sense.find("DsJointLogic.bitten(") and gate < sense.find("DsJointLogic.inTailCone("), \
        "J1 bite rules must sit behind the fairness gate"
    assert "cone = los &&" in sense.replace("\t", " ").replace("  ", " ") or "boolean cone = los" in sense, \
        "tail chase needs line of sight"
    for rel in ("ai/FighterAirPilot.java", "deadlystrike/DsSurfaceSense.java"):
        src = (ROOT / "src/main/java/com/yourname/radaraddon" / rel).read_text(encoding="utf-8")
        assert "now, snap))" in src, rel + " must pass its own snapshot to DsJointSense.picture"
    life = (ROOT / "src/main/java/com/yourname/radaraddon/ai/AiLifecycleEvents.java").read_text(encoding="utf-8")
    assert "DsJointSense.clear()" in life, "tail hold must clear on server stop"
    match = (ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/DsSurfaceDriver.java").read_text(encoding="utf-8")
    start = match.find("static boolean match(")
    body = match[start:match.find("\n\t}", start)]
    assert "return slot.loaded" not in body, "ARM/PGM/torpedo/mine must not fall through to loaded"
    assert "slot.airMine()" in body and "slot.arm()" in body and "slot.pgm()" in body
    ship = (ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/DsShipBrain.java").read_text(encoding="utf-8")
    assert "slot.airMine()" in ship and "DsXgetlBind.ensure" in ship, "generic salvo strips mines; xgetl auto-binds"
    print("PASS fairness guard")


fairness_guard()
