"""P2: a module id migrates to builtin block text, and each compile is fresh."""
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
V2 = ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/v2"
JDK = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
HARNESS = r"""
import com.yourname.radaraddon.deadlystrike.v2.*;
public class P2Test {
  static int n;
  static void check(boolean v, String m) { n++; if (!v) throw new AssertionError(m); }
  public static void main(String[] args) {
    DsBrainSpec bomber = DsBrainSpec.bomber();
    DsModuleInstance bomb = bomber.instance("bomb");
    check(bomb.params.get("b1") == null, "old brain has no stored text");
    check(bomb.blockText.equals(DsBuiltinBlocks.textForModule("radaraddon:bombing_run")), "module id becomes the builtin program");
    DsCompiledBrain a = DsModuleCompiler.compile(bomber).brain;
    DsCompiledBrain b = DsModuleCompiler.compile(bomber).brain;
    check(a != b && a.contentHash.equals(b.contentHash) && a.plan("bomb") != null, "apply compiles once per call, no static cache");
    DsBrainRuntime rt = new DsBrainRuntime(a);
    DsTargetRef air = new DsTargetRef("minecraft:overworld", "AIR", "A", 2, true, false);
    DsTargetRef ground = new DsTargetRef("minecraft:overworld", "SURFACE", "G", 2, true, false);
    DsSituationSnapshot snap = new DsSituationSnapshot(2, "minecraft:overworld", ground, air, false, false, false, true, true, -1, 0, 0, 0);
    int[] fires = new int[1];
    DsBrainSpec withGun = new DsWorkbenchModel(bomber).addGun(true).spec;
    DsBrainRuntime gun = new DsBrainRuntime(DsModuleCompiler.compile(withGun).brain);
    gun.tick(snap, (p, s) -> {
      if (p.kind == DsActionKind.NOSE_GUN_BURST) { fires[0]++; return DsExecutionReceipt.fired(p, 1); }
      return DsExecutionReceipt.blocked(p, "no");
    });
    check(fires[0] == 1, "approved gun receipt fires");
    DsBrainRuntime denied = new DsBrainRuntime(DsModuleCompiler.compile(withGun).brain);
    denied.tick(snap, (p, s) -> DsExecutionReceipt.blocked(p, "no"));
    check(denied.noseCooldown() == 0, "rejected receipt does not start the cooldown");
    System.out.println("PASS " + n + " p2");
  }
}
"""


def main():
    work = Path(tempfile.mkdtemp(prefix="ds-p2-"))
    src = work / "P2Test.java"
    src.write_text(HARNESS, encoding="utf-8")
    files = [src, *V2.glob("*.java"), *(V2 / "blocks").glob("*.java")]
    subprocess.run([str(JDK / "javac.exe"), "-encoding", "UTF-8", "-d", str(work), *map(str, files)], check=True)
    subprocess.run([str(JDK / "java.exe"), "-cp", str(work), "P2Test"], check=True)


if __name__ == "__main__":
    main()
