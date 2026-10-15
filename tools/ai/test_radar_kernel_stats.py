"""Compile the real RadarKernelStats and check the rolling report."""
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
STATS = ROOT / "src/main/java/com/yourname/radaraddon/sensor/RadarKernelStats.java"
HARNESS = Path(__file__).resolve().parent / "radar_k2" / "RadarK2Stats.java"


def javac_bin(jdk):
    jdk = jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        raise SystemExit("No javac found; supply --jdk pointing to JDK 17 or newer")
    return javac, str(Path(javac).with_name("java" + suffix))


def main():
    jdk = None
    args = sys.argv[1:]
    if args[:1] == ["--jdk"] and len(args) >= 2:
        jdk = args[1]
    javac, java = javac_bin(jdk)
    work = Path(tempfile.mkdtemp(prefix="radar-k2-stats-"))
    try:
        dest = work / "com/yourname/radaraddon/sensor"
        dest.mkdir(parents=True)
        shutil.copyfile(STATS, dest / "RadarKernelStats.java")
        shutil.copyfile(HARNESS, dest / "RadarK2Stats.java")
        subprocess.run(
            [javac, "--release", "17", "-encoding", "UTF-8", "-d", str(work),
             str(dest / "RadarKernelStats.java"), str(dest / "RadarK2Stats.java")],
            check=True,
        )
        proc = subprocess.run(
            [java, "-cp", str(work), "com.yourname.radaraddon.sensor.RadarK2Stats"],
            check=False, capture_output=True,
        )
        sys.stdout.buffer.write(proc.stdout)
        sys.stderr.buffer.write(proc.stderr)
        return proc.returncode
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    raise SystemExit(main())
