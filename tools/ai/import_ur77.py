"""Import the UR-77 line-charge bay (art/ur77, GPT 10-25) into the runtime model drawn by linecharge/client/Ur77Model.

glTF is Y-up with the bay's front at -Z, 1 unit = 1 block, which is Minecraft's frame for a NORTH-facing bay; the
renderer only turns it about Y for the other facings. Node transforms are kept as authored (translation, quaternion,
scale, parent chain) - no re-centring, no axis flips, no negative scale. Each mesh lives on an identity "_surface_N"
child in the glTF; it is folded into its parent node here.

Animations: raise_launcher (0-2.2 s, cover / flap / struts / rocket) is copied whole; the exhaust flash scale is taken
from deploy_line between 0 and 4 s (it is all the game shows of that clip: rope, rocket flight and blast are runtime).

Output: src/main/resources/assets/radaraddon/ur77/ur77.json, textures/ur77/{palette,rope}.png.
Run: python tools/ai/import_ur77.py
"""
from pathlib import Path
import json
import shutil
import struct

ROOT = Path(__file__).resolve().parents[2]
ART = ROOT / "art/ur77/models/ur77"
OUT = ROOT / "src/main/resources/assets/radaraddon"
FLASH_UNTIL = 4.0
COMPONENTS = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}


def accessor(g, buf, i):
    a = g["accessors"][i]
    bv = g["bufferViews"][a["bufferView"]]
    n = COMPONENTS[a["type"]]
    fmt = {5126: "f", 5123: "H", 5125: "I"}[a["componentType"]]
    size = struct.calcsize(fmt)
    stride = bv.get("byteStride", n * size)
    off = bv.get("byteOffset", 0) + a.get("byteOffset", 0)
    return [struct.unpack_from("<" + fmt * n, buf, off + k * stride) for k in range(a["count"])]


def r(v, d=6):
    return [round(float(x), d) for x in v]


def mesh_quads(g, buf, mesh):
    quads = []
    for prim in mesh["primitives"]:
        if prim.get("mode", 4) != 4:
            raise SystemExit("only triangle lists are supported")
        at = prim["attributes"]
        pos = accessor(g, buf, at["POSITION"])
        nor = accessor(g, buf, at["NORMAL"])
        uv = accessor(g, buf, at["TEXCOORD_0"])
        idx = [i[0] for i in accessor(g, buf, prim["indices"])] if "indices" in prim else list(range(len(pos)))
        emissive = "emissive" in g["materials"][prim.get("material", 0)]["name"]
        for t in range(0, len(idx), 3):
            tri = idx[t:t + 3]
            q = []
            for c in tri + [tri[-1]]:  # a triangle drawn as a quad with the last corner repeated
                q += r(pos[c], 5) + r(uv[c], 6) + r(nor[c], 4)
            quads.append(q)
    return quads, emissive


def main():
    g = json.loads((ART / "model.gltf").read_text(encoding="utf-8"))
    buf = (ART / g["buffers"][0]["uri"]).read_bytes()
    nodes = g["nodes"]
    parent = {}
    for i, n in enumerate(nodes):
        for c in n.get("children", []):
            parent[c] = i
    keep = [i for i, n in enumerate(nodes) if "mesh" not in n]  # surface children carry the meshes
    index = {old: k for k, old in enumerate(keep)}
    out = []
    for old in keep:
        n = nodes[old]
        quads, emissive = [], False
        for c in n.get("children", []):
            sn = nodes[c]
            if "mesh" in sn:
                if any(k in sn for k in ("translation", "rotation", "scale", "matrix")):
                    raise SystemExit("surface node %s is not identity" % sn.get("name"))
                q, e = mesh_quads(g, buf, g["meshes"][sn["mesh"]])
                quads += q
                emissive = emissive or e
        out.append({
            "name": n["name"], "parent": index.get(parent.get(old, -1), -1),
            "t": r(n.get("translation", [0, 0, 0])), "r": r(n.get("rotation", [0, 0, 0, 1])), "s": r(n.get("scale", [1, 1, 1])),
            "emissive": emissive, "q": quads, "raise": {}, "flash": {},
        })
    for anim in g["animations"]:
        if anim["name"] not in ("raise_launcher", "deploy_line"):
            continue
        for ch in anim["channels"]:
            node = ch["target"]["node"]
            if node not in index:
                continue
            s = anim["samplers"][ch["sampler"]]
            if s.get("interpolation", "LINEAR") != "LINEAR":
                raise SystemExit("only LINEAR animation is supported")
            times = [t[0] for t in accessor(g, buf, s["input"])]
            values = accessor(g, buf, s["output"])
            path = {"translation": "t", "rotation": "r", "scale": "s"}[ch["target"]["path"]]
            keys = [[round(t, 4)] + r(v) for t, v in zip(times, values)]
            if anim["name"] == "raise_launcher":
                out[index[node]]["raise"][path] = keys
            elif path == "s" and out[index[node]]["name"].startswith("flash"):
                out[index[node]]["flash"][path] = [k for k in keys if k[0] <= FLASH_UNTIL]
    data = {"source": "art/ur77/models/ur77/model.gltf (native-aspect-10)", "nodes": out}
    (OUT / "ur77").mkdir(parents=True, exist_ok=True)
    (OUT / "ur77/ur77.json").write_text(json.dumps(data, separators=(",", ":")), encoding="utf-8")
    (OUT / "textures/ur77").mkdir(parents=True, exist_ok=True)
    for name in ("palette.png", "rope.png"):
        shutil.copyfile(ART / name, OUT / "textures/ur77" / name)
    resources()
    print("ur77: %d nodes, %d quads" % (len(out), sum(len(n["q"]) for n in out)))


