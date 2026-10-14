# Out of AGM range the held lock is released instead of frozen.
import os
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/DsAgmLock.java"
PILOT = ROOT / "src/main/java/com/yourname/radaraddon/ai/FighterAirPilot.java"
JAVA = r"""
import com.yourname.radaraddon.deadlystrike.DsAgmLock;
public class AgmRangeTest {
  static void step(long ship, long target, double range) {
    if (DsAgmLock.releaseOutOfRange(target, range)) DsAgmLock.clear(ship);
    else DsAgmLock.tick(ship, target, 0.0, 100f, 1f, 45f, 3f, 75f);
  }
  public static void main(String[] args) {
    long ship = 11L;
    long target = 13L;
    DsAgmLock.clear(ship);
    if (DsAgmLock.releaseOutOfRange(target, 1200.0)) throw new AssertionError("edge");
    if (!DsAgmLock.releaseOutOfRange(target, 1200.1)) throw new AssertionError("past");
    if (DsAgmLock.releaseOutOfRange(0L, 99999.0)) throw new AssertionError("no target");
    for (int i = 0; i < 80; i++) step(ship, target, 400.0);
    if (!DsAgmLock.held(ship)) throw new AssertionError("in range should lock");
    step(ship, target, 1500.0);
    if (DsAgmLock.held(ship)) throw new AssertionError("out of range froze the lock");
    System.out.println("PASS agm-out-of-range");
  }
}
"""


def javac():
    home = os.environ.get("JAVA_HOME")
    if home:
        exe = Path(home) / "bin" / "javac.exe"
        if exe.exists():
            return str(exe)
    return r"C:\Program Files\BellSoft\LibericaJDK-17\bin\javac.exe"


def main():
    text = PILOT.read_text(encoding="utf-8")
    if "DsAgmLock.releaseOutOfRange" not in text or "DsAgmLock.clear(myId)" not in text:
        raise SystemExit("pilot does not release an out-of-range AGM lock")
    with tempfile.TemporaryDirectory(prefix="c10-range-") as raw:
        root = Path(raw)
        out = root / "out"
        out.mkdir()
        test = root / "AgmRangeTest.java"
        test.write_text(JAVA, encoding="utf-8")
        subprocess.run([javac(), "-encoding", "UTF-8", "-d", str(out), str(SRC), str(test)], check=True)
        java = str(Path(javac()).with_name("java.exe"))
        subprocess.run([java, "-cp", str(out), "AgmRangeTest"], check=True)


if __name__ == "__main__":
    main()
