"""P3: mount cooldown survives a new brain, and a surface task still asks to move."""
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
V2 = ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/v2"
BRAIN = ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/DsShipBrain.java"
JDK = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
HARNESS = r"""
import com.yourname.radaraddon.deadlystrike.v2.*;
public class P3Test {
  static int n;
  static void check(boolean v, String m) { n++; if (!v) throw new AssertionError(m); }
  public static void main(String[] args) {
    DsMountStock.clear();
    DsBrainSpec spec = new DsWorkbenchModel(DsBrainSpec.bomber()).addGun(true).spec;
    DsBrainRuntime first = new DsBrainRuntime(DsModuleCompiler.compile(spec).brain);
    DsTargetRef air = new DsTargetRef("minecraft:overworld", "AIR", "A", 4, true, false);
    DsTargetRef ground = new DsTargetRef("minecraft:overworld", "SURFACE", "G", 4, true, false);
    DsSituationSnapshot aligned = new DsSituationSnapshot(4, "minecraft:overworld", ground, air, false, false, false, true, true, -1, 0, 0, 0);
    int[] fires = new int[1];
    DsUnitAdapter act = (p, s) -> {
      if (p.kind == DsActionKind.NOSE_GUN_BURST) { fires[0]++; return DsExecutionReceipt.fired(p, 1); }
      return DsExecutionReceipt.accepted(p);
    };
    DsUnitController.tick(9L, first, aligned, act);
    check(fires[0] == 1, "first brain fires");
    int cooled = DsMountStock.read(9L, "NOSE_GUN")[0];
    check(cooled > 0, "cooldown is stored by ship and mount");
    DsBrainRuntime rebuilt = new DsBrainRuntime(DsModuleCompiler.compile(spec).brain);
    DsSituationSnapshot next = new DsSituationSnapshot(5, "minecraft:overworld", ground, air, false, false, false, true, true, -1, 0, 0, 0);
    DsUnitController.tick(9L, rebuilt, next, act);
    check(fires[0] == 1 && rebuilt.noseCooldown() > 0, "a new brain keeps the mount cooldown");
    boolean[] moved = new boolean[1];
    DsUnitAdapter surface = (p, s) -> {
      if (p.resources.contains("LOCOMOTION")) moved[0] = true;
      return DsExecutionReceipt.accepted(p);
    };
    DsBrainRuntime bomb = new DsBrainRuntime(DsModuleCompiler.compile(DsBrainSpec.bomber()).brain);
    DsUnitController.tick(3L, bomb, DsSituationSnapshot.cruise(8), surface);
    check(moved[0], "surface task asks the adapter to move");
    System.out.println("PASS " + n + " p3");
  }
}
"""


def main():
    text = BRAIN.read_text(encoding="utf-8")
    if "DsUnitController.tick" not in text or "DsSurfaceDriver" not in text:
        raise SystemExit("surface brain does not drive a V2 ship")
    work = Path(tempfile.mkdtemp(prefix="ds-p3-"))
    src = work / "P3Test.java"
    src.write_text(HARNESS, encoding="utf-8")
    files = [src, *V2.glob("*.java"), *(V2 / "blocks").glob("*.java")]
    subprocess.run([str(JDK / "javac.exe"), "-encoding", "UTF-8", "-d", str(work), *map(str, files)], check=True)
    subprocess.run([str(JDK / "java.exe"), "-cp", str(work), "P3Test"], check=True)


if __name__ == "__main__":
    main()
