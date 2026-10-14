# AGM lock must not advance when both radar signals are zero.
import os
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/DsAgmLock.java"
JAVA = r"""
import com.yourname.radaraddon.deadlystrike.DsAgmLock;
public class AgmSignalTest {
  public static void main(String[] args) {
    long ship = 7L;
    long target = 9L;
    DsAgmLock.clear(ship);
    for (int i = 0; i < 400; i++) {
      DsAgmLock.tick(ship, target, 0.0, 0f, 0f, 45f, 3f, 75f);
    }
    if (DsAgmLock.held(ship)) throw new AssertionError("zero signal locked");
    if (DsAgmLock.reason(ship) != DsAgmLock.REASON_NO_SIGNAL) throw new AssertionError("reason");
    DsAgmLock.clear(ship);
    for (int i = 0; i < 80; i++) {
      DsAgmLock.tick(ship, target, 0.0, 100f, 1f, 45f, 3f, 75f);
    }
    if (!DsAgmLock.held(ship)) throw new AssertionError("real signal should lock");
    if (DsAgmLock.reason(ship) != DsAgmLock.REASON_HELD) throw new AssertionError("held reason");
    System.out.println("PASS agm-no-signal");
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


def java():
    return str(Path(javac()).with_name("java.exe"))


def main():
    with tempfile.TemporaryDirectory(prefix="c10-agm-") as raw:
        root = Path(raw)
        out = root / "out"
        out.mkdir()
        test = root / "AgmSignalTest.java"
        test.write_text(JAVA, encoding="utf-8")
        subprocess.run([javac(), "-encoding", "UTF-8", "-d", str(out), str(SRC), str(test)], check=True)
        subprocess.run([java(), "-cp", str(out), "AgmSignalTest"], check=True)


if __name__ == "__main__":
    main()
