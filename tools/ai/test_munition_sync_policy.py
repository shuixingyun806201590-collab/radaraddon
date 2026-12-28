"""Regression tests for actual network interest boundaries and stale-generation rules."""
from pathlib import Path
import os
import shutil
import subprocess
import tempfile
import unittest

JAVA_TEST = r"""
import com.yourname.radaraddon.munition.runtime.net.MunitionSyncPolicy;
public class MunitionSyncPolicyCheck {
    static void check(boolean result, String name) { if (!result) throw new AssertionError(name); }
    static void interval(double distance, boolean owner, int expected) {
        check(MunitionSyncPolicy.interval(distance*distance, owner) == expected, "range " + distance);
    }
    public static void main(String[] args) {
        interval(0,false,1); interval(200,false,1); interval(256,false,1); interval(256.01,false,2);
        interval(600,false,2); interval(768,false,2); interval(768.01,false,4);
        interval(800,false,4); interval(1200,false,4); interval(2048,false,4); interval(2048.01,false,0);
        interval(2048.01,true,1); interval(8192,true,1); interval(8192.01,true,0);
        check(MunitionSyncPolicy.interval(Double.NaN,false)==0,"reject NaN");
        check(MunitionSyncPolicy.interval(Double.POSITIVE_INFINITY,true)==0,"reject infinity");
        check(MunitionSyncPolicy.interval(-1,false)==0,"reject negative squared distance");
        check(!MunitionSyncPolicy.newer(1,20,1,20),"duplicate snapshot rejected");
        check(!MunitionSyncPolicy.newer(1,19,1,20),"late snapshot rejected");
        check(MunitionSyncPolicy.newer(1,21,1,20),"newer snapshot accepted");
        check(!MunitionSyncPolicy.newer(1,1000,2,20),"old representation cannot overwrite new generation");
        check(MunitionSyncPolicy.newer(3,1,2,20),"new generation supersedes prior representation");
        check(MunitionSyncPolicy.older(1,1000,2,20),"late remove cannot delete new generation");
        check(!MunitionSyncPolicy.older(2,20,2,20),"same-tick termination wins");
        check(!MunitionSyncPolicy.newer(2,20,2,20),"same-tick snapshot cannot revive tombstone");
        System.out.println("PASS interest and generation/tick ordering");
    }
}
"""


class MunitionSyncPolicyTest(unittest.TestCase):
    def test_actual_policy(self):
        root = Path(__file__).resolve().parents[2]
        javac = shutil.which("javac")
        if not javac:
            for candidate in (Path(os.environ.get("JAVA_HOME", "")) / "bin/javac.exe",
                              Path("C:/Program Files/BellSoft/LibericaJDK-17/bin/javac.exe")):
                if candidate.is_file():
                    javac = str(candidate)
                    break
        self.assertIsNotNone(javac, "JDK required; do not silently skip")
        java = str(Path(javac).with_name("java.exe" if os.name == "nt" else "java"))
        source = root / "src/main/java/com/yourname/radaraddon/munition/runtime/net/MunitionSyncPolicy.java"
        with tempfile.TemporaryDirectory(prefix="radaraddon-sync-test-") as work:
            test = Path(work) / "MunitionSyncPolicyCheck.java"
            test.write_text(JAVA_TEST, encoding="utf-8")
            result = subprocess.run([javac, "-encoding", "UTF-8", "-d", work, str(source), str(test)],
                                    capture_output=True, text=True, timeout=60)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            result = subprocess.run([java, "-cp", work, "MunitionSyncPolicyCheck"],
                                    capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            self.assertIn("PASS", result.stdout)


if __name__ == "__main__":
    unittest.main()
