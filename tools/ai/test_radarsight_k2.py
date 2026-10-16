"""/radarsight terrain return vs K2 clutter rays.

Compiles the real sensor package with tools/ai/radar_k2/RadarSightK2.java and checks that
RadarKernelWork.firstReturn hits exactly where the K2 clutter ray (same ClutterRayPlan
distances, same hit test, hit at maxRange dropped) hits, per azimuth bin and planned
elevation, and that this agrees with the first clutter bin of the real query frame.

Demo: the same harness against RadarKernelWork at OLD_REV (fixed 96 equal steps) must fail.
Pass --no-demo to skip it (no git needed then).
"""
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SENSOR = ROOT / "src/main/java/com/yourname/radaraddon/sensor"
SEAL = ROOT / "src/main/java/com/yourname/radaraddon/seal/SealLoad.java"
HARNESS = Path(__file__).resolve().parent / "radar_k2" / "RadarSightK2.java"
WORK_PATH = "src/main/java/com/yourname/radaraddon/sensor/RadarKernelWork.java"
OLD_REV = "8fcc5bf"
MAIN = "com.yourname.radaraddon.sensor.RadarSightK2"


def tool(name):
    """--jdk, then JAVA_HOME, then PATH; with or without .exe."""
    jdk = None
    if "--jdk" in sys.argv:
        jdk = sys.argv[sys.argv.index("--jdk") + 1]
    jdk = jdk or os.environ.get("JAVA_HOME")
    if jdk:
        for cand in (name, name + ".exe"):
            path = Path(jdk) / "bin" / cand
            if path.exists():
                return str(path)
    found = shutil.which(name)
    if found:
        return found
    raise SystemExit("No " + name + " found; pass --jdk <JDK 17> or set JAVA_HOME")


def build(javac, dest, work_bytes):
    sensor = dest / "com/yourname/radaraddon/sensor"
    seal = dest / "com/yourname/radaraddon/seal"
    sensor.mkdir(parents=True)
    seal.mkdir(parents=True)
    files = []
    for src in sorted(SENSOR.glob("*.java")):
        target = sensor / src.name
        if src.name == "RadarKernelWork.java" and work_bytes is not None:
            target.write_bytes(work_bytes)
        else:
            shutil.copyfile(src, target)
        files.append(target)
    seal_target = seal / "SealLoad.java"
    shutil.copyfile(SEAL, seal_target)
    files.append(seal_target)
    subprocess.run(
        [javac, "--release", "17", "-encoding", "UTF-8", "-d", str(dest), *map(str, files), str(HARNESS)],
        check=True,
    )


def run(java, dest, title):
    proc = subprocess.run([java, "-cp", str(dest), MAIN], capture_output=True)
    print("--- " + title + " exit " + str(proc.returncode))
    out = proc.stdout.decode("utf-8", "replace")
    print(out.rstrip())
    err = "\n".join(
        line for line in proc.stderr.decode("utf-8", "replace").splitlines()
        if not line.startswith("Picked up JAVA_TOOL_OPTIONS")
    )
    if err.strip():
        print(err.rstrip())
    return proc.returncode, out


def main():
    javac = tool("javac")
    java = tool("java")
    demo = "--no-demo" not in sys.argv
    dirs = []
    try:
        new_dir = Path(tempfile.mkdtemp(prefix="radarsight-k2-new-"))
        dirs.append(new_dir)
        build(javac, new_dir, None)
        code, out = run(java, new_dir, "current RadarKernelWork")
        ok = code == 0 and "PASS radarsight-k2" in out
        if demo:
            old_work = subprocess.check_output(["git", "show", OLD_REV + ":" + WORK_PATH], cwd=ROOT)
            if b"96, step" not in old_work:
                print("demo base " + OLD_REV + " is not the fixed 96-step firstReturn")
                return 1
            old_dir = Path(tempfile.mkdtemp(prefix="radarsight-k2-old-"))
            dirs.append(old_dir)
            build(javac, old_dir, old_work)
            old_code, old_out = run(java, old_dir, OLD_REV + " RadarKernelWork (firstReturn fixed 96 steps)")
            if old_code == 0 or "FAIL radarsight-k2" not in old_out:
                print("demo: the fixed 96-step firstReturn was expected to fail")
                ok = False
            else:
                print("demo ok: fixed 96-step firstReturn fails the alignment checks")
        if not ok:
            return 1
        print("PASS radarsight k2 alignment")
        return 0
    finally:
        for d in dirs:
            shutil.rmtree(d, ignore_errors=True)


if __name__ == "__main__":
    raise SystemExit(main())
