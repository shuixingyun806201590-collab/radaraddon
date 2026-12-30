# Build a disposable TK-017 copy from a sealed candidate. Never deploy this test jar.
from pathlib import Path
import runpy
import sys
from zipfile import ZipFile

here = Path(__file__).resolve().parent
root = here.parents[2]
if len(sys.argv) != 2:
    raise SystemExit("python -B tools/ai/eventplatform/pack.py <sealed.jar>")
candidate = Path(sys.argv[1]).resolve(strict=True)
with ZipFile(candidate) as archive:
    if "native-check-mode.txt" in archive.namelist():
        raise ValueError("Use an uninstrumented candidate")
    for part in "frp":
        archive.getinfo(f"assets/radaraddon/seal/{part}.dat")
    archive.getinfo("com/yourname/radaraddon/eventplatform/EventNetwork.class")

build = runpy.run_path(str(root / "tools/director/nativecheck/pack.py"))["build"]
build.__globals__.update(HERE=here, PROBE=root / "build/platform-check")
build(candidate, "event-platform")
