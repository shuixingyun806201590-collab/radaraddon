"""Offline V62 planning regression, run from any directory with Python 3 and JDK 17.

Default scenes compare the committed baseline with this worktree, no game classes
or save folders. Radius 360 uses more memory, run separately on an idle machine.
"""
import argparse
import os
from pathlib import Path
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
PACKAGE = "com.yourname.radaraddon.campaign.city"
JAVA = ROOT / "src/main/java"
RESOURCES = ROOT / "src/main/resources"
DEFAULT = ["112:91:coast", "152:93:river", "145:77:hill:38", "161:722:road:51", "176:99:hill:54", "175", "222"]


def check_version(old, out, args):
    source = [str(JAVA)]
    if old:
        overlay = out / "src"
        dest = overlay / PACKAGE.replace(".", "/")
        dest.mkdir(parents=True)
        for name in ("CityPlanner.java", "CityAngled.java"):
            path = JAVA / PACKAGE.replace(".", "/") / name
            (dest / name).write_bytes(subprocess.check_output(
                ["git", "show", args.baseline + ":" + path.relative_to(ROOT).as_posix()], cwd=ROOT))
        source.insert(0, str(overlay))
    compiler = ["javac", "-J-Xmx340m", "-J-XX:ActiveProcessorCount=2", "-proc:none",
                "-encoding", "UTF-8", "-sourcepath", os.pathsep.join(source), "-d", out, HERE / "PlanBench.java"]
    if not old:
        compiler.append(HERE / "YardRouteCheck.java")
    subprocess.run(compiler, check=True, cwd=ROOT)
    java = ["java", "-Xmx" + str(args.heap) + "m", f"-XX:ActiveProcessorCount={3 if args.heap>350 else 2}", "-XX:+UseSerialGC",
            "-DincludeLog=true", "-cp", os.pathsep.join((str(out), str(RESOURCES)))]
    if not old:
        subprocess.run([*java, PACKAGE + ".YardRouteCheck"], check=True, cwd=ROOT)
    proc = subprocess.run([*java, PACKAGE + ".PlanBench", *args.scenes], check=True, cwd=ROOT,
                          stdout=subprocess.PIPE, text=True)
    print("baseline" if old else "working tree", proc.stdout, sep="\n", flush=True)
    return [s.split(" allocatedMiB=")[0] for s in proc.stdout.splitlines() if " hash=" in s]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline", default="9346068c7c6b")
    parser.add_argument("--heap", type=int, default=340)
    parser.add_argument("scenes", nargs="*", default=DEFAULT, metavar="radius[:seed[:terrain[:version]]]")
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="plan-", dir=HERE) as tmp:
        before = check_version(True, Path(tmp) / "old", args)
        after = check_version(False, Path(tmp) / "new", args)
        if len(after) != len(args.scenes) or before != after:
            raise SystemExit("Order or scene mismatch")
    print("PASS", len(after), "plans")


if __name__ == "__main__":
    main()
