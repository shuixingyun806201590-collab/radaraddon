"""Run after the offline release build and directorClasspath (tools/director/nativecheck)."""
from pathlib import Path
import runpy, sys
build = runpy.run_path("tools/director/nativecheck/pack.py")["build"]
build.__globals__.update(HERE=Path(__file__).resolve().parent, PROBE=Path("build/vslod").resolve())
build(Path(sys.argv[1]), "vslod")
