"""Build a new TK-017 profile using only the isolated vs2 template. Requires nbtlib.

python3 tools/ai/assault/flat.py /root/director-native-tk /root/assault1228-tk
"""
import sys
from pathlib import Path

import nbtlib as n

base, out = (Path(p).resolve() for p in sys.argv[1:])
src = base / "profiles/vs2/world/level.dat"
if not (base / "tk017-driver.jar").is_file() or not src.is_file() or out.exists():
    raise SystemExit("Use a prepared TK-017 base and a new profile path")
world = out / "profiles/vs2/world"
world.mkdir(parents=True)
for name in ("assets", "libraries", "versions", "tk017-driver.jar", "cp.txt",
             "profiles/vs2/mods", "profiles/vs2/config", "profiles/vs2/defaultconfigs"):
    if (base / name).exists():
        (out / name).symlink_to(base / name)
f = n.load(src)
d = f["Data"]
d["WorldGenSettings"]["dimensions"]["minecraft:overworld"]["generator"] = n.parse_nbt(
    '{type:"minecraft:flat",settings:{biome:"minecraft:plains",features:0b,lakes:0b,'
    'structure_overrides:[],layers:[{block:"minecraft:bedrock",height:1},'
    '{block:"minecraft:stone",height:153},{block:"minecraft:dirt",height:5},'
    '{block:"minecraft:grass_block",height:1}]}}')
d["SpawnY"] = n.Int(96)
d["SpawnX"] = d["SpawnZ"] = n.Int(0)
d.pop("Player", None)
f.save(world / "level.dat")
