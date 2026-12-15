"""Run one paired test on staged files. The game and original database are never opened."""
import argparse
import hashlib
import os
from pathlib import Path
import shutil
import subprocess

p = argparse.ArgumentParser()
p.add_argument("dh_jar", type=Path)
p.add_argument("classpath", type=Path, help="File containing the Forge development classpath")
p.add_argument("data", type=Path, help="Staged object cache")
p.add_argument("dh", type=Path, help="Staged DH pages")
p.add_argument("output", type=Path, help="Must not exist")
p.add_argument("--java", default="java")
p.add_argument("--base-y", type=int, default=-64)
p.add_argument("--areas", default="-337,-26;-318,-37", help="Page origins for the two 8x8 resident views")
a = p.parse_args()
here = Path(__file__).resolve().parent
root = here.parents[3]
out = a.output.resolve()
if hashlib.sha256(a.dh_jar.read_bytes()).hexdigest() != "e29c5d6a47ce40ec174f96104ac3639605de30e3811b39907de7070feb230cc2":
    raise SystemExit("Use the DH 2.4.5-b fixture build")
if not all((d/"index.txt").is_file() for d in [a.data, a.dh]):
    raise SystemExit("Check staged directories")
out.mkdir(parents=True)
base = "com.yourname.radaraddon.dhground.client."
for mode in ["mesh", "surface"]:
    folder = out/mode
    folder.mkdir()
    sources = sorted(here.glob("*.java"))
    paths = [str(out)]
    args = [str(a.data.resolve()), str(folder)]
    if mode == "surface":
        paths.append(str(a.dh_jar.resolve()))
        sources.append(Path(shutil.copyfile(here/"SurfaceTrial.java.txt", folder/"SurfaceTrial.java")))
        args = [base+"SurfaceTrial", str(a.dh.resolve()), *args, str(a.base_y)]
    else:
        args = [base+"PageTrial", *args, "3"]
    cp = os.pathsep.join(paths + [str(root/"build/classes/java/main"), a.classpath.read_text().strip()])
    subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", str(out),
                    *map(str, sources)], cwd=folder, check=True)
    with (folder/"trial.log").open("wb") as log:
        subprocess.run([a.java, "-ea", "-Xmx1500m", "-XX:ActiveProcessorCount=4",
                        "-Dareas="+a.areas, "-cp", cp, *args], cwd=folder,
                       stdout=log, stderr=subprocess.STDOUT, check=True, timeout=300)
    print((folder/"trial.log").read_text(errors="replace"))
