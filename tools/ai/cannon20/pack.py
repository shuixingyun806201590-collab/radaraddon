"""Append a remapped TK-017 fixture to a private copy of the sealed build."""
import os
from pathlib import Path
import runpy
import sys
from zipfile import ZipFile

here = Path(__file__).resolve().parent
root = here.parents[2]
out = root / "build/cannon20"
if len(sys.argv) != 2:
    raise SystemExit("python -B tools/ai/cannon20/pack.py <sealed.jar>")
candidate = Path(sys.argv[1]).resolve(strict=True)
with ZipFile(candidate) as jar:
    if "native-check-mode.txt" in jar.namelist():
        raise ValueError("Use an uninstrumented production candidate")
    guns = ("aircraft_cannon_20mm", "aircraft_cannon_30mm", "aircraft_cannon_rotary_20mm",
            "heavy_rotary_cannon_30mm", "twin_autocannon_30mm")
    for path in ("seal/f.dat", "seal/r.dat", "seal/p.dat",
                 *(f"blockstates/{gun}.json" for gun in guns),
                 *(f"models/item/{item}.json" for item in (*guns, "ammo_hei", "ammo_api", "ammo_apds", "ammo_aphe")),
                 "sounds/aircraft_cannon_20mm/fire_1.ogg", "sounds/aircraft_cannon_20mm/bolt_1.ogg"):
        jar.getinfo("assets/radaraddon/" + path)
    for name in ("AircraftCannonBlockEntity", "AircraftCannonShell", "CannonAmmo", "CannonSupplyItem", "client/CannonSettingsScreen"):
        jar.getinfo(f"com/yourname/radaraddon/cannon/{name}.class")

os.environ["JAVA_TOOL_OPTIONS"] = "-XX:ActiveProcessorCount=1 -Dfile.encoding=UTF-8"
build = runpy.run_path(str(root / "tools/director/nativecheck/pack.py"))["build"]
build.__globals__.update(HERE=here, PROBE=out)
build(candidate, "cannon20")
