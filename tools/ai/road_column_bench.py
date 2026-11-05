#!/usr/bin/env python3
"""RD-2: measures what one road-planner probe costs in game — a vanilla 1.20.1 overworld noise column — on the real server jar.
Downloads the 1.20.1 server jar + Mojang mappings (piston-data.mojang.com) and ForgeAutoRenamingTool 1.1.2 (maven.minecraftforge.net)
into a cache dir, remaps the jar to Mojang names, compiles tools/ai/road-tests/bench/*.java against it and runs:
  ColumnBench: ms per getBaseHeight(WORLD_SURFACE_WG), getBaseHeight(OCEAN_FLOOR_WG), getBaseColumn + scan (3 rounds)
  ColumnEq:    getBaseColumn scan == the two getBaseHeight calls on 1500 random zone columns (expects "mismatches 0")
Usage: python tools/ai/road_column_bench.py [--cache DIR] [--seed N] [--count N]. Needs network once; single thread, no load."""
import json, pathlib, subprocess, sys, tempfile, urllib.request, zipfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
BENCH = ROOT / "tools/ai/road-tests/bench"
ART = "https://maven.minecraftforge.net/net/minecraftforge/ForgeAutoRenamingTool/1.1.2/ForgeAutoRenamingTool-1.1.2-all.jar"
MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"


def get(url):
    # some mirrors answer 403 to urllib's default User-Agent
    with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "radaraddon-road-bench"}), timeout=120) as r:
        return r.read()


def fetch(url, dest):
    if not dest.exists():
        dest.write_bytes(get(url))
    return dest


def mapped_jar(cache):
    """The 1.20.1 server jar remapped to Mojang names and its libraries, made once in {cache} (needs network the first time).
    Returns (mapped jar, libs dir). Shared with tools/ai/city_felling_check.py."""
    cache.mkdir(parents=True, exist_ok=True)
    mapped = cache / "mapped.jar"
    libs = cache / "libs"
    if not mapped.exists():
        manifest = json.loads(get(MANIFEST))
        version = json.loads(get(next(v["url"] for v in manifest["versions"] if v["id"] == "1.20.1")))
        server = fetch(version["downloads"]["server"]["url"], cache / "server.jar")
        mappings = fetch(version["downloads"]["server_mappings"]["url"], cache / "server.txt")
        art = fetch(ART, cache / "art.jar")
        with zipfile.ZipFile(server) as z:
            for n in z.namelist():
                if n.startswith("META-INF/versions/") or n.startswith("META-INF/libraries/"):
                    z.extract(n, cache / "bundle")
        inner = next((cache / "bundle/META-INF/versions").rglob("server-*.jar"))
        libs.mkdir(exist_ok=True)
        for j in (cache / "bundle/META-INF/libraries").rglob("*.jar"):
            (libs / j.name).write_bytes(j.read_bytes())
        cmd = ["java", "-jar", str(art), "--input", str(inner), "--output", str(mapped), "--map", str(mappings), "--reverse", "--record-fix", "--ann-fix", "--log", str(cache / "art.log")]
        for j in libs.glob("*.jar"):
            cmd += ["--lib", str(j)]
        subprocess.run(cmd, check=True, capture_output=True)
    return mapped, libs


def main() -> int:
    args = sys.argv[1:]
    cache = pathlib.Path(args[args.index("--cache") + 1]) if "--cache" in args else pathlib.Path(tempfile.gettempdir()) / "radaraddon-mc-1.20.1"
    seed = args[args.index("--seed") + 1] if "--seed" in args else "12345"
    count = args[args.index("--count") + 1] if "--count" in args else "3000"
    mapped, libs = mapped_jar(cache)
    cp = ":".join([str(mapped)] + [str(j) for j in libs.glob("*.jar")]) if sys.platform != "win32" else ";".join([str(mapped)] + [str(j) for j in libs.glob("*.jar")])
    out = cache / "bench-classes"
    out.mkdir(exist_ok=True)
    subprocess.run(["javac", "-proc:none", "-nowarn", "-cp", cp, "-d", str(out), *map(str, BENCH.glob("*.java"))], check=True)
    sep = ";" if sys.platform == "win32" else ":"
    rc = subprocess.run(["java", "-cp", cp + sep + str(out), "ColumnBench", seed, count]).returncode
    rc |= subprocess.run(["java", "-cp", cp + sep + str(out), "ColumnEq"]).returncode
    return rc


if __name__ == "__main__":
    sys.exit(main())
