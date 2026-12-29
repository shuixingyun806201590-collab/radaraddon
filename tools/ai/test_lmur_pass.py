"""Compile the two production SurfacePass classes in isolation. No Forge or world.

Run: python tools/ai/test_lmur_pass.py [--jdk <JDK directory>]
"""
import argparse
import os
from pathlib import Path
import subprocess
import tempfile

GUIDANCE = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon/guidance"
PROBE = r"""
import com.yourname.radaraddon.guidance.SurfacePass;
import com.yourname.radaraddon.guidance.SurfacePassSnap;
import static com.yourname.radaraddon.guidance.SurfacePassSnap.*;

public final class LmurPassProbe {
    private static int checks;

    private static void check(String label, boolean pass) {
        if (!pass) throw new AssertionError(label);
        checks++;
        System.out.println("OK " + label);
    }

    private static void tick(SurfacePassSnap s, long now, double distance, double angle) {
        SurfacePass.advance(s, now, 30, false, true, 11, distance, Math.toRadians(angle), 2.3, 175, true);
    }

    private static SurfacePassSnap approachingLimit() {
        SurfacePassSnap s = new SurfacePassSnap();
        tick(s, 10, 3, 0);
        tick(s, 11, 5, 95);
        tick(s, 12, 6, 95);
        tick(s, 13, 7, 95);
        return s;
    }

    public static void main(String[] args) {
        SurfacePassSnap s = approachingLimit();
        check("three samples keep lock", s.phase == TERMINAL && s.recede == 3);
        tick(s, 13, 10, 150);
        check("repeat tick changes neither count nor previous distance",
              s.phase == TERMINAL && s.recede == 3 && s.previousDist == 7);
        tick(s, 14, 8, 95);
        check("four increasing samples past 90 degrees trip LMUR", s.phase == MISSED);
        tick(s, 15, 1, 0);
        check("no second turn on the same target", s.phase == MISSED);
        SurfacePass.advance(s, 16, 30, false, true, 12, 6, 0, 2.3, 175, true);
        check("new target after miss has independent minimum",
              s.phase == TERMINAL && s.recede == 0 && s.targetId == 12 && s.minDist == 6);

        for (double distance : new double[]{7, 6.99, 4.5, 2}) {
            s = approachingLimit();
            tick(s, 14, distance, 140);
            check("flat, closing, padded or closer sample resets streak at " + distance,
                  s.phase == TERMINAL && s.recede == 0);
        }
        check("new closest point replaces old minimum", s.minDist == 2);
        s = approachingLimit();
        tick(s, 15, 8, 140);
        check("missing tick breaks streak", s.phase == TERMINAL && s.recede == 0);
        s = approachingLimit();
        SurfacePass.advance(s, 14, 30, false, false, 11, 8, Math.PI, 2.3, 175, true);
        check("lost lock breaks streak", s.phase == TERMINAL && s.recede == 0);
        s = approachingLimit();
        tick(s, 14, 8, 90);
        check("exactly 90 degrees is not rearward", s.phase == TERMINAL);
        s = approachingLimit();
        tick(s, 14, 15, 170);
        check("room to turn prevents miss", s.phase == TERMINAL);

        s = new SurfacePassSnap();
        SurfacePass.advance(s, 1, 11, false, true, 11, 3, 0, 2.3, 175, true);
        SurfacePass.advance(s, 2, 12, true, true, 11, 4, 0, 2.3, 175, true);
        tick(s, 3, 121, 0);
        check("grace, initial shaping and distant samples stay midcourse", s.phase == MID);
        tick(s, 4, 120, 0);
        check("terminal range boundary", s.phase == TERMINAL && s.minDist == 120);

        // Exercise the old overload directly, including the pre-existing
        // accumulated-count behavior on non-increasing ranges above its pad.
        s = new SurfacePassSnap();
        SurfacePass.advance(s, 10, 30, false, true, 11, 3, 0, 2.3, 175);
        for (int i = 11; i <= 14; i++)
            SurfacePass.advance(s, i, 30, false, true, 11, 6, Math.toRadians(95), 2.3, 175);
        check("legacy 95 degree and plateau behavior", s.phase == TERMINAL && s.recede == 4);
        SurfacePass.advance(s, 15, 30, false, true, 11, 6, Math.toRadians(101), 2.3, 175);
        check("legacy rear gate still trips past 100 degrees", s.phase == MISSED);

        s = approachingLimit();
        SurfacePass.advance(s, 14, 30, false, true, 12, 8, Math.PI, 2.3, 175, true);
        check("switch during terminal does not carry over the old streak",
              s.phase == TERMINAL && s.recede == 0 && s.minDist == 8 && s.targetId == 12);
        System.out.println("LMUR SurfacePass: " + checks + " checks passed");
    }
}
"""


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", type=Path, default=os.getenv("JAVA_HOME"))
    jdk = parser.parse_args().jdk

    def executable(name):
        return str(jdk / "bin" / name) if jdk else name

    with tempfile.TemporaryDirectory(prefix="lmur-pass-") as tmp:
        probe = Path(tmp) / "LmurPassProbe.java"
        probe.write_text(PROBE, encoding="utf-8")
        subprocess.run([executable("javac"), "--release", "17", "-encoding", "UTF-8",
                        "-d", tmp, GUIDANCE / "SurfacePass.java", GUIDANCE / "SurfacePassSnap.java", probe],
                       check=True)
        subprocess.run([executable("java"), "-cp", tmp, "LmurPassProbe"], check=True)


if __name__ == "__main__":
    main()
