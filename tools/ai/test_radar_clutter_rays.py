"""Clutter-ray checks. Shows the old kernel failing the ring, then checks the new one."""
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SENSOR = ROOT / "src/main/java/com/yourname/radaraddon/sensor"
SEAL = ROOT / "src/main/java/com/yourname/radaraddon/seal/SealLoad.java"
HERE = Path(__file__).resolve().parent / "radar_k2"
OLD_REV = "b1008b4"


def javac_bin(jdk):
    jdk = jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        raise SystemExit("No javac found; supply --jdk pointing to JDK 17 or newer")
    return javac, str(Path(javac).with_name("java" + suffix))


def copy_sensor(dest, work_bytes):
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
    return files


def compile_dir(javac, dest, sources, extra):
    subprocess.run(
        [javac, "--release", "17", "-encoding", "UTF-8", "-d", str(dest), *map(str, sources), *map(str, extra)],
        check=True,
    )


def run(java, classpath, main, args):
    return subprocess.run(
        [java, "-cp", classpath, main, *args],
        check=False, capture_output=True,
    )


def show(title, proc):
    print("--- " + title + " exit " + str(proc.returncode))
    sys.stdout.buffer.write(proc.stdout)
    if proc.stderr:
        sys.stdout.buffer.write(proc.stderr)
    if not proc.stdout.endswith(b"\n"):
        print()


def main():
    jdk = None
    args = sys.argv[1:]
    if args[:1] == ["--jdk"] and len(args) >= 2:
        jdk = args[1]
    javac, java = javac_bin(jdk)
    old_work = subprocess.check_output(
        ["git", "show", OLD_REV + ":src/main/java/com/yourname/radaraddon/sensor/RadarKernelWork.java"]
    )
    old_dir = Path(tempfile.mkdtemp(prefix="radar-k2-old-"))
    new_dir = Path(tempfile.mkdtemp(prefix="radar-k2-new-"))
    dual_dir = Path(tempfile.mkdtemp(prefix="radar-k2-dual-"))
    try:
        old_sources = copy_sensor(old_dir, old_work)
        new_sources = copy_sensor(new_dir, None)
        ring = HERE / "RadarK2Ring.java"
        plan = HERE / "RadarK2Plan.java"
        compile_dir(javac, old_dir, old_sources, [ring])
        compile_dir(javac, new_dir, new_sources, [ring, plan])
        subprocess.run(
            [javac, "--release", "17", "-encoding", "UTF-8", "-d", str(dual_dir), str(HERE / "RadarK2Dual.java")],
            check=True,
        )
        old_ring = run(java, str(old_dir), "com.yourname.radaraddon.sensor.RadarK2Ring", ["ring"])
        show("b1008b4 ring", old_ring)
        if old_ring.returncode == 0:
            print("old kernel was expected to fail the ring")
            return 1
        new_ring = run(java, str(new_dir), "com.yourname.radaraddon.sensor.RadarK2Ring", ["ring"])
        show("new ring", new_ring)
        steps = run(java, str(new_dir), "com.yourname.radaraddon.sensor.RadarK2Ring", ["steps"])
        show("max step", steps)
        new_plan = run(java, str(new_dir), "com.yourname.radaraddon.sensor.RadarK2Plan", [])
        show("new plan", new_plan)
        dual = run(java, str(dual_dir), "RadarK2Dual", [str(old_dir), str(new_dir)])
        show("same-process timing", dual)
        ring_text = new_ring.stdout.decode("utf-8", "replace")
        old_hit = hit_of(dual.stdout, b"OLD")
        new_hit = hit_of(dual.stdout, b"NEW")
        delta = None
        if old_hit is not None and new_hit is not None:
            delta = abs(old_hit - new_hit)
            print("near old", old_hit, "new", new_hit, "delta", delta)
        else:
            print("missing near-hit distances")
        failed = False
        if new_ring.returncode != 0 or "PASS 2a" not in ring_text:
            failed = True
        if "PASS 2b" not in ring_text or "FAIL 2b" in ring_text:
            print("2b FAIL")
            failed = True
        if steps.returncode != 0 or new_plan.returncode != 0 or dual.returncode != 0:
            failed = True
        if delta is None or delta > 16.0:
            if delta is not None:
                print("near hit moved by more than one base step")
            failed = True
        if failed:
            return 1
        print("PASS clutter")
        return 0
    finally:
        shutil.rmtree(old_dir, ignore_errors=True)
        shutil.rmtree(new_dir, ignore_errors=True)
        shutil.rmtree(dual_dir, ignore_errors=True)


def hit_of(blob, label):
    text = blob.decode("utf-8", "replace")
    part = text.split(label.decode())[-1]
    for line in part.splitlines():
        if line.startswith("hit="):
            return float(line.split("=", 1)[1])
    return None


if __name__ == "__main__":
    raise SystemExit(main())
