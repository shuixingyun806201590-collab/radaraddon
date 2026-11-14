"""PC-6 art and data (user 11-14: the 101st's T-5 and the static line; reference page artifact 8NCxz7xfWCUoEPGUMAz9Np):
  - textures/entity/t5_pack.png (64 x 64): T5PackModel's sheet - flat tiles a material each, laid out for its boxes'
    texOffs (cover 0,0 with the lacing on its back face; tray 20,0; reserve 0,14 with "TOP" on its top face; flap 30,14;
    webbing 0,24; risers 32,24; elastic bands 48,24; metal 0,40; red 16,40; white line 32,40), a plain khaki and a plain
    white corner (58..64, 62..64) for StaticLineCableRenderer;
  - the anchor line cable (伞兵钢索): a steel wire rope along the block under a painted ceiling plate and hanger, two clamps;
    blockstate by axis;
  - the jump light (跳伞灯): an olive box on a wall plate, a red lamp over a green one under little hoods; red lit (go=false)
    or green lit (go=true, a redstone signal), the lit lens full bright (forge_data); blockstate by facing and go;
  - item models, loot tables, recipes; the zh_cn / en_us lines (inserted after the parachute's, kept if present).
Every face's UV written out; zfight_lib.fix_data before writing.
Run: python tools/ai/gen_t5_static_line_art.py
"""
from pathlib import Path
import json
import random
import sys

from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
import zfight_lib as Z  # noqa: E402
from gen_gantry_art import box, hx, model  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "src/main/resources/assets/radaraddon"
DATA = ROOT / "src/main/resources/data/radaraddon"

# ---- the T-5 sheet ------------------------------------------------------------------------------------------------------
KHAKI, TRAY, RESERVE, FLAP = hx("#6e6b48"), hx("#7a7350"), hx("#7e7653"), hx("#655e40")
WEB, WEB2, BAND, METAL = hx("#b9a87a"), hx("#a8976a"), hx("#3d3a30"), hx("#9ea2a4")
RED, WHITE, LACE, STENCIL = hx("#b8302a"), hx("#ece9dd"), hx("#d9d3bd"), hx("#3a3626")

# (u0, v0, u1, v1, colour, noise)
TILES = [
    (0, 0, 20, 13, KHAKI, 0.10), (20, 0, 38, 13, TRAY, 0.08), (0, 14, 30, 24, RESERVE, 0.08), (30, 14, 42, 19, FLAP, 0.08),
    (0, 24, 32, 40, WEB, 0.09), (32, 24, 48, 32, WEB2, 0.09), (48, 24, 64, 34, BAND, 0.05), (0, 40, 16, 48, METAL, 0.08),
    (16, 40, 32, 48, RED, 0.06), (32, 40, 64, 53, WHITE, 0.03), (56, 62, 61, 64, KHAKI, 0.0), (61, 62, 64, 64, WHITE, 0.0),
]
#: the cover's back face (its +z face: u+2d+w .. u+2d+2w, v+d .. v+d+h with d 2.2, w 7, h 10)
LACE_FACE = (11, 2, 19, 13)
#: the reserve's top face (u+d .. u+d+w, v .. v+d with d 3.4, w 11 at 0,14)
TOP_FACE = (3, 14, 15, 18)
#: the red D handle's tile (A7: red there)
RED_TILE = (16, 40, 32, 48)


def shade(c, k):
    return tuple(max(0, min(255, round(v * k))) for v in c[:3]) + (255,)


