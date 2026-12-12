"""Run actual production scheduler, comparing all default calls with the pinned pre-change source.

The legacy focused negative control only adds a delegating overload to the old scheduler;
it keeps the old 200 ms behavior and must fail the new central-view latency requirement.
"""
from pathlib import Path
import os
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
EO = ROOT / "src/main/java/com/yourname/radaraddon/client/eo"
PINNED = "1107b1d137c9800cb276cf98810cf140c57dc976"


def main():
    javac = os.environ.get("RADAR_JAVAC") or shutil.which("javac")
    assert javac, "JDK required"
    java = str(Path(javac).with_name("java.exe" if javac.endswith(".exe") else "java"))
    legacy = subprocess.check_output(["git", "show", PINNED], cwd=ROOT, text=True)
    legacy_name = legacy.replace("class EoSubviewSchedule", "class LegacySubviewSchedule")
    with tempfile.TemporaryDirectory(prefix="eo-feed-budget-") as directory:
        work = Path(directory)
        old = work / "LegacySubviewSchedule.java"
        old.write_text(legacy_name, encoding="utf-8")
        harness = Path(__file__).with_name("FeedBudgetChecks.java")
        sources = [str(EO / "EoSubviewRequest.java"), str(EO / "EoSubviewSchedule.java"), str(old), str(harness)]
        subprocess.run([javac, "--release", "17", "-encoding", "UTF-8", "-d", str(work / "current"), *sources], check=True)
        subprocess.run([java, "-cp", str(work / "current"), "com.yourname.radaraddon.client.eo.FeedBudgetChecks"], check=True)

        old_api = legacy.replace("public long granted, deferred, totalNanos;",
                "public long granted, deferred, totalNanos;\n"
                "    public boolean claim(String id,int priority,long now,boolean focused){return claim(id,priority,now);}")
        adapted = work / "EoSubviewSchedule.java"
        adapted.write_text(old_api, encoding="utf-8")
        sources[1] = str(adapted)
        subprocess.run([javac, "--release", "17", "-encoding", "UTF-8", "-d", str(work / "legacy"), *sources], check=True)
        negative = subprocess.run([java, "-cp", str(work / "legacy"), "com.yourname.radaraddon.client.eo.FeedBudgetChecks", "focused-only"], capture_output=True, text=True)
        assert negative.returncode != 0 and "central grant at boundary" in negative.stderr, negative.stdout + negative.stderr
        print("PASS legacy negative control: old source fails 50 ms central response (200 ms floor)")


if __name__ == "__main__":
    main()
