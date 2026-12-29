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
            "heavy_rotary_cannon_30mm", "twin_autocannon_30mm", "aircraft_cannon_40mm",
            "aircraft_cannon_57mm", "aircraft_cannon_75mm", "aircraft_hmg_127mm", "belly_turret_cannon_30mm")
    for path in ("seal/f.dat", "seal/r.dat", "seal/p.dat",
                 *(f"blockstates/{gun}.json" for gun in guns),
                 *(f"models/item/{item}.json" for item in (*guns, "ammo_hei", "ammo_api", "ammo_apds", "ammo_aphe", "ammo_vt")),
                 "textures/block/ammo_vt.png", "textures/block/belly_turret_cannon_30mm.png",
                 *(f"models/block/belly_turret_cannon_30mm_{part}.obj" for part in ("yaw", "pitch", "barrel", "whole")),
                 *(f"sounds/cannon_mix/turret_{part}.ogg" for part in ("servo_0","case_1","case_2","case_3")),
                 *(f"models/block/{gun}.obj" for gun in guns),
                 *(f"models/block/{gun}_{part}.obj" for gun in (guns[2], guns[3]) for part in ("whole", "drum")),
                 *(f"models/block/aircraft_cannon_{mm}mm_{part}.obj" for mm in (40, 57, 75) for part in ("whole", "barrel")),
                 *(f"sounds/aircraft_cannon_{mm}mm/{kind}_{i}.ogg" for mm in (20, 30, 40, 57, 75)
                   for kind, count in (("fire", 3), ("bolt", 2)) for i in range(1, count+1)),
                 "sounds/aircraft_cannon_rotary_20mm/fire_loop.ogg", "sounds/aircraft_cannon_30mm/heavy_rotary_loop.ogg",
                 "sounds/aircraft_cannon_30mm/twin_loop.ogg"):
        jar.getinfo("assets/radaraddon/" + path)
    for name in ("BellyTurretCannonBlockEntity", "client/BellyTurretRenderer", "AircraftCannonBlockEntity", "AutocannonShot", "AutocannonBallisticsManager", "CannonHitPacket", "CannonTracePacket", "CannonAmmo", "CannonSupplyItem", "client/CannonSettingsScreen"):
        jar.getinfo(f"com/yourname/radaraddon/cannon/{name}.class")

os.environ["JAVA_TOOL_OPTIONS"] = "-XX:ActiveProcessorCount=1 -Dfile.encoding=UTF-8"
build = runpy.run_path(str(root / "tools/director/nativecheck/pack.py"))["build"]
build.__globals__.update(HERE=here, PROBE=out)
build(candidate, "cannon20")
