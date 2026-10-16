"""J0-J3: block VM ticks, maneuver args, bite geometry, salvo window."""
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
V2 = ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/v2"
JDK = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
HARNESS = r"""
import com.yourname.radaraddon.deadlystrike.v2.*;
import com.yourname.radaraddon.deadlystrike.v2.blocks.*;
public class JointOpsTest {
  static int n;
  static void check(boolean v, String m) { n++; if (!v) throw new AssertionError(m + " (check " + n + ")"); }
  public static void main(String[] args) {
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
    System.out.println("PASS " + n + " joint");
  }
}
"""


def main():
    work = Path(tempfile.mkdtemp(prefix="ds-joint-"))
    src = work / "JointOpsTest.java"
    src.write_text(HARNESS, encoding="utf-8")
    files = [src, *V2.glob("*.java"), *(V2 / "blocks").glob("*.java")]
    javac = subprocess.run([str(JDK / "javac.exe"), "-encoding", "UTF-8", "-d", str(work), *map(str, files)],
                           capture_output=True, text=True)
    if javac.returncode != 0:
        print(javac.stdout)
        print(javac.stderr)
        raise SystemExit("javac failed")
    subprocess.run([str(JDK / "java.exe"), "-cp", str(work), "JointOpsTest"], check=True)


if __name__ == "__main__":
    main()
