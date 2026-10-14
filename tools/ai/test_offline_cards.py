"""Pile tests: fixed flight-ticket radius, delayed release, salvo counts, sensor hold."""
import os
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = Path(os.environ["JAVA_HOME"]) / "bin" if os.environ.get("JAVA_HOME") else Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
FILES = [
    SRC / "WeaponFlightTicketMath.java",
    SRC / "guidance/aam/AamSalvoBook.java",
    SRC / "sensor/ClutterSample.java",
    SRC / "sensor/IlluminateKind.java",
    SRC / "sensor/IlluminatePulse.java",
    SRC / "sensor/RadarFrame.java",
    SRC / "sensor/RadarQuery.java",
    SRC / "sensor/RadarQueryMode.java",
    SRC / "sensor/RadarSpan.java",
    SRC / "sensor/SensorAabbFaces.java",
    SRC / "sensor/SensorBody.java",
    SRC / "sensor/SensorDisplayField.java",
    SRC / "sensor/SensorFace.java",
    SRC / "sensor/SensorHeldSpan.java",
    SRC / "sensor/SensorMath.java",
    SRC / "sensor/SensorQuality.java",
]
NEEDLES = [
    (SRC / "WeaponFlightChunkSupport.java", "src.addRegionTicket(TICKET, center, r, center, true);"),
    (SRC / "WeaponFlightChunkSupport.java", "WeaponFlightTicketMath.releaseAt(now)"),
    (SRC / "radar/SensorScanOps.java", "be.sensorField().merge(raw, sl.getGameTime())"),
    (SRC / "client/screen/SearchRadarScreen.java", "由馈源决定"),
    (SRC / "client/screen/TrackingRadarScreen.java", "由馈源决定"),
    (SRC / "guidance/aam/AamSalvoCoordinator.java", "RemovalReason.KILLED"),
    (SRC / "munition/runtime/MunitionEvents.java", "AmmoChunkLeases.report"),
]

HARNESS = r"""
import com.yourname.radaraddon.WeaponFlightTicketMath;
import com.yourname.radaraddon.guidance.aam.AamSalvoBook;
import com.yourname.radaraddon.sensor.RadarFrame;
import com.yourname.radaraddon.sensor.RadarSpan;
import com.yourname.radaraddon.sensor.SensorDisplayField;
import java.util.List;
import java.util.UUID;
public class OfflineHarness {
  static int n;
  static void check(boolean ok, String label) { if (!ok) throw new AssertionError(label); n++; }
  public static void main(String[] args) {
    check(WeaponFlightTicketMath.radius(0, 0, false) == 4, "slow missile keeps radius 4");
    check(WeaponFlightTicketMath.radius(80, 0, false) == 4, "fast missile does not shrink the ticket");
    check(WeaponFlightTicketMath.radius(80, 0, true) == 2, "bombs stay at radius 2");
    long at = WeaponFlightTicketMath.releaseAt(10);
    check(at == 30, "old ticket waits 20 ticks");
    check(!WeaponFlightTicketMath.due(29, at) && WeaponFlightTicketMath.due(30, at),
        "the old ticket drops on the due tick, not before");

    AamSalvoBook.reset();
    UUID a = UUID.fromString("00000000-0000-0000-0000-000000000001");
    UUID b = UUID.fromString("00000000-0000-0000-0000-000000000002");
    check(AamSalvoBook.note("overworld|9", a) == 0, "first shot is index 0");
    check(AamSalvoBook.note("overworld|9", b) == 1, "second shot is index 1");
    check(AamSalvoBook.active("overworld|9") == 2, "both shots count");
    AamSalvoBook.done(a);
    check(AamSalvoBook.active("overworld|9") == 1, "a finished shot releases its count");
    AamSalvoBook.done(a);
    check(AamSalvoBook.active("overworld|9") == 1, "releasing twice does not go negative");
    AamSalvoBook.clearPrefix("overworld");
    check(AamSalvoBook.active("overworld|9") == 0, "dimension unload clears the book");

    SensorDisplayField field = new SensorDisplayField();
    RadarSpan span = new RadarSpan(7L, 0, 1, 10, 20, 1, 1, 0, 80, 0, 0, 0, 0, 1, 1, 1, 1,
        "ship", false, true, false);
    RadarFrame fresh = new RadarFrame(List.of(span), List.of(), null, List.of());
    check(field.merge(fresh, 0).spanOf(7L) != null, "a contact is held");
    check(field.merge(RadarFrame.empty(), 80).spanOf(7L) != null, "eighty game ticks still hold it");
    check(field.merge(RadarFrame.empty(), 81).spanOf(7L) == null, "the hold ends on game time, not wall time");
    System.out.println("offline checks " + n);
  }
}
"""


def source_checks():
    support = (SRC / "WeaponFlightChunkSupport.java").read_text(encoding="utf-8")
    add_at = support.find("src.addRegionTicket(TICKET, center, r, center, true);")
    delay_at = support.find("scheduleDelay(level, t, previous, previousRadius")
    if add_at < 0 or delay_at < 0 or add_at > delay_at:
        raise SystemExit("new ticket is not added before the old one is scheduled")
    scan = (SRC / "radar/SensorScanOps.java").read_text(encoding="utf-8")
    if "currentTimeMillis()" in scan:
        raise SystemExit("SensorScanOps still merges on the wall clock")
    for path, needle in NEEDLES:
        if needle not in path.read_text(encoding="utf-8"):
            raise SystemExit(f"{path.name} missing {needle}")
    print("source checks ok")


def main():
    source_checks()
    with tempfile.TemporaryDirectory() as tmp:
        harness = Path(tmp) / "OfflineHarness.java"
        harness.write_text(HARNESS, encoding="utf-8")
        cmd = [str(JAVA / "javac.exe"), "-encoding", "UTF-8", "-d", tmp, *map(str, FILES), str(harness)]
        subprocess.run(cmd, check=True)
        subprocess.run([str(JAVA / "java.exe"), "-cp", tmp, "OfflineHarness"], check=True)


if __name__ == "__main__":
    main()
