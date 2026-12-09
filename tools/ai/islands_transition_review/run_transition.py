#!/usr/bin/env python3
"""Independent design experiment using genuine Minecraft columns and current TERR2 production classes.

The local candidate wrapper models the proposed 64..240 final-density blend. It is explicitly an experiment,
not a substitute implementation test and not the user's unavailable archipelago pack.
"""
import argparse
from pathlib import Path
import subprocess


ROOT = Path(__file__).resolve().parents[3]
HERE = Path(__file__).resolve().parent
PREFIX = ROOT / "src/main/java/com/yourname/radaraddon"
GROUPS = {
    "worldgen/zone": ["ZoneDistanceTable", "ZoneTerrain", "ZoneFieldConstants", "TerrainWorldSnapshot", "TerrainWorldScope"],
    "worldgen/continent": ["ContinentGuide", "ContinentGuideBuilder", "ContinentTerrain", "ContinentShaping", "ContinentField", "GuideMath", "GapFill"],
    "campaign": ["CampaignSingleZone"],
}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--runtime", type=Path, required=True)
    p.add_argument("--output", type=Path, required=True)
    p.add_argument("--source-target", action="store_true")
    p.add_argument("--mode", default="scan")
    args = p.parse_args()
    out = args.output.resolve()
    out.mkdir(parents=True, exist_ok=True)
    classes = out / "classes"
    classes.mkdir(exist_ok=True)
    cp = (args.runtime / "classpath.txt").read_text().strip()
    sources = [str(PREFIX / group / (name + ".java")) for group, names in GROUPS.items() for name in names]
    sources += [str(ROOT / "tools/ai/terr2/ContinentBench.java"), str(HERE / "TransitionExperiment.java")]
    flags = ["-source", "17", "-target", "17", "-Xlint:-options"] if args.source_target else ["--release", "17"]
    compile_command = ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", *flags, "-encoding", "UTF-8", "-proc:none", "-cp", cp, "-d", str(classes), *sources]
    compiled = subprocess.run(compile_command, cwd=ROOT, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (out / "compile.txt").write_text(compiled.stdout)
    print(compiled.stdout, end="", flush=True)
    if compiled.returncode:
        raise SystemExit(compiled.returncode)
    cp = str(classes) + ":" + cp
    (out / "classpath.txt").write_text(cp)
    command = ["java", "-ea", "-Xmx2g", "-XX:ActiveProcessorCount=8", "-cp", cp, "TransitionExperiment", args.mode,
               str(args.runtime / "out12345/guide.bin"), str(out)]
    with (out / "experiment.txt").open("w") as log:
        process = subprocess.Popen(command, cwd=ROOT, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        for line in process.stdout:
            log.write(line)
            log.flush()
            print(line, end="", flush=True)
        code = process.wait()
    raise SystemExit(code)


if __name__ == "__main__":
    main()
