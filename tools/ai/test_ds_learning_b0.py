"""B0 catalog, range schema, and budget. Does not call the pilot."""
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
LEARN = ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/learn"
JAVA = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
HARNESS = r'''
import com.yourname.radaraddon.deadlystrike.learn.*;
public class DsB0Harness {
  static int n;
  static void check(boolean v, String m) { if (!v) throw new AssertionError(m); n++; }
  public static void main(String[] args) {
    check(DsLearnCatalog.all().length == 5, "five traced vehicles");
    check(DsLearnCatalog.get(DsLearnVehicle.FIGHTER).spawnChecked, "B1 nose gun counts actual world admission");
    DsLearnRow ship = DsLearnCatalog.get(DsLearnVehicle.MISSILE_SHIP);
    check("AiMissileShip.tickLevel".equals(ship.controller), "xgetl owner is the missile ship tick");
    check("GroundMissileexplodeProcedure.execute".equals(ship.result), "ground missile result hook");
    check(ship.spawnChecked, "xgetl spawn reads addFreshEntity");
    check(DsLearnCatalog.get(DsLearnVehicle.SURFACE).spawnChecked, "surface fire returns the launch boolean");
    check(!DsLearnRange.known(DsLearnRange.encode(-1.0)), "negative range stays unknown");
    check(Double.isNaN(DsLearnRange.encode(Double.NEGATIVE_INFINITY)), "negative infinity is not zero");
    check(Double.isNaN(DsLearnRange.encode(Double.NaN)), "NaN stays unknown");
    check(DsLearnRange.encode(0.0) == 0.0, "real zero stays zero");
    check(DsLearnRange.encode(400.0) == 400.0, "known range is kept");
    check(DsLearnBudget.admit(80, DsLearnBudget.MAX_VEHICLES) == 64, "vehicle budget caps");
    check(DsLearnBudget.admit(3, DsLearnBudget.MAX_TRACKS) == 3, "small track list is kept");
    check(DsLearnBudget.admit(-1, 8) == 0, "negative ask is refused");
    DsRuleAction far = DsRuleBaseline.choose(false, false, true, true, true, true, DsLearnRange.encode(-1.0));
    check(far == DsRuleAction.CONTINUE, "unknown range does not fire");
    System.out.println("PASS " + n + " ds learning b0");
  }
}
'''


def main():
    work = Path(tempfile.mkdtemp(prefix="ds-b0-"))
    java = work / "DsB0Harness.java"
    java.write_text(HARNESS, encoding="utf-8")
    files = sorted(LEARN.glob("*.java"))
    subprocess.run([str(JAVA / "javac.exe"), "-encoding", "UTF-8", "-d", str(work), str(java), *map(str, files)], check=True)
    subprocess.run([str(JAVA / "java.exe"), "-cp", str(work), "DsB0Harness"], check=True)


if __name__ == "__main__":
    main()
