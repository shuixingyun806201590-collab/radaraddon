"""GV-20: exports the worlds the ground AI benches train on — built by the mod's real road generator (campaign/road + road-tests scenes)
and town generator (campaign/city + city-tests scenes), classified by the game's terrain rules (tools/ai/ground_world/WorldClassify, the
GroundTerrainLevel.classify port) — into a cache folder keyed by a hash of every source they depend on. The benches read the folder
through -Dgw.dir (tools/ai/ground_nav/WorldGrid). Standard library only.

  python tools/ai/ground_worlds.py [--out DIR] [spec ...]   (default specs: WORLDS)
  python tools/ai/ground_worlds.py [--out DIR] --refs       (TOWN_REFS: every town the city checks plan, TK-020)
"""
import concurrent.futures
import hashlib
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
SRC = REPO / "src/main/java/com/yourname/radaraddon"
WORLD = REPO / "tools/ai/ground_world"
# road: field roads (river bridge, ridge tunnel, strait truss sea bridge, hills embankments and cuts); city: a town on real terrain, the capital
WORLDS = ["road:river", "road:ridge", "road:strait", "road:hills", "city:mc-river-hills", "city:capital"]
# CITY-46 / TK-020 (user 11-17: reference ground for the AI's pathfinding training): every town scene the city checks plan, as the
# planner of this tree lays it (v51: streets 15 wall to wall, the main street 19). Not exported by default (the benches use WORLDS).
TOWN_REFS = ["city:plain", "city:hill", "city:coast", "city:riverside", "city:valley", "city:mc-river", "city:mc-river-hills", "city:mc-hills",
             "city:mc-coast", "city:bay", "city:estuary", "city:capital"]
WHEEL = ["TrackCrush", "TrackCrushTier", "TrackCrushBlock", "TrackCrushCandidate", "TrackCrushVerdict", "WheelVec", "WheelBodyState", "WheelFrame", "WheelTuning",
         "WheelKind"]


def sources():
    files = sorted((SRC / "campaign/road").glob("*.java")) + sorted((REPO / "tools/ai/road-tests").glob("*.java"))
    files += sorted((SRC / "campaign/city").glob("*.java")) + sorted((SRC / "campaign/rail").glob("*.java")) + sorted((REPO / "tools/ai/city-tests").glob("*.java"))
    files += sorted((SRC / "campaign/siege").glob("*.java"))   # PL-016 S5: the town's siege seeds in the city meta
    files += sorted(WORLD.glob("*.java")) + [SRC / "ai/ground/nav/GroundColumnFloor.java", SRC / "ai/ground/nav/GroundCell.java"]
    files += [SRC / "vehicle/wheel" / f"{n}.java" for n in WHEEL]
    return files


def inputs():
    """Everything an export depends on: the sources, the town templates, the real terrain samples."""
    extra = sorted((REPO / "src/main/resources/radaraddon/city").glob("*")) + sorted((REPO / "tools/ai/city-tests/terrain").glob("*"))
    return sources() + [p for p in extra if p.is_file()]


def digest(specs):
    h = hashlib.sha1()
    for p in inputs():
        h.update(str(p.relative_to(REPO)).encode())
        h.update(p.read_bytes())
    h.update(" ".join(specs).encode())
    return h.hexdigest()[:16]


def file_name(spec):
    return spec.replace(":", "-")


def tools(jdk=None):
    jdk = jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    return javac, str(Path(javac).with_name("java" + suffix))


def ensure(specs=None, javac=None, java=None, out=None, log=print):
    """The folder holding every spec's NAME.gw / NAME.meta, exported now if the cache for this source hash lacks any."""
    specs = list(specs or WORLDS)
    if javac is None:
        javac, java = tools()
    d = Path(out) if out else Path(tempfile.gettempdir()) / f"radar-gw-{digest(specs)}"
    if all((d / f"{file_name(s)}.gw").is_file() and (d / f"{file_name(s)}.meta").is_file() for s in specs):
        return d
    d.mkdir(parents=True, exist_ok=True)
    classes = d / "classes"
    classes.mkdir(exist_ok=True)
    r = subprocess.run([javac, "--release", "17", "-encoding", "UTF-8", "-nowarn", "-proc:none", "-d", str(classes), *map(str, sources())],
                       capture_output=True, text=True)
    if r.returncode != 0:
        raise RuntimeError("ground_world compile failed:\n" + r.stdout + r.stderr)
    cp = str(classes) + os.pathsep + str(REPO / "src/main/resources")

    def one(spec):
        tmp = d / f"tmp-{file_name(spec)}"
        tmp.mkdir(exist_ok=True)
        p = subprocess.run([java, "-Xss8m", "-Xmx2g", "-cp", cp, "WorldExport", str(tmp), spec], capture_output=True, text=True, cwd=str(REPO))
        if p.returncode != 0 or "DONE" not in p.stdout:
            raise RuntimeError(f"export {spec} failed:\n{p.stdout[-3000:]}\n{p.stderr[-3000:]}")
        for f in tmp.iterdir():
            f.replace(d / f.name)   # whole files only: a bench never sees half an export
        tmp.rmdir()
        return [l for l in p.stdout.splitlines() if l.startswith(("WORLD", "DECK"))]

    workers = max(1, min(len(specs), os.cpu_count() or 2))
    with concurrent.futures.ThreadPoolExecutor(max_workers=workers) as ex:
        for lines in ex.map(one, specs):
            for l in lines:
                if l.startswith("WORLD") or " off 0 " not in l:
                    log("  " + l)
    return d


if __name__ == "__main__":
    args = sys.argv[1:]
    out = None
    if args and args[0] == "--out":
        out, args = args[1], args[2:]
    if args == ["--refs"]:
        args = TOWN_REFS
    print(ensure(args or None, out=out))
