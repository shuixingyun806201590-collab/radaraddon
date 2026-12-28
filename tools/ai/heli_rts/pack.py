"""Assemble the isolated TK-017 observation fixture; never deploy the generated check jar."""
from pathlib import Path
import runpy,sys
build=runpy.run_path("tools/director/nativecheck/pack.py")["build"]
build.__globals__.update(HERE=Path(__file__).resolve().parent,PROBE=Path("build/heli-suite").resolve())
build(Path(sys.argv[1]),"heli-suite")