LANG = {
    "zh_cn": {
        "block.radaraddon.ur77_launcher": "UR-77 排雷索发射仓",
        "item.radaraddon.ur77_line_charge": "排雷索装药",
        "item.radaraddon.ur77_line_charge.help": "右键空发射仓装填 · 红石或火控武器栏发射 · 向前200米，25–200米装药段起爆，两侧各4格",
        "block.radaraddon.ur77_launcher.loaded": "排雷索已装填：红石信号或火控武器栏发射",
        "block.radaraddon.ur77_launcher.empty": "空仓：手持排雷索装药右键装填",
    },
    "en_us": {
        "block.radaraddon.ur77_launcher": "UR-77 Line Charge Bay",
        "item.radaraddon.ur77_line_charge": "Line Charge Reload",
        "item.radaraddon.ur77_line_charge.help": "Right-click an empty bay · fire by redstone or a fire-control weapon list · 200 m ahead, 25-200 m charged, 4 blocks each side",
        "block.radaraddon.ur77_launcher.loaded": "Line charge loaded: fire by redstone or a fire-control weapon list",
        "block.radaraddon.ur77_launcher.empty": "Empty bay: right-click with a line charge reload",
    },
}


def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")


def resources():
    """Block state / models / loot / recipes / language for the new ids (never touches existing entries)."""
    DATA = ROOT / "src/main/resources/data/radaraddon"
    write_json(OUT / "blockstates/ur77_launcher.json", {"variants": {"": {"model": "radaraddon:block/ur77_launcher"}}})
    write_json(OUT / "models/block/ur77_launcher.json", {"textures": {"particle": "radaraddon:ur77/palette"}, "elements": []})
    for item in ("ur77_launcher", "ur77_line_charge"):
        write_json(OUT / "models/item" / (item + ".json"), {"parent": "builtin/entity", "textures": {"particle": "radaraddon:ur77/palette"}})
    back = {"condition": "minecraft:block_state_property", "block": "radaraddon:ur77_launcher", "properties": {"part": "back"}}
    survives = {"condition": "minecraft:survives_explosion"}
    write_json(DATA / "loot_tables/blocks/ur77_launcher.json", {"type": "minecraft:block", "pools": [
        {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "radaraddon:ur77_launcher"}], "conditions": [survives, back]},
        {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "radaraddon:ur77_line_charge"}], "conditions": [survives, back,
            {"condition": "minecraft:block_state_property", "block": "radaraddon:ur77_launcher", "properties": {"loaded": "true"}}]}]})
    # Same tier as the O-25 / S-25-O pair: bay from a rack and iron, reload from TNT, string, gunpowder and a fire charge.
    write_json(DATA / "recipes/ur77_launcher.json", {"type": "minecraft:crafting_shaped", "pattern": [" R ", "ICI", "III"],
        "key": {"I": {"item": "minecraft:iron_ingot"}, "R": {"item": "radaraddon:rack"}, "C": {"item": "minecraft:chest"}},
        "result": {"item": "radaraddon:ur77_launcher"}})
    write_json(DATA / "recipes/ur77_line_charge.json", {"type": "minecraft:crafting_shaped", "pattern": ["TST", "TGT", "SFS"],
        "key": {"T": {"item": "minecraft:tnt"}, "S": {"item": "minecraft:string"}, "G": {"item": "minecraft:gunpowder"},
                "F": {"item": "minecraft:fire_charge"}}, "result": {"item": "radaraddon:ur77_line_charge"}})
    for lang, labels in LANG.items():
        path = OUT / "lang" / (lang + ".json")
        text = path.read_text(encoding="utf-8")
        current = json.loads(text)
        add = {k: v for k, v in labels.items() if k not in current}
        if not add:
            continue
        # Append before the closing brace so the hand-kept file keeps its layout.
        body = text.rstrip()
        assert body.endswith("}")
        lines = ",\n".join("  %s: %s" % (json.dumps(k, ensure_ascii=False), json.dumps(v, ensure_ascii=False)) for k, v in add.items())
        path.write_text(body[:-1].rstrip() + ",\n" + lines + "\n}\n", encoding="utf-8")


if __name__ == "__main__":
    main()
