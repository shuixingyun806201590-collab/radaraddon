"""Build a disposable TK-017 test copy. Run at the root of the matching clean build."""
import argparse
import runpy
from pathlib import Path

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("jar", type=Path)
    args = parser.parse_args()
    out = Path("build/ground-suite").resolve()
    out.mkdir(exist_ok=True)
    package = runpy.run_path("tools/director/nativecheck/pack.py")["build"]
    package.__globals__.update(HERE=Path(__file__).resolve().parent, PROBE=out)
    package(args.jar, "ground-suite")
