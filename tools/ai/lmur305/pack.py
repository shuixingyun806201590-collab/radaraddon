"""Append this fixture to a separate copy of the sealed candidate. Windows, JDK 17."""
import os
from pathlib import Path
import runpy
import sys
from zipfile import ZipFile

here = Path(__file__).resolve().parent
root = here.parents[2]
out = root / "build/lmur305"
if len(sys.argv) != 2:
    raise SystemExit("python -B tools/ai/lmur305/pack.py <sealed.jar>")
source = Path(sys.argv[1]).resolve(strict=True)
if source == out / "check-lmur305.jar":
    raise ValueError("Pass a production build, not the instrumented copy")
with ZipFile(source) as package:
    baseline = {row.filename: row.CRC for row in package.infolist()}
    for entry in ("assets/radaraddon/seal/f.dat", "assets/radaraddon/seal/r.dat",
                  "assets/radaraddon/seal/p.dat", "assets/radaraddon/blockstates/lmur_305_rack.json",
                  "assets/radaraddon/blockstates/lmur_305_quad_rack.json",
                  "com/yourname/radaraddon/bread/client/renderer/Lmur305Renderer.class"):
        if entry not in baseline:
            raise ValueError("Missing " + entry)
    if "native-check-mode.txt" in baseline:
        raise ValueError("Candidate already contains a probe")
os.environ["JAVA_TOOL_OPTIONS"] = "-XX:ActiveProcessorCount=1 -Dfile.encoding=UTF-8"
build = runpy.run_path(str(root / "tools/director/nativecheck/pack.py"))["build"]
build.__globals__.update(HERE=here, PROBE=out)
build(source, "lmur305")
with ZipFile(out / "check-lmur305.jar") as result:
    if any(result.getinfo(path).CRC != crc for path, crc in baseline.items()):
        raise ValueError("Appended probe changed production entries")
    print("LMUR305_COPY original entries preserved:", len(baseline))
