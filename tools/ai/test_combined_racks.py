"""Offline model/loot exhaustive check. Optional --classpath-file runs the built Java packet tests."""
import argparse
import itertools
import json
import math
from pathlib import Path
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/radaraddon"
DATA = ROOT / "src/main/resources/data/radaraddon"
KINDS = ["empty", "close1", "close2", "medium", "far1", "far2", "light_ir_a", "light_ir_b", "light_ir_c", "medium_radar_a"]
NAMED = ["aim54c", "aim260a", "r37m", "air_medium_antiship"]
ITEMS = ["", "closemissile_1", "closemissile_2", "medium_missile", "far_missile_1", "far_missile_2", "light_ir_a", "light_ir_b", "light_ir_c", "medium_radar_a"]


def load(path):
    return json.loads(path.read_text(encoding="utf-8"))


def model(name):
    return load(ASSETS / "models" / (name.split(":")[1] + ".json"))


def check_assets():
    java = (ROOT / "src/main/java/com/yourname/radaraddon/bread/block/CombinedRackBlock.java").read_text()
    def coords(axis):
        values = java.split("RAIL_" + axis + " = {", 1)[1].split("};", 1)[0]
        return [[float(v) for v in row.split(",")] for row in re.findall(r"\{([^}]+)\}", values)]

    all_x, all_y = coords("X"), coords("Y")
    renderer = (ROOT / "src/main/java/com/yourname/radaraddon/fleet/client/CombinedRackRenderer.java").read_text()
    assert "rack.railCenter(state, BlockPos.ZERO, rail, shift)" in renderer and "FleetModels.missile(round)" in renderer
    for item, mesh, texture in zip(NAMED, ["ModelAim54c", "ModelAim260a", "ModelR37m"], ["aim54", "aim260", "r37m"]):
        assert model("radaraddon:item/" + item)["parent"] == "builtin/entity"
        assert (ROOT / ("src/main/java/com/yourname/radaraddon/fleet/client/model/" + mesh + ".java")).is_file()
        assert (ASSETS / "textures/fleet" / (texture + ".png")).is_file()
    assert model("radaraddon:item/air_medium_antiship")["parent"] == "builtin/entity"
    assert (ASSETS / "sam_models/air_medium_antiship.json").is_file()
    assert (ASSETS / "textures/sam/air_medium_antiship.png").is_file()
    for name in KINDS[6:]:
        mesh = model(model("radaraddon:item/" + name)["parent"])
        assert mesh["loader"] == "forge:obj"
        assert (ASSETS / mesh["model"].split(":")[1]).is_file()
        for texture in mesh["textures"].values():
            assert (ASSETS / "textures" / (texture.split(":")[1] + ".png")).is_file()
    checked = 0
    for capacity in range(2, 5):
        name = f"combined_rack_{capacity}"
        parts = load(ASSETS / "blockstates" / (name + ".json"))["multipart"]
        pools = load(DATA / "loot_tables/blocks" / (name + ".json"))["pools"]
        assert len(pools) == 1 + capacity * (len(KINDS)-1 + len(NAMED))
        assert pools[0]["entries"][0]["name"] == "radaraddon:" + name
        for direction, rotation in zip(["north", "east", "south", "west"], [0, 90, 180, 270]):
            options = {}
            for part in parts:
                when, apply = part["when"], part["apply"]
                if when["facing"] != direction:
                    continue
                assert apply.get("y", 0) == rotation
                key = tuple((k, v) for k, v in when.items() if k != "facing")
                assert key not in options
                options[key] = apply["model"]
            body = options.pop(())
            assert body == load(ASSETS / "models/item" / (name + ".json"))["parent"]
            assert model(body)
            assert len(options) == capacity * (len(KINDS)-1)
            for i in range(1, capacity + 1):
                for kind, item in zip(KINDS[1:], ITEMS[1:]):
                    payload = model(options[((f"rail{i}", kind),)])["children"]["round"]
                    assert payload["parent"] == "radaraddon:item/" + item
                    item_model = model(payload["parent"])
                    mesh = model(item_model["parent"])
                    shaft = mesh.get("elements",[{"from":[8,8,8],"to":[8,8,8]}])[0]
                    # Center of the long body in its x/y cross-section, before the Forge transform.
                    center = [.5,.5] if kind in KINDS[6:] else [(shaft["from"][k] + shaft["to"][k]) / 32 for k in (0, 1)]
                    transform = payload["transform"]
                    assert transform["scale"] == [0.65] * 3
                    assert center == transform["origin"][:2]
                    assert math.isclose(16 * (center[0] + transform["translation"][0]), all_x[capacity-2][i-1], abs_tol=1e-7)
                    assert math.isclose(16 * (center[1] + transform["translation"][1]), all_y[capacity-2][i-1], abs_tol=1e-7)
                    for path in item_model.get("textures",{}).values():
                        assert (ASSETS / "textures" / (path.split(":")[1] + ".png")).is_file()
            for layout in itertools.product(KINDS + NAMED, repeat=capacity):
                occupied = [(f"rail{i}", k) for i, k in enumerate(layout, 1) if k != "empty"]
                assert all((pair,) in options for pair in occupied if pair[1] not in NAMED)
                dropped = [pool["entries"][0]["name"] for pool in pools[1:]
                           if list(pool["conditions"][1]["properties"].items())[0] in occupied]
                expected = ["radaraddon:" + (k if k in NAMED else ITEMS[KINDS.index(k)]) for _, k in occupied]
                assert sorted(dropped) == sorted(expected)
                checked += 1
    print(f"PASS {checked} facing/loadout combinations, geometry origins, models, textures and loot", flush=True)


def java_checks(classpath_file):
    cp = classpath_file.read_text(encoding="utf-8").strip()
    with tempfile.TemporaryDirectory() as folder:
        work = Path(folder)
        source = Path(__file__).parent / "combined_racks/CombinedRackWireCheck.java"
        def run(tool, args):
            argfile = work / (tool + ".args")
            argfile.write_text("\n".join('"' + str(v).replace(chr(92), "/") + '"' for v in args), encoding="utf-8")
            subprocess.run([tool, "@" + str(argfile)], check=True, cwd=work)
        run("javac", ["-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", work, source.resolve()])
        import os
        run("java", ["-cp", str(work) + os.pathsep + cp, "CombinedRackWireCheck"])


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--classpath-file", type=Path, help="built main classes and Forge compileClasspath, joined with the platform separator")
    args = parser.parse_args()
    check_assets()
    if args.classpath_file:
        java_checks(args.classpath_file)
