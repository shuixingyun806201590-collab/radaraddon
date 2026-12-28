"""Inspect only the three freight resources in source and, optionally, a specified jar."""
import argparse
import hashlib
from pathlib import Path
from zipfile import ZipFile

from jar_ai_blueprint import read_nbt, schematic_key


ROOT = Path(__file__).resolve().parents[2]
MODELS = {
    "radaraddon:truck": ("radaraddon:ground_ai_core", "east"),
    "default:ch53-lift": ("taov_core:ai_flight", "south"),
    "default:para-transport": ("taov_core:ai_flight", "south"),
}
PREFIX = "data/radaraddon/ai_schematics/"


def check(read):
    index = read(PREFIX + "index.txt").decode("utf-8-sig").splitlines()
    hashes = {}
    for name, (anchor, facing) in MODELS.items():
        path = name.replace(":", "-") + ".nbt"
        assert index.count(path) == 1, path
        data = read(PREFIX + path)
        hashes[name] = hashlib.sha256(data).hexdigest()
        _, root = read_nbt(data)
        assert ":".join(schematic_key(root)) == name, path
        image = root["schematicsContent"][1]
        palette = image["offset_palette"][1]
        blocks = image["block_data"][1]
        tags = image["saved_be_tags"][1]
        positions = set()
        anchors = rotors = tires = 0
        for tag_type, cell in blocks.values():
            if tag_type != 10:
                continue
            pos = cell["pos"][1]
            assert pos not in positions, path
            positions.add(pos)
            state = palette[str(cell["paletteId"][1])][1]
            key = state["Name"][1]
            if key == anchor:
                assert state["Properties"][1]["facing"][1] == facing, path
                anchors += 1
            if "car_tire" in key:
                tires += 1
            if "extraDataId" in cell:
                extra = str(cell["extraDataId"][1])
                be = tags.get("element_" + extra) or tags.get(extra)
                if be and be[1].get("id") == (8, "radaraddon:heli_rotor"):
                    rotors += 1
        assert anchors == 1, path
        assert len(positions) >= 100, path
        if name.endswith("truck"):
            assert tires >= 4
        if name.endswith("lift"):
            assert rotors == 2
        print(name, len(positions), facing, hashes[name][:12])
    return hashes


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--jar", type=Path)
    args = parser.parse_args()
    source = check(lambda path: (ROOT / "src/main/resources" / path).read_bytes())
    if args.jar:
        with ZipFile(args.jar) as jar:
            assert check(jar.read) == source, "different freight files in source and jar"
    print("Freight schematics passed")
