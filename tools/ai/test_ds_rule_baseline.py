"""Run the production fighter rule baseline. It is not wired to the pilot."""
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/learn/DsRuleBaseline.java"
JAVA = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
HARNESS = r'''
import com.yourname.radaraddon.deadlystrike.learn.DsRuleAction;
import com.yourname.radaraddon.deadlystrike.learn.DsRuleBaseline;
public class DsRuleHarness {
  static int n;
  static void check(boolean v, String m) { if (!v) throw new AssertionError(m); n++; }
  public static void main(String[] args) {
    DsRuleAction[] want = {
      DsRuleAction.CONTINUE,
      DsRuleAction.HOLD_FIRE,
      DsRuleAction.GUN,
      DsRuleAction.BREAK_OFF,
      DsRuleAction.REFORM,
      DsRuleAction.SWITCH_TARGET,
      DsRuleAction.CONTINUE,
      DsRuleAction.CONTINUE
    };
    for (int i = 0; i < want.length; i++) {
      DsRuleAction got = DsRuleBaseline.script(DsRuleBaseline.SCRIPT_SEED, i);
      check(got == want[i], "step " + i);
      check(DsRuleBaseline.script(DsRuleBaseline.SCRIPT_SEED, i) == got, "repeat " + i);
    }
    boolean threw = false;
    try { DsRuleBaseline.script(2, 0); } catch (IllegalArgumentException ex) { threw = true; }
    check(threw, "other seed is not this fixture");
    check(DsRuleBaseline.choose(false, true, true, true, true, true, 400.0) == DsRuleAction.GUN,
      "threat outside break range can still shoot");
    check(DsRuleBaseline.choose(false, true, true, true, true, true, 250.0) == DsRuleAction.GUN,
      "250 is outside the break range");
    check(DsRuleBaseline.choose(false, true, true, true, true, true, 249.9) == DsRuleAction.BREAK_OFF,
      "just inside break range leaves");
    check(DsRuleBaseline.choose(false, false, true, true, true, true, 400.0) == DsRuleAction.GUN, "400 can fire");
    check(DsRuleBaseline.choose(false, false, true, true, true, true, 400.1) == DsRuleAction.CONTINUE, "past 400 does not fire");
    check(DsRuleBaseline.choose(false, false, true, true, true, true, 0.0) == DsRuleAction.GUN, "zero range can fire");
    check(DsRuleBaseline.choose(false, false, true, true, true, true, -1.0) == DsRuleAction.CONTINUE, "negative range does not fire");
    check(DsRuleBaseline.choose(false, true, true, true, true, true, -1.0) == DsRuleAction.CONTINUE, "negative range does not break off");
    check(DsRuleBaseline.choose(false, false, true, true, true, true, Double.NEGATIVE_INFINITY) == DsRuleAction.CONTINUE, "negative infinity does not fire");
    check(DsRuleBaseline.choose(false, false, true, true, true, true, Double.POSITIVE_INFINITY) == DsRuleAction.CONTINUE, "positive infinity does not fire");
    check(DsRuleBaseline.choose(false, false, true, true, true, true, Double.NaN) == DsRuleAction.CONTINUE, "NaN does not fire");
    check(DsRuleBaseline.choose(true, false, true, true, true, true, -1.0) == DsRuleAction.SWITCH_TARGET, "lost target still switches");
    System.out.println("PASS " + n + " ds rule baseline");
  }
}
'''


def main():
    work = Path(tempfile.mkdtemp(prefix="ds-rule-"))
    java = work / "DsRuleHarness.java"
    java.write_text(HARNESS, encoding="utf-8")
    learn = SRC.parent
    subprocess.run([str(JAVA / "javac.exe"), "-encoding", "UTF-8", "-d", str(work), str(java), str(learn / "DsRuleAction.java"), str(SRC)], check=True)
    subprocess.run([str(JAVA / "java.exe"), "-cp", str(work), "DsRuleHarness"], check=True)


if __name__ == "__main__":
    main()
