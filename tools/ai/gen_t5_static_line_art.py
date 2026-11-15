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
    """v2 (user 11-14 "灯的模型需要改"): flat olive paint with a faint grain - no rim lines (the faces are small and of every size,
    a rim drawn into the sheet showed as stripes)."""
    rnd = random.Random(47)
    o = hx("#4e5539")
    im = Image.new("RGBA", (16, 16), o)
    px = im.load()
    for y in range(16):
        for x in range(16):
            px[x, y] = shade(o, 1.0 + (rnd.random() - 0.5) * 0.08)
    return im


def bezel_tex():
    """The lamps' rings and visors: dark gunmetal, a lighter grain."""
    rnd = random.Random(1943)
    c = hx("#34372f")
    im = Image.new("RGBA", (16, 16), c)
    px = im.load()
    for y in range(16):
        for x in range(16):
            px[x, y] = shade(c, 1.0 + (rnd.random() - 0.5) * 0.12)
    return im


def lens_tex(colour, lit):
    """A lamp's glass at 1:1: the lens face shows the 4 x 4 texels 6..9 - a pixel circle (its corners the ring's gunmetal),
    lit a hot core and a pale glint top-left in the colour, unlit the colour dull and dark with a faint glint. Elsewhere
    the colour, darker (the lens's sides)."""
    c = hx(colour)
    ring = hx("#34372f")
    im = Image.new("RGBA", (16, 16), shade(c, 0.6 if lit else 0.24))
    px = im.load()
    for y in range(6, 10):
        for x in range(6, 10):
            corner = x in (6, 9) and y in (6, 9)
            px[x, y] = ring if corner else shade(c, 1.0 if lit else 0.34)
    for (x, y) in ((8, 8), (8, 7), (7, 8)):
        px[x, y] = shade(c, 1.3) if lit else shade(c, 0.4)
    px[7, 7] = (255, 236, 226, 255) if lit else shade(c, 0.62)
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


#: v2 lamp geometry (block px): centres; a gunmetal ring of radius 3 (a 4-6-6-6-6-4 pixel circle), the lens 4 across
LAMP_Y = {"red": 11.0, "green": 4.5}


def lamp(name, cy, lit_tex):
    """One signal lamp facing south: the gunmetal ring (two boxes, a pixel circle), the round lens standing a little proud of
    it (its face the lens sheet's 4 x 4 centre at 1:1, the corners drawn in the ring's colour), a three-sided visor."""
    sides = ("south", "east", "west", "up", "down")
    ring = {d: "#bezel" for d in sides}
    lens = {d: lit_tex for d in sides}
    return [
        box(f"{name} ring", (5.0, cy - 2.0, 3.5), (11.0, cy + 2.0, 4.0), ring, faces=sides),
        box(f"{name} ring", (6.0, cy - 3.0, 3.5), (10.0, cy + 3.0, 4.05), ring, faces=sides),
        box(f"{name} lamp", (6.05, cy - 1.95, 3.5), (9.95, cy + 1.95, 4.35), lens, faces=sides,
            uv={"south": [6, 6, 10, 10], "east": [6, 7.6, 10, 8.4], "west": [6, 7.6, 10, 8.4], "up": [6, 7.6, 10, 8.4], "down": [6, 7.6, 10, 8.4]}),
        box(f"{name} visor", (4.7, cy + 3.0, 3.5), (11.3, cy + 3.5, 6.0), ring, faces=sides),
        box(f"{name} visor", (4.75, cy + 0.5, 3.5), (5.2, cy + 3.05, 5.4), ring, faces=sides),
        box(f"{name} visor", (10.8, cy + 0.5, 3.5), (11.25, cy + 3.05, 5.4), ring, faces=sides),
    ]


def light_model(go):
    """v2 (user 11-14 "灯的模型需要改", screenshot: the lens sheet squeezed onto a 5 x 3 face, a flat box on a big plate, two
    flat slats for hoods): a slim olive box on a narrow wall bracket, two round signal lamps - red over green - each a
    gunmetal ring, a round lens at 1:1 and a three-sided visor; the lit lens full bright (forge_data)."""
    red = "radaraddon:block/jump_light_red_" + ("off" if go else "on")
    green = "radaraddon:block/jump_light_green_" + ("on" if go else "off")
    t = {"particle": "radaraddon:block/jump_light", "body": "radaraddon:block/jump_light", "bezel": "radaraddon:block/jump_light_bezel",
         "red": red, "green": green}
    els = [
        box("wall bracket", (6.5, 0.5, 0), (9.5, 15.5, 0.6), "#body", cull=("north",)),
        box("housing", (4.0, 1.0, 0.5), (12.0, 15.0, 3.5), "#body"),
    ]
    els += lamp("red", LAMP_Y["red"], "#red") + lamp("green", LAMP_Y["green"], "#green")
    lit = next(e for e in els if e["name"] == ("green lamp" if go else "red lamp"))
    lit["faces"]["south"]["forge_data"] = {"block_light": 15, "sky_light": 15}
    return model(t, els, "PC-6 jump light v2 (radaraddon, tools/ai/gen_t5_static_line_art.py)")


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
        "item.radaraddon.parachute.tip3": "在地上使用：穿在胸甲栏（T-5 伞包）；对伞兵钢索空手右键挂钩，跳出舱门自由下落 50 格后自动开伞（也可随时手动开）",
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
        "radaraddon.static_line.exit": "已离机——自由下落 %s 格后自动开伞；随时可以手动开伞",
        "radaraddon.static_line.freefall": "自由下落：再 %s 格自动开伞（空手右键 / 拉开伞包键 手动开伞）",
        "radaraddon.static_line.auto_open": "自动开伞！",
        "key.radaraddon.pull_chute": "拉开伞包（穿在身上的降落伞包）",
    },
    "en_us": {
        "item.radaraddon.parachute.tip3": "Use on the ground to wear it (chest slot, the T-5); empty hand on a static line cable to hook up - out of the door it opens itself after 50 blocks of free fall (or pull it yourself)",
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
        "radaraddon.static_line.exit": "Out of the door - the pack opens itself after %s blocks of free fall; pull it yourself any time",
        "radaraddon.static_line.freefall": "Free fall: opens itself in %s blocks (empty hand right click / the pull key to open now)",
        "radaraddon.static_line.auto_open": "Pack opened!",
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
    bezel_tex().save(RES / "textures/block/jump_light_bezel.png")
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
