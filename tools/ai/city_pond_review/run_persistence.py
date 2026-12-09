#!/usr/bin/env python3
"""Compile the updated production pond adapter, then run only the new restart/I/O regression."""
import argparse
from pathlib import Path
import subprocess
import run

ROOT = Path(__file__).resolve().parents[3]
HERE = Path(__file__).resolve().parent


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runtime", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    out = args.output.resolve(); out.mkdir(parents=True, exist_ok=True)
    fixtures = out / "fixtures"; classes = out / "classes"; classes.mkdir(exist_ok=True)
    for relative, source in run.FIXTURES.items():
        target = fixtures / relative; target.parent.mkdir(parents=True, exist_ok=True); target.write_text(source)
    base = ROOT / "src/main/java/com/yourname/radaraddon/campaign"
    files = [*base.glob("city/CityPond*.java"), *base.glob("CampaignCityPond*.java"), base / "CampaignCityWork.java",
             HERE / "CityPondReview.java", HERE / "CityPondPersistenceReview.java", *fixtures.rglob("*.java")]
    cp = (args.runtime / "classpath.txt").read_text().strip()
    compiled = subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                              "-Xlint:-options", "-encoding", "UTF-8", "-proc:none", "-cp", cp, "-d", str(classes),
                              *map(str, files)], cwd=ROOT, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (out / "compile.txt").write_text(compiled.stdout); print(compiled.stdout, end="", flush=True)
    if compiled.returncode: raise SystemExit(compiled.returncode)
    result = subprocess.run(["java", "-ea", "-cp", str(classes) + ":" + cp,
                             "com.yourname.radaraddon.campaign.CityPondPersistenceReview", str(out / "world-data")],
                            cwd=ROOT, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (out / "checks.txt").write_text(result.stdout); print(result.stdout, end="", flush=True)
    raise SystemExit(result.returncode)


if __name__ == "__main__": main()
