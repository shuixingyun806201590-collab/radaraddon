"""P5: a structured V1 graph and the block machine ask for the same action."""
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
V2 = ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/v2"
RUNTIME = V2 / "DsBrainRuntime.java"
JDK = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
HARNESS = r"""
import com.yourname.radaraddon.deadlystrike.v2.*;
import com.yourname.radaraddon.deadlystrike.v2.blocks.*;
import java.util.List;
public class P5Test {
  static int n;
  static void check(boolean v, String m) { n++; if (!v) throw new AssertionError(m); }
  static DsActionKind vm(List<DsLegacyNode> nodes, DsSituationSnapshot snap, DsBlockVmState state) {
    DsBlockPlan plan = DsLegacyBlocks.compile(nodes, false);
    if (plan == null) return null;
    var emits = DsBlockVm.tick(plan, state, new DsSnapshotSense(snap, false));
    for (DsBlockEmit emit : emits) DsBlockVm.settle(plan, state, emit, true);
    return emits.isEmpty() ? null : emits.get(0).kind;
  }
  public static void main(String[] args) {
    List<DsLegacyNode> waited = List.of(new DsLegacyNode(0, "START", 1, -1, 0), new DsLegacyNode(1, "WAIT", 2, -1, 0.1f),
        new DsLegacyNode(2, "FIRE_CLOSE", -1, -1, 5));
    DsBlockVmState wait = new DsBlockVmState();
    check(vm(waited, DsSituationSnapshot.cruise(0), wait) == DsActionKind.GRAPH_WAIT, "wait asks to wait");
    check(vm(waited, DsSituationSnapshot.cruise(1), wait) == null, "wait stays quiet");
    check(vm(waited, DsSituationSnapshot.cruise(2), wait) == DsActionKind.BOMB_RELEASE, "bomb follows the wait");
    DsGraphStep stepped = DsLegacyGraph.step(waited, DsSituationSnapshot.cruise(2), false, 1, 2, "");
    check(stepped.action == DsActionKind.BOMB_RELEASE, "old graph also bombs on that tick");
    List<DsLegacyNode> set = List.of(new DsLegacyNode(0, "START", 1, -1, 0),
        new DsLegacyNode(1, "SET_VAR", 2, -1, 4, 1, 0), new DsLegacyNode(2, "HOLD", -1, -1, 0));
    DsBlockVmState mem = new DsBlockVmState();
    check(vm(set, DsSituationSnapshot.cruise(1), mem) == DsActionKind.FLIGHT_MANEUVER && mem.var("v1") == 4.0,
        "set var is remembered and the plane keeps flying");
    List<DsLegacyNode> turn = List.of(new DsLegacyNode(0, "START", 1, -1, 0), new DsLegacyNode(1, "TURN_LEFT", -1, -1, 90));
    check(vm(turn, DsSituationSnapshot.cruise(1), new DsBlockVmState()) == DsActionKind.GRAPH_TURN, "turn stays a turn");
    List<DsLegacyNode> branch = List.of(new DsLegacyNode(0, "START", 1, -1, 0), new DsLegacyNode(1, "IF_TARGET", 2, 3, 0),
        new DsLegacyNode(2, "FIRE_CLOSE", -1, -1, 5), new DsLegacyNode(3, "HOLD", -1, -1, 0));
    check(vm(branch, DsSituationSnapshot.cruise(1), new DsBlockVmState()) == DsActionKind.BOMB_RELEASE, "target takes the bomb");
    DsSituationSnapshot empty = new DsSituationSnapshot(1, "minecraft:overworld", null, null, false, false, false, false, true, -1, 0, 0, 0);
    check(vm(branch, empty, new DsBlockVmState()) == DsActionKind.FLIGHT_MANEUVER, "no target takes the other branch");
    List<DsLegacyNode> loop = List.of(new DsLegacyNode(0, "START", 1, -1, 0), new DsLegacyNode(1, "HOLD", 2, -1, 0),
        new DsLegacyNode(2, "GOTO", 1, -1, 0));
    DsBlockPlan looped = DsLegacyBlocks.compile(loop, false);
    check(looped != null && looped.stacks.get(0).hasBackEdge(), "a loop is a back edge");
    DsBlockVmState again = new DsBlockVmState();
    int fires = 0;
    for (int t = 0; t < 3; t++) if (vm(loop, DsSituationSnapshot.cruise(t), again) == DsActionKind.FLIGHT_MANEUVER) fires++;
    check(fires == 3, "a loop asks once per tick");
    check(DsLegacyBlocks.compile(List.of(new DsLegacyNode(0, "START", 1, -1, 0), new DsLegacyNode(1, "IF", 2, 3, 0)), false) == null,
        "an expression stays on the old graph");
    List<DsLegacyNode> chaff = List.of(new DsLegacyNode(0, "START", 1, -1, 0), new DsLegacyNode(1, "CHAFF", 2, -1, 0),
        new DsLegacyNode(2, "HOLD", -1, -1, 0));
    DsBlockVmState chaffState = new DsBlockVmState();
    check(vm(chaff, DsSituationSnapshot.cruise(0), chaffState) == DsActionKind.COUNTERMEASURE, "chaff asks once");
    check(vm(chaff, DsSituationSnapshot.cruise(1), chaffState) == null, "chaff holds");
    check(vm(chaff, DsSituationSnapshot.cruise(12), chaffState) == DsActionKind.FLIGHT_MANEUVER, "flight follows the chaff hold");
    DsGraphStep chaffStep = DsLegacyGraph.step(chaff, DsSituationSnapshot.cruise(0), false, -1, Long.MIN_VALUE, "");
    DsGraphStep chaffQuiet = DsLegacyGraph.step(chaff, DsSituationSnapshot.cruise(1), false, chaffStep.cursor, chaffStep.waitUntil, chaffStep.memory);
    check(chaffStep.action == DsActionKind.COUNTERMEASURE && chaffQuiet.action == null, "old chaff also holds 12 ticks");
    List<DsLegacyNode> tail = List.of(new DsLegacyNode(0, "START", 1, -1, 0), new DsLegacyNode(1, "TAIL_GUN", 2, -1, 0),
        new DsLegacyNode(2, "FIRE_CLOSE", -1, -1, 5));
    DsGraphStep tailStep = DsLegacyGraph.step(tail, DsSituationSnapshot.cruise(1), false, -1, Long.MIN_VALUE, "");
    check(vm(tail, DsSituationSnapshot.cruise(1), new DsBlockVmState()) == DsActionKind.BOMB_RELEASE
        && tailStep.action == DsActionKind.BOMB_RELEASE, "tail gun is skipped the same way as the old graph");
    System.out.println("PASS " + n + " p5");
  }
}
"""


def main():
    text = RUNTIME.read_text(encoding="utf-8")
    if "DsLegacyBlocks.compile" not in text:
        raise SystemExit("runtime still always steps a legacy graph")
    work = Path(tempfile.mkdtemp(prefix="ds-p5-"))
    src = work / "P5Test.java"
    src.write_text(HARNESS, encoding="utf-8")
    files = [src, *V2.glob("*.java"), *(V2 / "blocks").glob("*.java")]
    subprocess.run([str(JDK / "javac.exe"), "-encoding", "UTF-8", "-d", str(work), *map(str, files)], check=True)
    subprocess.run([str(JDK / "java.exe"), "-cp", str(work), "P5Test"], check=True)


if __name__ == "__main__":
    main()
