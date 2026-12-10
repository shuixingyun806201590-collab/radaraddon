#!/usr/bin/env python3
"""Production pond safety + bounded dependency controller + actual preparation queue; async chunk completion is a fixture."""
import argparse
import importlib.util
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[3]
HERE = Path(__file__).resolve().parent


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runtime", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    output = args.output.resolve(); output.mkdir(parents=True, exist_ok=True)
    fixture = output / "fixtures"; classes = output / "classes"; classes.mkdir(exist_ok=True)
    spec = importlib.util.spec_from_file_location("pond_boundaries", ROOT / "tools/ai/city_pond_review/run.py")
    module = importlib.util.module_from_spec(spec); spec.loader.exec_module(module)
    for relative, content in module.FIXTURES.items():
        path = fixture / relative; path.parent.mkdir(parents=True, exist_ok=True); path.write_text(content)
    campaign = ROOT / "src/main/java/com/yourname/radaraddon/campaign"
    ground = ROOT / "src/main/java/com/yourname/radaraddon/dhground"
    source = [*campaign.glob("city/CityPond*.java"), *campaign.glob("CampaignCityPond*.java"), campaign / "CampaignCityWork.java"]
    source += [ground / ("DhGroundObjectPrepare" + name + ".java") for name in ("Backend", "Key", "Entry", "Queue")]
    source += [HERE / "CityPondRemoteChecks.java", *fixture.rglob("*.java")]
    cp = (args.runtime.resolve() / "classpath.txt").read_text().strip()
    commands = [
        ("compile", ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17", "-Xlint:-options", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", str(classes), *map(str, source)]),
        ("checks", ["java", "-ea", "-Xmx768m", "-XX:ActiveProcessorCount=4", "-cp", str(classes) + ":" + cp, "com.yourname.radaraddon.campaign.CityPondRemoteChecks", str(output / "world-data")]),
    ]
    for label, command in commands:
        result = subprocess.run(command, cwd=output, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (output / (label + ".txt")).write_text(result.stdout); print(result.stdout, end="", flush=True)
        if result.returncode: raise SystemExit(result.returncode)


if __name__ == "__main__":
    main()
