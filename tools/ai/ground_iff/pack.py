"""Build a disposable TK-017 test copy. Run at the root of the matching clean build."""
import argparse
import runpy
import tempfile
from pathlib import Path

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("jar", type=Path)
    parser.add_argument("--drill",action="store_true",help="remove rounds after launch in the 2v2 motion drill only")
    parser.add_argument("--city",action="store_true",help="standalone patrol in a fresh test world")
    parser.add_argument("--single-loss",action="store_true",help="isolate one scripted soldier loss from secondary wreck blasts")
    args = parser.parse_args()
    if args.single_loss and not args.city:
        parser.error("--single-loss requires --city")
    out = Path("build/ground-suite").resolve()
    out.mkdir(exist_ok=True)
    package = runpy.run_path("tools/director/nativecheck/pack.py")["build"]
    with tempfile.TemporaryDirectory(dir=out) as work:
        for source in Path(__file__).resolve().parent.glob("*Probe.java"):
            code=source.read_text(encoding="utf-8")
            if args.city:
                if source.name!="CityRoadProbe.java":
                    continue
                code=code.replace("!GroundBattleProbe.done || ", "")
                if args.single_loss:
                    code=code.replace("boolean SINGLE_LOSS=false;", "boolean SINGLE_LOSS=true;")
            if args.drill and source.name=="GroundBattleProbe.java":
                code=code.replace("boolean DRILL=false;", "boolean DRILL=true;")
            (Path(work)/source.name).write_text(code,encoding="utf-8")
        package.__globals__.update(HERE=Path(work), PROBE=out)
        package(args.jar, "ground-suite")
