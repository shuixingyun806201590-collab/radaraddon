"""Compile and exercise the actual dependency-free cosmetic smoke budget."""
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest


JAVA_TEST = r"""
import com.yourname.radaraddon.munition.MissileSmokeBudget;
public class SmokeBudgetCheck {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    private static boolean reserve(Object world, long tick, int id, double x, int lifetime) {
        return MissileSmokeBudget.tryReserve(world, tick, id, x, 0, 0, 2, lifetime);
    }
    public static void main(String[] args) {
        Object world = new Object();
        MissileSmokeBudget.setCamera(world, 0, 0, 0);
        check(reserve(world, 100, 1, 0, 10), "initial emission");
        check(!reserve(world, 100, 1, 2, 10), "duplicate tick rejected");
        check(reserve(world, 101, 1, 2, 10), "moving emitter");
        check(reserve(world, 110, 2, 20, 10), "later emitter");
        check(MissileSmokeBudget.reservedAlive() == 4, "exact lifetime release");

        MissileSmokeBudget.clear();
        MissileSmokeBudget.setCamera(world, 0, 0, 0);
        for (int tick = 0; tick < 16; tick++) {
            for (int i = 0; i < 128; i++) {
                check(reserve(world, tick, tick * 128 + i, 0, 200), "bounded burst admitted");
            }
            check(!reserve(world, tick, 3000 + tick, 0, 200), "per-tick cap");
            check(MissileSmokeBudget.generatedThisTick() == 256, "generation accounting");
        }
        check(MissileSmokeBudget.reservedAlive() == 4096, "alive reservation cap");
        check(!reserve(world, 16, 4000, 0, 200), "alive cap rejects additional smoke");
        check(reserve(world, 200, 4001, 0, 200), "expired burst frees capacity");
        check(MissileSmokeBudget.reservedAlive() == 3842, "expiration remains bounded");

        MissileSmokeBudget.clear();
        MissileSmokeBudget.setCamera(world, 0, 0, 0);
        check(!reserve(world, 1, 0, 100, 10), "mid-distance phase staggering");
        check(reserve(world, 2, 0, 100, 10), "mid-distance allowed phase");
        check(!reserve(world, 4, 0, 100, 10), "stationary smoke spacing");
        check(reserve(world, 8, 0, 100, 10), "stationary maximum gap");
        check(!reserve(world, 9, 9, 513, 10), "far smoke skipped");
        check(!reserve(world, 9, 10, Double.NaN, 10), "invalid position rejected");
        check(!reserve(world, 9, 11, 0, 256), "unsupported lifetime rejected");

        Object otherWorld = new Object();
        MissileSmokeBudget.setCamera(otherWorld, 0, 0, 0);
        check(reserve(otherWorld, 9, 0, 0, 10), "world switch reuses entity id safely");
        check(MissileSmokeBudget.reservedAlive() == 2, "world switch clears reservations");
        check(reserve(otherWorld, 1, 0, 0, 10), "clock rollback resets sampling");
        check(MissileSmokeBudget.reservedAlive() == 2, "clock rollback clears reservations");
        check(reserve(otherWorld, 1000, 0, 0, 10), "long gap resumes emitter");
        check(MissileSmokeBudget.reservedAlive() == 2, "long gap clears reservations");
        MissileSmokeBudget.clear();
        check(MissileSmokeBudget.reservedAlive() == 0, "disconnect clears state");
        int admitted = 0;
        for (int tick = 0; tick < 120; tick += 2) {
            for (int emitter = 0; emitter < 100; emitter++) {
                if (MissileSmokeBudget.tryReserve(world, tick, emitter, tick * 2, 0, 0, 1,
                        MissileSmokeBudget.NEWSMOKE2_LIFETIME)) admitted++;
            }
        }
        check(admitted == 4096, "134-tick rocket smoke is bounded over a 120-tick salvo");
        check(MissileSmokeBudget.reservedAlive() == admitted, "no reservation expires before the real smoke");
        MissileSmokeBudget.clear();
        java.util.UUID logical = new java.util.UUID(0, 123);
        check(reserve(world, 0, logical.hashCode(), 0, 134), "native emitter admitted");
        check(MissileSmokeBudget.tryReserve(world, 0, logical, 0, 0, 0, 1, 134), "logical and numeric IDs cannot alias");
        check(!MissileSmokeBudget.tryReserve(world, 0, logical, 3, 0, 0, 1, 134), "same logical ID cannot emit twice");
        MissileSmokeBudget.clear();
        check(MissileSmokeBudget.reserveBurst(world, 13, 4, 360), "large Bread sprites admitted at any phase");
        check(MissileSmokeBudget.reserveBurst(world, 13, 8, 120), "small Bread sprites share admission");
        check(!MissileSmokeBudget.reserveBurst(world, 13, 245, 120), "shared tick cap");
        check(MissileSmokeBudget.reserveBurst(world, 272, 1, 1), "gap over 256 ticks");
        check(MissileSmokeBudget.reservedAlive() == 5, "large animation still reserved");
        check(MissileSmokeBudget.reserveBurst(world, 373, 1, 1), "large expiry");
        check(MissileSmokeBudget.reservedAlive() == 1, "all old sprites released");
        System.out.println("PASS: emission/alive caps, expiry, distance sampling, world reset, invalid input");
    }
}
"""


class MissileSmokeBudgetTest(unittest.TestCase):
    def test_actual_java_budget(self):
        root = Path(__file__).resolve().parents[2]
        javac = shutil.which("javac")
        if not javac:
            candidate = Path(os.environ.get("JAVA_HOME", "")) / "bin" / "javac.exe"
            if candidate.is_file():
                javac = str(candidate)
        if not javac:
            candidate = Path("C:/Program Files/BellSoft/LibericaJDK-17/bin/javac.exe")
            if candidate.is_file():
                javac = str(candidate)
        self.assertIsNotNone(javac, "JDK 17 is required; tests must not silently skip")
        java = str(Path(javac).with_name("java.exe" if os.name == "nt" else "java"))
        package = root / "src/main/java/com/yourname/radaraddon/munition"
        with tempfile.TemporaryDirectory(prefix="radaraddon-smoke-test-") as work:
            test = Path(work) / "SmokeBudgetCheck.java"
            test.write_text(JAVA_TEST, encoding="utf-8")
            compile_result = subprocess.run(
                [javac, "-encoding", "UTF-8", "-d", work,
                 str(package.parent / "debug" / "DebugProbe.java"),
                 str(package.parent / "deadlystrike" / "FoxGuideLog.java"),
                 str(package / "MissileSmokeEmitterState.java"),
                 str(package / "MissileSmokeBudget.java"), str(test)],
                capture_output=True, text=True, timeout=60)
            self.assertEqual(compile_result.returncode, 0, compile_result.stdout + compile_result.stderr)
            run_result = subprocess.run([java, "-cp", work, "SmokeBudgetCheck"],
                                        capture_output=True, text=True, timeout=30)
            self.assertEqual(run_result.returncode, 0, run_result.stdout + run_result.stderr)
            self.assertIn("PASS:", run_result.stdout)


if __name__ == "__main__":
    unittest.main()