def t5_sheet():
    rnd = random.Random(1944)
    im = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    px = im.load()
    for u0, v0, u1, v1, c, noise in TILES:
        for x in range(u0, u1):
            for y in range(v0, v1):
                px[x, y] = shade(c, 1.0 + (rnd.random() - 0.5) * noise)
    # the cover's back: a seam down the middle, the lacing crossing it, a darker rim
    u0, v0, u1, v1 = LACE_FACE
    for x in range(u0, u1):
        px[x, v0] = px[x, v1 - 1] = shade(KHAKI, 0.78)
    for y in range(v0, v1):
        px[u0, y] = px[u1 - 1, y] = shade(KHAKI, 0.78)
        px[(u0 + u1) // 2, y] = shade(KHAKI, 0.70)
    for y in range(v0 + 1, v1 - 1, 2):
        px[(u0 + u1) // 2 - 1, y] = LACE
        px[(u0 + u1) // 2 + 1, y + 1 if y + 1 < v1 - 1 else y] = LACE
    # "TOP" stencilled on the reserve's top face (3 x 3 glyphs: the face is 3.4 texels deep)
    glyphs = {"T": ["###", ".#.", ".#."], "O": ["###", "#.#", "###"], "P": ["###", "###", "#.."]}
    tu0, tv0, tu1, tv1 = TOP_FACE
    x = tu0 + 1
    for ch in "TOP":
        for j, row in enumerate(glyphs[ch]):
            for i, on in enumerate(row):
                if on == "#":
                    px[x + i, tv0 + j] = STENCIL
        x += 4
    return im


# ---- block textures -----------------------------------------------------------------------------------------------------

def cable_tex():
    """Steel wire rope: strands laid at a slant, a lit crown and a dark groove each, the steel's grey."""
    crown, body, groove = hx("#b9bcbf"), hx("#8d9194"), hx("#55595c")
    im = Image.new("RGBA", (16, 16), body)
    px = im.load()
    for y in range(16):
        for x in range(16):
            k = (x + y) % 4
            px[x, y] = crown if k == 0 else groove if k == 3 else body
    return im


def housing_tex():
    """The jump light's box: olive paint, a dark rim, rivets, a light lip."""
    o, rim, lip, rivet = hx("#4e5539"), hx("#2b2f20"), hx("#6a7350"), hx("#353a28")
    im = Image.new("RGBA", (16, 16), o)
    px = im.load()
    for i in range(16):
        px[i, 0] = px[i, 15] = px[0, i] = px[15, i] = rim
    for i in range(1, 15):
        px[i, 1] = px[1, i] = lip
    for (x, y) in ((3, 3), (12, 3), (3, 12), (12, 12)):
        px[x, y] = rivet
    return im


def lens_tex(colour, lit):
    """A round lamp: a bright core, the colour round it, a darker rim; unlit, the colour dull and dark."""
    c = hx(colour)
    im = Image.new("RGBA", (16, 16), shade(c, 0.35))
    px = im.load()
    for y in range(16):
        for x in range(16):
            r = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
            if lit:
                k = 1.35 if r < 3 else 1.1 if r < 5.5 else 0.8 if r < 7.2 else 0.45
            else:
                k = 0.42 if r < 5.5 else 0.33 if r < 7.2 else 0.25
            px[x, y] = shade(c, k)
    if lit:
        px[5, 5] = px[6, 5] = px[5, 6] = (255, 255, 255, 255)
    return im


# ---- models -------------------------------------------------------------------------------------------------------------

def cable_model():
    t = {"particle": "radaraddon:block/static_line_cable", "cable": "radaraddon:block/static_line_cable",
         "paint": "radaraddon:block/rappel_anchor"}
    els = [
        box("ceiling plate", (5, 15.2, 5), (11, 16, 11), "#paint", cull=("up",)),
        box("hanger", (7.25, 14.0, 7), (8.75, 15.4, 9), "#paint", faces=("north", "south", "east", "west")),
        box("cable", (7.5, 13.4, 0), (8.5, 14.4, 16), "#cable"),
        box("clamp", (7.2, 13.2, 3), (8.8, 14.6, 4), "#paint"),
        box("clamp", (7.2, 13.2, 12), (8.8, 14.6, 13), "#paint"),
    ]
    return model(t, els, "PC-6 anchor line cable (radaraddon, tools/ai/gen_t5_static_line_art.py)")


def light_model(go):
    red = "radaraddon:block/jump_light_red_" + ("off" if go else "on")
    green = "radaraddon:block/jump_light_green_" + ("on" if go else "off")
    t = {"particle": "radaraddon:block/jump_light", "body": "radaraddon:block/jump_light", "red": red, "green": green}
    els = [
        box("wall plate", (3, 2, 0), (13, 14, 0.5), "#body", cull=("north",)),
        box("housing", (4, 3, 0.4), (12, 13, 4.2), "#body"),
        box("red lamp", (5.5, 8.5, 3.8), (10.5, 11.5, 4.6), {"south": "#red", "east": "#body", "west": "#body", "up": "#body", "down": "#body"},
            faces=("south", "east", "west", "up", "down")),
        box("green lamp", (5.5, 4.5, 3.8), (10.5, 7.5, 4.6), {"south": "#green", "east": "#body", "west": "#body", "up": "#body", "down": "#body"},
            faces=("south", "east", "west", "up", "down")),
        box("red hood", (5, 11.6, 3.8), (11, 12.2, 5.6), "#body", faces=("south", "east", "west", "up", "down")),
        box("green hood", (5, 7.6, 3.8), (11, 8.2, 5.6), "#body", faces=("south", "east", "west", "up", "down")),
    ]
    lit = els[2] if not go else els[3]
    lit["faces"]["south"]["forge_data"] = {"block_light": 15, "sky_light": 15}
    lit["faces"]["south"]["uv"] = [0, 0, 16, 16]
    (els[3] if not go else els[2])["faces"]["south"]["uv"] = [0, 0, 16, 16]
    return model(t, els, "PC-6 jump light (radaraddon, tools/ai/gen_t5_static_line_art.py)")


def cable_blockstate():
    return {"variants": {"axis=z": {"model": "radaraddon:block/static_line_cable"},
                         "axis=x": {"model": "radaraddon:block/static_line_cable", "y": 90}}}


def light_blockstate():
    v = {}
    for facing, y in (("south", 0), ("west", 90), ("north", 180), ("east", 270)):
        for go in (False, True):
            m = {"model": "radaraddon:block/jump_light" + ("_go" if go else "")}
            if y:
                m["y"] = y
            v[f"facing={facing},go={'true' if go else 'false'}"] = m
    return {"variants": v}


def loot(name):
    return {"type": "minecraft:block", "random_sequence": f"radaraddon:blocks/{name}", "pools": [{
        "rolls": 1.0, "conditions": [{"condition": "minecraft:survives_explosion"}],
        "entries": [{"type": "minecraft:item", "name": f"radaraddon:{name}"}]}]}


RECIPES = {
    "static_line_cable": {"type": "minecraft:crafting_shaped", "category": "misc", "pattern": ["CIC"],
                          "key": {"C": {"item": "minecraft:chain"}, "I": {"item": "minecraft:iron_ingot"}},
                          "result": {"item": "radaraddon:static_line_cable", "count": 4}},
    "jump_light": {"type": "minecraft:crafting_shaped", "category": "redstone", "pattern": [" R ", "ILI", " G "],
                   "key": {"R": {"item": "minecraft:red_dye"}, "G": {"item": "minecraft:green_dye"}, "I": {"item": "minecraft:iron_ingot"},
                           "L": {"item": "minecraft:redstone_lamp"}},
                   "result": {"item": "radaraddon:jump_light"}},
}

LANG = {
    "zh_cn": {
        "item.radaraddon.parachute.tip3": "在地上使用：穿在胸甲栏（T-5 伞包）；对伞兵钢索空手右键挂钩，跳出舱门自动开伞",
        "block.radaraddon.static_line_cable": "伞兵钢索",
        "block.radaraddon.static_line_cable.tip1": "装在机舱顶上，连着放成一条；挂钩沿钢索滑动",
        "block.radaraddon.static_line_cable.tip2": "穿着降落伞包空手右键挂钩 / 摘钩；空手潜行右键收回门外的拉绳",
        "block.radaraddon.jump_light": "跳伞指示灯",
        "block.radaraddon.jump_light.tip1": "挂墙；没有红石信号亮红灯（准备），有红石信号亮绿灯（跳）",
        "radaraddon.static_line.cmd.0": "挂钩完毕——检查装备！",
        "radaraddon.static_line.cmd.1": "报数！",
        "radaraddon.static_line.cmd.2": "站到门口！",
        "radaraddon.static_line.cmd.3": "红灯——准备",
        "radaraddon.static_line.cmd.4": "绿灯——跳！",
        "radaraddon.static_line.need_pack": "先把降落伞包穿在胸甲栏，再空手右键钢索挂钩",
        "radaraddon.static_line.seated": "坐着不能挂钩，先站起来",
        "radaraddon.static_line.unhooked": "拉绳脱钩",
        "radaraddon.static_line.unhooked_by_hand": "已摘钩",
        "radaraddon.static_line.reeled": "拉绳已收回",
        "radaraddon.static_line.nothing_to_reel": "没有要收回的拉绳",
        "key.radaraddon.pull_chute": "拉开伞包（穿在身上的降落伞包）",
    },
    "en_us": {
        "item.radaraddon.parachute.tip3": "Use on the ground to wear it (chest slot, the T-5); empty hand on a static line cable to hook up - out of the door it opens itself",
        "block.radaraddon.static_line_cable": "Static Line Anchor Cable",
        "block.radaraddon.static_line_cable.tip1": "Goes under a cabin roof; a row of them is one cable, the snap slides along it",
        "block.radaraddon.static_line_cable.tip2": "Wearing the parachute pack: empty hand to hook up / unhook; sneak with an empty hand to reel in used lines",
        "block.radaraddon.jump_light": "Jump Light",
        "block.radaraddon.jump_light.tip1": "Hangs on a wall; no redstone: red (stand by); redstone: green (go)",
        "radaraddon.static_line.cmd.0": "Hooked up - check equipment!",
        "radaraddon.static_line.cmd.1": "Sound off!",
        "radaraddon.static_line.cmd.2": "Stand in the door!",
        "radaraddon.static_line.cmd.3": "Red light - stand by",
        "radaraddon.static_line.cmd.4": "Green light - GO!",
        "radaraddon.static_line.need_pack": "Wear the parachute pack (chest slot), then hook up with an empty hand",
        "radaraddon.static_line.seated": "Stand up to hook up",
        "radaraddon.static_line.unhooked": "Static line unhooked",
        "radaraddon.static_line.unhooked_by_hand": "Unhooked",
        "radaraddon.static_line.reeled": "Static lines reeled in",
        "radaraddon.static_line.nothing_to_reel": "No static lines to reel in",
        "key.radaraddon.pull_chute": "Pull the worn parachute pack",
    },
}
ANCHOR = '  "item.radaraddon.parachute.tip2": '


def write_lang(name, entries):
    p = RES / "lang" / f"{name}.json"
    text = p.read_text(encoding="utf-8")
    have = json.loads(text)
    new = [(k, v) for k, v in entries.items() if k not in have]
    if not new:
        return 0
    i = text.index(ANCHOR)
    j = text.index("\n", i) + 1
    lines = "".join(f"  {json.dumps(k, ensure_ascii=False)}: {json.dumps(v, ensure_ascii=False)},\n" for k, v in new)
    text = text[:j] + lines + text[j:]
    json.loads(text)
    p.write_text(text, encoding="utf-8")
    return len(new)


def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


def main():
    t5_sheet().save(RES / "textures/entity/t5_pack.png")
    cable_tex().save(RES / "textures/block/static_line_cable.png")
    housing_tex().save(RES / "textures/block/jump_light.png")
    for colour, name in (("#e0402f", "red"), ("#3fd65a", "green")):
        for lit in (True, False):
            lens_tex(colour, lit).save(RES / f"textures/block/jump_light_{name}_{'on' if lit else 'off'}.png")
    for name, m in (("static_line_cable", cable_model()), ("jump_light", light_model(False)), ("jump_light_go", light_model(True))):
        Z.fix_data(m)
        write_json(RES / "models/block" / f"{name}.json", m)
    write_json(RES / "blockstates/static_line_cable.json", cable_blockstate())
    write_json(RES / "blockstates/jump_light.json", light_blockstate())
    write_json(RES / "models/item/static_line_cable.json", {"parent": "radaraddon:block/static_line_cable"})
    write_json(RES / "models/item/jump_light.json", {"parent": "radaraddon:block/jump_light"})
    for name in ("static_line_cable", "jump_light"):
        write_json(DATA / "loot_tables/blocks" / f"{name}.json", loot(name))
        write_json(DATA / "recipes" / f"{name}.json", RECIPES[name])
    n = sum(write_lang(k, v) for k, v in LANG.items())
    print(f"PC-6 art written; {n} lang lines added")


if __name__ == "__main__":
    main()
