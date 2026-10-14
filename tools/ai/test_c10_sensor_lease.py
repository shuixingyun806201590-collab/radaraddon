# AI radar leases expire, and the scan gate consults them without dropping the old watchers.
import os
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/radar/SensorAiLease.java"
GATE = ROOT / "src/main/java/com/yourname/radaraddon/radar/SensorTickGate.java"
PILOT = ROOT / "src/main/java/com/yourname/radaraddon/ai/FighterAirPilot.java"
BRAIN = ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/DsShipBrain.java"
CACHE = ROOT / "src/main/java/com/yourname/radaraddon/vs2/VsShipCache.java"
SETTLE = ROOT / "src/main/java/com/yourname/radaraddon/block/entity/TrackingRadarBlockEntity.java"
JAVA = r"""
import com.yourname.radaraddon.radar.SensorAiLease;
public class LeaseTest {
  public static void main(String[] args) {
    long ship = 21L;
    SensorAiLease.release(ship);
    if (SensorAiLease.active(ship, 0L)) throw new AssertionError("empty");
    SensorAiLease.grant(ship, 10L);
    if (!SensorAiLease.active(ship, 10L)) throw new AssertionError("fresh");
    if (!SensorAiLease.active(ship, 109L)) throw new AssertionError("inside ttl");
    if (SensorAiLease.active(ship, 110L)) throw new AssertionError("expired");
    SensorAiLease.grant(ship, 200L);
    SensorAiLease.release(ship);
    if (SensorAiLease.active(ship, 200L)) throw new AssertionError("released");
    System.out.println("PASS ai-radar-lease");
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


def need(path: Path, needle: str):
    text = path.read_text(encoding="utf-8")
    if needle not in text:
        raise SystemExit(f"{path.name} missing {needle}")


def main():
    need(GATE, "SensorAiLease.active")
    need(GATE, "anyPlayerNear")
    need(GATE, "SensorIdlePower.airborneHudOrUse")
    need(GATE, "SensorIdlePower.fcrHudOrUse")
    need(PILOT, "SensorAiLease.grant")
    need(BRAIN, "SensorAiLease.grant")
    need(CACHE, "SensorAiLease.release")
    if "SETTLE_DURATION = 100" not in SETTLE.read_text(encoding="utf-8"):
        raise SystemExit("settle duration was changed")
    with tempfile.TemporaryDirectory(prefix="c10-lease-") as raw:
        root = Path(raw)
        out = root / "out"
        out.mkdir()
        test = root / "LeaseTest.java"
        test.write_text(JAVA, encoding="utf-8")
        subprocess.run([javac(), "-encoding", "UTF-8", "-d", str(out), str(SRC), str(test)], check=True)
        java = str(Path(javac()).with_name("java.exe"))
        subprocess.run([java, "-cp", str(out), "LeaseTest"], check=True)


if __name__ == "__main__":
    main()
