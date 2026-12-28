"""Generate the Channel 07 supply equipment. Run with Python 3.10+ and Pillow.

All dimensions are in model pixels. The anchor cell is the north-west bottom
corner. No geometry or texture from a dependency is copied into the assets.
"""
import json
import itertools
import math
import random
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[3] / "src/main/resources/assets/radaraddon"
TEXTURES = ROOT / "textures/block/factory07"
TAG = "radaraddon:block/"
FRONT = ("north", "east", "south", "west")
DIRECTIONS = (*FRONT, "up", "down")
SIZES = {}


def save_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, separators=(",", ":"), ensure_ascii=False) + "\n", encoding="utf8")


def paint(key, *frames):
    """Store a square sprite, or an animation strip made of square frames."""
    size = frames[0].width
    assert size in (16, 32) and all(im.size == (size, size) for im in frames)
    img = Image.new("RGB", (size, size * len(frames)))
    SIZES[key] = size
    for i, frame in enumerate(frames):
        img.paste(frame, (0, size * i))
    TEXTURES.mkdir(parents=True, exist_ok=True)
    img.save(TEXTURES / (key + ".png"), optimize=True)
    if len(frames) > 1:
        save_json(TEXTURES / (key + ".png.mcmeta"), {"animation": {
            "interpolate": True, "frames": [0, 0, 0, 1, 2, 1, 0, 0], "frametime": 6
        }})


def tone(color, offset):
    return tuple(max(0, min(255, value + offset)) for value in bytes.fromhex(color[1:]))


IRON = "#515f62"
DARK = "#243138"
BLACK = "#111c21"
LIP = "#99a6a2"
MOSS = "#626849"
HAZE = "#92936a"
BONE = "#d8d7b1"
LEMON = "#ebb13f"
RUST = "#c64f31"
CYAN = "#70edc3"
TEAL = "#347468"


def metal(color, size=16, worn=False):
    rng = random.Random(color + str(size))
    im = Image.new("RGB", (size, size))
    for z in range(size):
        for x in range(size):
            brush = (4 if (z % 7 == 0) else -4 if z % 9 == 2 else 0) + rng.choice([-6, -3, 0, 2, 4])
            if worn and rng.randrange(21) == 0:
                brush += rng.choice([-16, 13, 24])
            im.putpixel((x, z), tone(color, brush))
    return im


def edge(p, x, y, w, h, color, light=32):
    p.line((x, y+h-1, x, y, x+w-1, y), tone(color, light))
    p.line((x+w-1, y, x+w-1, y+h-1, x, y+h-1), tone(color, -light))


def bolts(p, w, h, color, inset=1):
    for x in (inset, w-inset-1):
        for y in (inset, h-inset-1):
            p.point((x, y), tone(color, -50))
            p.point((x, y+1), tone(color, 44))


def hazard(p, xy, cool=False):
    x, y, w, h = xy
    for i in range(w):
        for j in range(h):
            lit = (i + j) % 6 < 3
            color = LIP if cool and lit else LEMON if lit else "#252c2b"
            p.point((x+i, y+j), tone(color, -32 if j == h-1 else 0))


def scrawl(p, x, y, w, h, color=BONE):
    rng = random.Random(x + y*w)
    for j in range(h):
        for i in range(w):
            if rng.randrange(3):
                p.point((x+i, y+2*j), color)


def vent(p, x, y, w, h):
    for j in range(h):
        p.line((x, y+j, x+w-1, y+j), BLACK if j%2 == 0 else "#73807a")


def led(p, x, y, color=CYAN):
    p.point((x, y), color)
    p.point((x+1, y), tone(color, -25))


def common_art():
    for name, col in {
        "steel": IRON, "zinc": LIP, "blued": DARK, "black": BLACK,
        "army": MOSS, "olive": "#494f36", "khaki": HAZE,
        "caution": LEMON, "brake": RUST, "cream": BONE,
        "copper": "#90623b", "spruce": "#805437",
        "mint": CYAN, "teal": TEAL, "enamel": "#637572"
    }.items():
        paint(name, metal(col, worn=name not in ("black", "mint", "teal")))
    for name, base in (("strap", LEMON), ("girder", "#69767a"), ("track", "#414a45"),("oak_32","#b3834c")):
        im = metal(base, 32, True)
        p = ImageDraw.Draw(im)
        for i in range(0, 32, 4):
            p.line((i, 0, i, 31), tone(base, -22))
            p.line((i+1, 0, i+1, 31), tone(base, 23))
        paint(name, im)
    im = metal(IRON, 32)
    p = ImageDraw.Draw(im)
    for i in range(0, 32, 4):
        hazard(p, (0, i, 32, 4))
    paint("warning_long", im)
    im = metal(IRON)
    hazard(ImageDraw.Draw(im), (0, 0, 16, 16))
    paint("warning", im)
    for name, color in (("armor", IRON), ("case", MOSS), ("marine", "#405253")):
        im = metal(color, worn=True)
        p = ImageDraw.Draw(im)
        edge(p, 0, 0, 16, 16, color)
        bolts(p, 16, 16, color)
        for k in (4, 11):
            p.line((1, k, 14, k), tone(color, -18))
            p.line((1, k+1, 14, k+1), tone(color, 15))
        paint(name, im)
    im = metal(DARK)
    p = ImageDraw.Draw(im)
    vent(p, 0, 0, 16, 16)
    paint("louver", im)
    lamps = []
    for glow in (0, 33, 64):
        im = metal("#406859")
        p = ImageDraw.Draw(im)
        p.rectangle((0, 0, 15, 15), tone("#449077", glow))
        lamps.append(im)
    paint("pilot", *lamps)


def clean_number(n):
    return int(n) if n == int(n) else round(n, 5)


def face_uv(face, a, b, key):
    """One texel per model pixel, mirrored sides follow vanilla face order."""
    x0, y0, z0 = a
    x1, y1, z1 = b
    u, v, w, h = {
        "north": (-x1, -y1, x1-x0, y1-y0),
        "south": (x0, -y1, x1-x0, y1-y0),
        "west": (z0, -y1, z1-z0, y1-y0),
        "east": (-z1, -y1, z1-z0, y1-y0),
        "up": (x0, z0, x1-x0, z1-z0),
        "down": (x0, -z1, x1-x0, z1-z0)
    }[face]
    n = SIZES[key]
    u, v = u%n, v%n
    if u+w > n:
        u = 0
    if v+h > n:
        v = 0
    # Small faces pick a substantial texel region to avoid mip bleed.
    w, h = max(1, w), max(1, h)
    assert w <= n and h <= n, (key, w, h, n)
    return u, v, min(n, u+w), min(n, v+h)


def doubled(key):
    name = key + "_32"
    if name not in SIZES:
        with Image.open(TEXTURES / (key+".png")) as src:
            assert src.size == (16,16)
            tile = Image.new("RGB",(32,32))
            for pos in ((0,0),(16,0),(0,16),(16,16)):
                tile.paste(src,pos)
            paint(name,tile)
    return name


class Model:
    def __init__(self, name, particle="steel", size=16):
        self.name, self.particle, self.size = name, particle, size
        self.elements = []
        self.used = {particle}

    def box(self, name, a, b, tex, *, omit=(), rotate=None, light=False, **panels):
        assert all(0 <= m < n <= self.size for m, n in zip(a, b)), (name, a, b)
        faces = {}
        for face in DIRECTIONS:
            if face in omit:
                continue
            key = panels.get(face, tex)
            if isinstance(key, tuple):
                key, w, h = key
                uv = [0, 0, w, h]
            else:
                axes = ((0,1),(2,1),(0,1),(2,1),(0,2),(0,2))[DIRECTIONS.index(face)]
                if max(b[i]-a[i] for i in axes)>SIZES[key]:
                    key = doubled(key)
                uv = face_uv(face, a, b, key)
            self.used.add(key)
            n = SIZES[key]
            faces[face] = {"uv": [clean_number(16*i/n) for i in uv], "texture": "#" + key}
        element = {"name": name, "from": list(a), "to": list(b), "faces": faces}
        if light:
            element["shade"] = False
        if rotate:
            axis, angle, origin = rotate
            element["rotation"] = {"origin": origin, "axis": axis, "angle": angle, "rescale": False}
        self.elements.append(element)

    def json(self, offset=(0, 0, 0)):
        # Coplanar, outward-facing rectangles can flicker at grazing angles.
        for a,b in itertools.combinations(self.elements,2):
            if a.get("rotation") != b.get("rotation"):
                continue
            for face,axis,end in (("north",2,"from"),("south",2,"to"),("east",0,"to"),
                                  ("west",0,"from"),("up",1,"to"),("down",1,"from")):
                if face in a["faces"] and face in b["faces"] and a[end][axis] == b[end][axis]:
                    assert any(min(a["to"][j],b["to"][j]) <= max(a["from"][j],b["from"][j])
                               for j in range(3) if j!=axis), (self.name,face,a["name"],b["name"])
        textures = {name: TAG + "factory07/" + name for name in sorted(self.used)}
        textures["particle"] = textures[self.particle]
        elements = []
        for e in self.elements:
            translated = dict(e)
            for k in ("from", "to"):
                translated[k] = [clean_number(x+y) for x, y in zip(e[k], offset)]
            if "rotation" in e:
                rot = e["rotation"]
                translated["rotation"] = dict(rot, origin=[x+y for x, y in zip(rot["origin"], offset)])
            elements.append(translated)
        return {"parent": "minecraft:block/block", "ambientocclusion": False,
                "textures": textures, "elements": elements}

    def export(self, *, facing=True, lights=()):
        name = self.name
        variants, parts = {}, []
        for i, direction in enumerate(FRONT if facing else ("",)):
            suffix = "_" + direction if self.size == 32 and i else ""
            if i == 0 or suffix:
                # Blockstate rotations use the centre of the *anchor* cell.
                # Resolve the other quadrants into legal [-16,32] coordinates.
                offset = ((0, 0, 0), (0, 0, -16), (-16, 0, -16), (-16, 0, 0))[i]
                save_json(ROOT / "models/block" / (name + suffix + ".json"), self.json(offset))
            variant = {"model": TAG + name + suffix}
            if i:
                variant["y"] = 90*i
            if lights:
                parts.append({"when": {"facing": direction}, "apply": variant})
                for key, model in lights:
                    parts.append({"when": {"facing": direction, key: "true"},
                                  "apply": {"model": TAG + model.name, "y": i*90}})
            else:
                variants["facing="+direction if facing else ""] = variant
        for _, model in lights:
            save_json(ROOT / "models/block" / (model.name + ".json"), model.json())
        save_json(ROOT / "blockstates" / (name + ".json"),
                  {"multipart": parts} if lights else {"variants": variants})
        item = {"parent": TAG + name}
        if self.size == 32:
            # Centre all item transforms on the module, not the anchor cell.
            item = self.json((-8, -8, -8))
        item["display"] = {}
        for context, angles, scale, translation in [
            ("gui", [28, 216, 0], 0.605, [0, 0, 0]),
            ("ground", [0, 0, 0], 0.27, [0, 3, 0]),
            ("fixed", [0, 180, 0], 0.48, [0, 0, 0]),
            ("firstperson_righthand", [0, 225, 0], 0.40, [0, 0, 0]),
            ("firstperson_lefthand", [0, 45, 0], 0.40, [0, 0, 0]),
            ("thirdperson_righthand", [75, 45, 0], 0.36, [0, 2.5, 0]),
            ("thirdperson_lefthand", [75, 45, 0], 0.36, [0, 2.5, 0])
        ]:
            item["display"][context] = {"rotation": angles, "translation": translation,
                                       "scale": [scale*16/self.size]*3}
        save_json(ROOT / "models/item" / (name + ".json"), item)


def housing(m, base, trim, side, *, roof="armor"):
    """Armoured edge guards, inlaid sides and a rear grille shared by portable cases."""
    b = m.box
    b("Shell", (1, 1, 1), (15, 15, 15), base, up=(roof,16,16))
    for x in (0, 13):
        for z in (0, 13):
            b("Boot", (x, 0, z), (x+3, 2.25, z+3), "black", up=trim)
            b("Corner cap", (x, 13.75, z), (x+3, 16, z+3), trim, up="zinc")
    for x in (.25, 13.75):
        for z in (.25, 13.75):
            b("Stanchion", (x, 2.25, z), (x+2, 13.75, z+2), trim, omit=("up","down"))
    for x in (.5, 15):
        b("End plate", (x, 2.5, 2.25), (x+.5, 13.5, 13.75), base,
          west=(side,12,11), east=(side,12,11))
    b("Heat sink", (3, 3, 15), (13, 10, 15.5), "blued", south=("louver",10,7))
    b("Service rail", (3, 12, 15), (13, 13, 15.75), trim, up="zinc")


def hardpoint():
    # Cold white contrast marks the default, cyan the secondary, amber the wingtip.
    base = "weapon_hardpoint_placeholder"
    variants = {}
    im = metal(IRON, worn=True)
    p = ImageDraw.Draw(im)
    for i in (2, 13):
        p.line((i, 0, i, 15), DARK)
    hazard(p, (0, 1, 16, 3))
    hazard(p, (0, 12, 16, 3))
    for dx in (0, 5):
        p.line((10-dx, 5, 6-dx, 8, 10-dx, 10), LEMON, 2)
    paint("mount_side", im)
    paint("mount_east", im.transpose(Image.Transpose.FLIP_LEFT_RIGHT))
    for index, kind in enumerate(("primary", "secondary", "wingtip")):
        suffix = "" if not index else "_" + kind
        target = "reticle_" + kind
        top = "bore_" + kind
        color = ("#f0f5ec", CYAN, LEMON)[index]
        im = metal("#384548", worn=True)
        p = ImageDraw.Draw(im)
        edge(p, 0, 0, 16, 16, IRON)
        p.ellipse((2, 2, 13, 13), outline=BLACK, width=3)
        p.ellipse((3, 3, 12, 12), outline=color)
        for j in (7, 8):
            for k in (0, 10):
                p.line((k, j, k+5, j), color)
                p.line((j, k, j, k+5), color)
        hazard(p, (0, 0, 5, 2))
        hazard(p, (11, 0, 5, 2))
        hazard(p, (0, 14, 5, 2))
        hazard(p, (11, 14, 5, 2))
        paint(target, im)
        im = metal("#354449", worn=True)
        p = ImageDraw.Draw(im)
        for i in (0, 13):
            hazard(p, (i, 0, 3, 16))
        p.line((3, 0, 3, 15), BLACK)
        p.line((12, 0, 12, 15), BLACK)
        for i in range(4):
            p.line((7-i, 1+i, 8+i, 1+i), color)
        p.rectangle((6, 5, 9, 11), color)
        for i in range(index+1):
            p.line((6, 13+i, 9, 13+i), color)
        paint(top, im)
        paint(top+"_under", im.transpose(Image.Transpose.FLIP_TOP_BOTTOM))
        model = Model(base+suffix, "armor")
        b = model.box
        b("Mounting socket", (.5,.5,.5), (15.5,15.5,15.5), "armor",
          north=(target,16,16), west=("mount_side",16,16), east=("mount_east",16,16),
          up=(top,16,16), down=(top+"_under",16,16), south=("louver",14,14))
        b("Bore sight", (7,7,.125), (9,9,.5), "brake", north="caution", light=True)
        for x in (0, 13):
            for y in (0, 13):
                b("Corner lug", (x,y,.25), (x+3,y+3,16), "blued", north="warning", south="steel")
                b("Mounting bolt", (x+.5,y+.5,0), (x+2.5,y+2.5,.25), "zinc", omit=("south",))
        for z in (12, 9, 6)[:index+1]:
            b("Index mark", (6,15.5,z), (10,16,z+1), "caution")
        for direction, rot in zip((*FRONT,"up","down"), ({},{"y":90},{"y":180},{"y":270},{"x":270},{"x":90})):
            variants[f"facing={direction},type={kind}"] = {"model":TAG + model.name, **rot}
        save_json(ROOT/"models/block"/(model.name+".json"), model.json())
    save_json(ROOT/"models/item"/(base+".json"), {"parent":TAG+base,
              "display":{"gui":{"rotation":[28,216,0],"scale":[.59]*3,"translation":[0,0,0]}}})
    save_json(ROOT/"blockstates"/(base+".json"), {"variants":variants})


def dispatch():
    im = metal(IRON, worn=True)
    p = ImageDraw.Draw(im)
    edge(p, 0, 0, 12, 11, IRON)
    p.rectangle((1,2,10,7), BLACK)
    for i in range(2, 11, 2):
        p.line((i,3,i,6), IRON)
        p.point((i,3), LIP)
    hazard(p, (1, 8, 10, 2))
    paint("conduit", im)
    im = metal("#042727", 32)
    p = ImageDraw.Draw(im)
    edge(p, 0, 0, 20, 11, TEAL)
    p.line((10,1,10,9), TEAL)
    for i in range(3):
        p.line((5-i,7-i,5+i,7-i), CYAN)
        p.line((15-i,3+i,15+i,3+i), LEMON)
    p.line((5,2,5,6), CYAN)
    p.line((15,4,15,8), LEMON)
    p.line((2,8,8,8), TEAL)
    p.line((12,2,18,2), TEAL)
    p.line((2,1,4,1), "#83ffdb")
    paint("transfer", im)
    m = Model("logistics_dispatch_terminal")
    b = m.box
    housing(m, "steel", "blued", "conduit")
    b("Display gasket", (2.25,6.5,0.5), (13.75,13.5,1), "blued", up="zinc")
    b("Flow diagram", (3,7,.25), (13,12.5,.5), "black",
      north=("transfer",20,11), light=True)
    b("Ejection aperture", (2.25,2,.25), (13.75,5,1), "black",
      north=("louver",11.5,3.5))
    b("Feed lip", (3,1,0), (13,2,1), "steel", north="warning", up="zinc")
    b("Diagnostic panel", (2.25,5,.375), (13.75,6.5,1), "blued", up="steel")
    lights = []
    for x, state, color in ((9, "input", "mint"), (4, "output", "caution")):
        b("Dark cell", (x,5.25,.125), (x+3,6.25,.375), "black", omit=("south",))
        lamp = Model(m.name+"_"+state)
        lamp.box("Light", (x,5.25,0), (x+3,6.25,.125), color, light=True, omit=(*FRONT[1:],"up","down"))
        lights.append((state,lamp))
    # Dark exterior, slotted top roller bed and a separate rear service connector.
    b("Belt well", (3,15,3), (13,15.125,13), "black")
    for x in (2, 13):
        b("Rub rail", (x,15,3), (x+1,16,13), "zinc")
    for z in (3.5, 5.5, 7.5, 9.5, 11.5):
        b("Feed roller", (3.25,15.125,z), (12.75,15.625,z+1.125), "blued", up="steel")
    for x in (0,15.5):
        b("Intake lip", (x,3.5,2.5), (x+.5,4.5,13.5), "blued", up="zinc")
        b("Hoist strip", (x,10.5,2.5), (x+.5,11.25,13.5), "blued", up="steel")
    m.export(lights=lights)


def barracks():
    im = metal("#626948", worn=True)
    p = ImageDraw.Draw(im)
    edge(p,0,0,12,11,MOSS)
    bolts(p,12,11,MOSS)
    vent(p,3,2,6,4)
    p.rectangle((3,7,8,9), "#313e2a")
    scrawl(p,4,8,4,1)
    paint("army_end", im)
    im = metal(MOSS)
    p = ImageDraw.Draw(im)
    edge(p, 0, 0, 12, 10, MOSS, 42)
    for j, row in enumerate((".....##.....", ".....##.....", "....####....", "############",
                             "..########..", "...######...", "...##..##...", "..##....##..")):
        for i, letter in enumerate(row):
            if letter == "#":
                p.point((i,j+1), BONE)
    paint("insignia", im)
    im = metal(MOSS, worn=True)
    p = ImageDraw.Draw(im)
    edge(p,0,0,16,16,MOSS)
    for i in (2,11):
        p.rectangle((i,2,i+2,13), "#495033")
        p.line((i+1,2,i+1,13), HAZE)
    paint("cap", im)
    m = Model("barracks_core","army")
    b = m.box
    housing(m,"army","olive","army_end",roof="cap")
    b("Star plate", (2.25,4.5,.25), (13.75,13.5,1), "olive", north=("insignia",12,10))
    b("Transceiver", (2.25,1,.5), (13.75,4.5,1), "blued", north=("louver",11.5,3.5))
    for x in (3, 11.5):
        b("Metal hasp", (x,10,0), (x+1.5,14.5,1.5), "zinc", down="black", up="cream")
    for x, key in ((4,"caution"),(6,"mint")):
        b("Ready lamp", (x,3,0), (x+1.25,4,.5), key, omit=("south",), light=True)
    b("Helmet tag", (8.25,1.75,0), (10.75,3.75,.5), "khaki", omit=("south",))
    b("Carry grip", (5,15.5,7), (11,16,9), "blued", up="black")
    for x in (3.5, 11):
        b("Grip hinge", (x,15,6.5), (x+1.5,16,9.5), "zinc")
    for x in (.25,15.25):
        for y in (6.5,11.5):
            b("Rib", (x,y,2.5), (x+.5,y+.75,13.5), "olive", up="khaki")
    m.export()


def radar_pixels(w, h, runway=False):
    im = metal("#082928",32)
    p = ImageDraw.Draw(im)
    cx, cy, r = (w-1)//2, h//2, h//2-1
    for x in range(cx%4,w,4):
        p.line((x,0,x,h-1), "#103f3e")
    for y in range(cy%4,h,4):
        p.line((0,y,w-1,y),"#103f3e")
    for k in (r, r//2):
        p.ellipse((cx-k,cy-k,cx+k,cy+k),outline="#48977b")
    p.line((cx,0,cx,h-1), TEAL)
    p.line((0,cy,w-1,cy), TEAL)
    for i in range(4):
        p.line((cx,cy,cx+r-i,cy-i-3), ("#17493f","#28634a","#3c8b61", CYAN)[i])
    led(p,cx-4,cy-r//2)
    led(p,cx+1,cy+3,LEMON)
    led(p,cx+6,cy-4)
    scrawl(p,1,1,4,1,CYAN)
    if runway:
        p.line((cx-1,cy+1,cx-4,cy+6), BONE)
        p.line((cx+1,cy+1,cx-2,cy+6), BONE)
        for i in (0, 2, 4):
            p.point((cx-i//2,cy+i+1), LEMON)
        p.rectangle((w-4,1,w-2,h-3), "#132f2e")
        for i in (2,4,6,8,10):
            p.line((w-4,i,w-3,i), TEAL if i>6 else CYAN)
    edge(p,0,0,w,h,"#31765c")
    return im


def airport():
    paint("runway",radar_pixels(24,16,True))
    im = metal("#394951")
    p = ImageDraw.Draw(im)
    edge(p,0,0,11,11,IRON)
    bolts(p,11,11,IRON)
    vent(p,3,2,5,4)
    p.rectangle((3,7,7,9), BLACK)
    led(p,4,8)
    paint("air_side",im)
    im = metal("#283537",32)
    p = ImageDraw.Draw(im)
    for i in range(1,21,3):
        for j in range(1,6,2):
            p.line((i,j,i+1,j), LIP)
    led(p,22,1)
    led(p,22,3,LEMON)
    paint("keys",im)
    m = Model("airport_control","marine")
    b = m.box
    b("Console base",(0,0,0),(16,2.75,16),"blued",north="warning",south="warning",
      east="warning",west="warning",up="steel")
    b("Desk",(0.5,2.75,0.5),(15.5,4.5,15.5),"marine")
    b("Keyboard",(2,4.5,.75),(14,4.875,4.25),"black",up=("keys",24,7))
    b("Terminal",(1,4.5,4.5),(15,14.5,15),"blued",omit=("up","down"),
      west=("air_side",11,11),east=("air_side",11,11),south=("louver",14,10))
    b("Scope",(2,5.5,4.25),(14,13.5,4.5),"black",north=("runway",24,16),light=True)
    b("Sun visor",(.5,14.5,3),(15.5,15.5,15.5),"steel",up="marine",north="zinc")
    b("Ventilation",(3,15.5,7),(11,16,13),"blued",up=("louver",8,6))
    for x in (.5,14.5):
        b("Side guard",(x,4.5,3.75),(x+1,14.5,6),"steel",north="enamel")
        b("Rear guard",(x,4.5,13.75),(x+1,14.5,15.5),"steel",south="enamel")
    b("Beacon",(12,15.5,12),(14,16,14),"brake",light=True)
    b("Task radio",(1,3.25,0),(4.5,4.25,.5),"black",north="teal")
    b("Key",(11,3.25,0),(14.5,4.25,.5),"black",north="caution")
    m.export()


def skid(m, timber=False):
    b = m.box
    for x in (1,14,27):
        b("Pallet foot", (x,0,1),(x+4,3,31),"spruce" if timber else "track",omit=("up",))
    b("Deck",(1,3,.5),(31,4,31.5),"oak_32" if timber else "steel",
      up="pallet" if timber else "girder")
    for x in (.5,29.5):
        b("Crash runner",(x,1,0),(x+2,4.5,32),"blued",north="caution",south="caution",up="steel")
    for z in (0,30):
        b("Tie-down",(2.5,1,z),(29.5,3,z+2),"steel",
          north="warning_long",south="warning_long")


def fob():
    paint("scan",radar_pixels(14,10))
    im = metal("#5d6347")
    p = ImageDraw.Draw(im)
    edge(p,0,0,12,7,MOSS)
    p.rectangle((1,1,5,4), DARK)
    led(p,2,2)
    led(p,3,3,TEAL)
    p.rectangle((7,2,9,4), BLACK)
    p.point((8,2), BONE)
    scrawl(p,1,5,4,1,HAZE)
    paint("vhf",im)
    im = metal("#2f4140",32,True)
    p = ImageDraw.Draw(im)
    for x in range(2,30,4):
        p.rectangle((x,1,x+2,4), BLACK)
        p.line((x,2,x+2,2), LIP)
    for y in range(6,29,4):
        p.line((1,y,30,y),TEAL)
        for x in range(1,30,5):
            p.point((x,y),CYAN)
    paint("console",im)
    im = metal("#5a6346",32,True)
    p = ImageDraw.Draw(im)
    for y in (0,10,20):
        edge(p,0,y,20,10,MOSS)
        vent(p,3,y+3,14,4)
    paint("radio_back",im)
    m = Model("fob_core","army",32)
    skid(m)
    b=m.box
    # Left cabinet, plot scope and analogue VHF controls.
    b("Radar rack", (2.5,4,7),(19,23,28),"olive",west=("radio_back",21,19),south="louver")
    b("Radar glass", (4,11,6.75),(18,21,7),"black", north=("scan",14,10),light=True)
    b("Scope hood", (2,21.5,5),(19.5,23.5,28.5),"army",up="case",north="khaki")
    b("Tuning shelf", (3.75,9.5,5.75),(18,10.75,7),"blued",up="steel")
    b("Pilot lamp", (14,9.6,5.5),(17,10.6,5.75),"pilot",light=True)
    b("Power bank", (4,4.5,6.5),(18,9,7),"steel",north=("console",14,5))
    for x in (2.25,18):
        b("Aluminium upright",(x,4,6),(x+1.25,21.5,8),"army",north="khaki",omit=("down",))
    for z in (8.25,24.75):
        b("Handle",(1,11,z),(2.5,17,z+1.5),"blued",west="steel")
    for z in (6.5,25.5):
        b("Lift bar",(6,24,z),(15,24.75,z+1.25),"black")
        for x in (5,15):
            b("Lift eye",(x,23.5,z),(x+1,25,z+1.25),"steel",up="zinc")
    # Right stepped stack, writing shelf, coiled lead and open ventilation.
    b("Top transceiver", (19.5,12,6),(30,19.25,26.5),"army",
      north=("vhf",12,7),east=("radio_back",20,8),south=("louver",10.5,7))
    b("Lower transceiver", (19,4,5.5),(30.5,11.5,28),"army",
      north=("vhf",12,7),east=("radio_back",20,8),south=("louver",11.5,7))
    for y in (11.5,19.25):
        b("Electronics gasket",(19,y,5),(30.5,y+.5,27),"blued")
    for y in (6,14):
        b("Tuning knob",(21,y,4.75),(23,y+2,6),"blued",north="zinc")
        b("Signal",(24.5,y,5),(26,y+1,6),"pilot",light=True)
    b("Fold-out desk",(2.5,7.5,1),(18.5,9.5,6.5),"army",up=("console",16,5),north="khaki")
    for x in (3,16.5):
        b("Desk brace",(x,4,3),(x+1.25,7.5,5),"blued")
    for z in (9,11,13):
        b("Cooler",(30.5,5,z),(31.5,11,z+1),"blued",east="steel")
    b("Harness",(30.5,7,15),(31.5,8,26),"black")
    b("Harness riser",(30,8,24),(31.5,15,26),"black")
    b("Cabinet rear",(4,5,28),(17,16,30),"blued",south="case")
    b("Lock",(6,10,30),(15,11,31),"steel",up="zinc")
    # Twin whips and articulated microwave receiver.
    for x,z,h in ((3,24,32),(5,19,30.5)):
        b("Aerial socket",(x-.75,23.5,z-.75),(x+.75,25.5,z+.75),"blued")
        b("Whip aerial",(x-.25,25.5,z-.25),(x+.25,h,z+.25),"steel",north="black",up="zinc")
    b("Pedestal",(21,19.75,14),(28,21,20),"steel",up="zinc")
    b("Hinge",(23,21,15),(26,26,18),"blued")
    b("Crossbar",(21,22,14.75),(28,24,17),"steel")
    tilt = ("x",22.5,(24.5,26,15))
    for j,(x0,y0,x1,y1) in enumerate(((21.5,21,27.5,23),(19.5,23,29.5,29),(21.5,29,27.5,31))):
        b("Dish",(x0,y0,14),(x1,y1,15), "army",north="khaki",rotate=tilt)
    for x in (19.5,28):
        b("Collector lip",(x,23,13),(x+1.5,29,14), "khaki",north="zinc",rotate=tilt)
    for y in (21,29.5):
        b("Collector lip",(21.5,y,13),(27.5,y+1.5,14), "khaki",north="zinc",rotate=tilt)
    b("Feed",(24,25.5,10),(25,26.5,14), "blued",rotate=tilt)
    b("Waveguide",(23.5,25,9),(25.5,27,10),"steel",north="cream",rotate=tilt)
    m.export()
    save_json(ROOT/"blockstates/fob_core_part.json",{"variants":{"":{"model":TAG+"fob_core_part"}}})
    save_json(ROOT/"models/block/fob_core_part.json",{"textures":{"particle": TAG+"factory07/army"},"elements":[]})


def materials():
    im = metal("#987044",32,True)
    p = ImageDraw.Draw(im)
    for z in range(0,32,4):
        p.line((0,z,31,z), "#422f20")
        p.line((0,z+1,31,z+1), "#c49860")
        for x in (3,15,28):
            p.point((x,z+2), DARK)
        for x in (6,19):
            p.line((x,z+2,x+z%5,z+2), "#7c5636")
    paint("pallet",im)
    im = metal("#865b36",16,True)
    p = ImageDraw.Draw(im)
    for z in range(0,16,4):
        p.line((0,z,15,z),"#53371e")
        p.line((0,z+1,15,z+1),"#a97f4d")
    p.line((1,2,13,14),"#45362b",3)
    p.line((2,2,14,14),"#c39259",2)
    p.line((13,2,1,14),"#45362b",3)
    p.line((14,2,2,14),"#c39259",2)
    p.rectangle((5,6,10,10), "#43382f")
    scrawl(p,6,7,4,2)
    edge(p,0,0,16,16,"#b08251")
    bolts(p,16,16,IRON)
    paint("crate", im)
    im = metal("#647174",32,True)
    p = ImageDraw.Draw(im)
    for i in range(0,32,3):
        p.line((0,i,31,i), "#273034")
        p.line((0,i+1,31,i+1), "#94a0a1")
        for x in range(1,32,5):
            p.point((x,i+1),DARK)
    paint("plates",im)
    m=Model("industrial_materials","girder",32)
    b=m.box
    skid(m,True)
    b("Armour stock", (2.5,4,1),(17.5,13,31),"plates",up="armor",
      north=("plates",15,9),south=("plates",15,9))
    for z in (3,16,28):
        b("Steel tie",(2,4.5,z),(18,13.25,z+1),"blued")
    # Open flanges and webs stay readable when the module is carried as an item.
    for x in (18,24):
        for y in (4,10,16):
            for yy in (y,y+5):
                b("Flange",(x,yy,.5),(x+5.75,yy+1,31.5),"girder",north="zinc",south="zinc")
            b("Web",(x+2,y+1,.5),(x+3.75,y+5,31.5),"steel",north="zinc",south="zinc")
    for z in (5.5,24.5):
        b("Amber band",(17.75,4.125,z),(30,22.25,z+2),"caution",east="strap",up="caution")
        b("Tensioner",(30,11,z-.5),(30.75,15,z+2.5),"blued",east="steel")
        b("Clip",(30.75,12,z),(31,14,z+2),"zinc")
    # Packing case at the rear, taller marked crate at the front.
    for z,h in ((1.75,28),(16.75,26)):
        b("Crate",(2.5,13.25,z),(17.5,h,z+13.5),"crate",north=("crate",16,16),omit=("down",),
          south=("crate",16,16),east=("crate",16,16),west=("crate",16,16),up="pallet")
        for y in (13.25,h-1.125):
            b("Steel corners",(2.25,y,z-.25),(17.75,y+1.25,z+13.75),"blued",up="steel")
        for x in (3.5,14.5):
            b("Lashing",(x,13.125,z-.5),(x+1.5,h+.375,z+14),"caution",north="strap",south="strap")
            b("Buckle",(x-.25,19,z-.75),(x+1.75,21.5,z),"steel",north="zinc")
    b("Loaded tools",(18.5,22.25,9.5),(29,28.75,21.5),"army",
      north=("vhf",12,7),east=("army_end",12,11),up="case")
    b("Chest lid",(18.25,28.75,9.25),(29.25,29.75,21.75),"olive",up="army")
    for z in (11,19):
        b("Lid band",(18,22.125,z),(29.5,30,z+1.5),"steel",up="blued")
    m.export(facing=False)



def fuel():
    im = metal("#626c43",32,True)
    p = ImageDraw.Draw(im)
    for x in (4,23):
        for k,col in enumerate((BLACK, RUST, "#f97534", LEMON, DARK)):
            p.line((x+k,0,x+k,31),col)
    paint("tank",im)
    im = metal("#333d3f")
    p = ImageDraw.Draw(im)
    p.ellipse((0,0,8,8),fill=BONE,outline=BLACK)
    p.arc((1,1,7,7),181,355,fill=DARK)
    p.arc((1,1,7,7),300,355,fill=RUST)
    p.line((4,4,5,2),RUST)
    p.point((4,4),DARK)
    paint("psi",im)
    im = metal("#5d6744")
    p = ImageDraw.Draw(im)
    p.polygon(((4,0),(8,4),(4,8),(0,4)),fill=RUST,outline=BONE)
    p.polygon(((3,5),(3,3),(4,4),(4,2),(5,3),(5,5),(4,6)),fill=LEMON)
    paint("flammable",im)
    im = metal("#727644",worn=True)
    p = ImageDraw.Draw(im)
    edge(p,0,0,6,8,MOSS)
    p.line((1,1,4,6),tone(MOSS,-21))
    p.line((1,6,4,1),tone(MOSS,-21))
    p.rectangle((2,3,3,4), HAZE)
    paint("jerry",im)
    m=Model("fuel_supply","army",32)
    b=m.box
    skid(m)
    for x in (4,24):
        b("Saddle", (x+.125,4,11),(x+3.875,6.75,25),"blued",omit=("down",))
        for z in (8.75,24):
            b("Cradle",(x,4,z),(x+4,9.5,z+3.25),"steel",north="caution",south="caution")
    # Four intersecting beams describe a regular octagon. Stagger the end
    # plates by 1/16 model pixel to avoid coincident depth at each seam.
    h=11*math.tan(math.pi/8)
    for j,angle in enumerate((0,-45,45)):
        d=j/16
        b("Tank wall",(3+d,16-h,7),(29-d,16+h,29),"tank",east="army",west="army",
          omit=("up","down"),rotate=("x",angle,(16,16,18)) if angle else None)
    b("Tank crown",(3.1875,5,18-h),(28.8125,27,18+h),"tank",east="army",west="army",
      omit=("north","south"))
    b("Pressure bezel",(29,11,13),(30,21,23),"blued",up="steel")
    b("Pressure gauge",(30,11.5,13.5),(30.5,20.5,22.5),"black",east=("psi",9,9))
    b("Fuel outlet",(2,13,15),(3,19,21),"steel",west="blued")
    b("Hose",(1,9,17),(2,17,19),"black")
    b("Hose fitting",(.5,8,16.5),(2.5,10,19.5),"copper")
    b("Hazard placard",(11.5,11.5,6.75),(20.5,20.5,7),"olive",north=("flammable",9,9))
    b("Valve seat",(12,27,14),(20,28,22),"olive",up="steel")
    b("Valve",(14,28,16),(18,29,20),"blued",up="copper")
    b("Spindle",(15.5,29,17.5),(16.5,32,18.5),"zinc")
    for x in (12.5,18):
        b("Hand wheel",(x,30,14.5),(x+1.5,31.25,21.5),"brake")
    for z in (14.5,20):
        b("Hand wheel",(14,30,z),(18,31.25,z+1.5),"brake")
    b("Cross pin",(14,30,17.25),(18,31.25,18.75),"brake")
    b("Oil dip cap",(22,27,16),(25,28,19),"blued",up="caution")
    for x in (3,10,17,24):
        b("Jerrycan",(x,4,1.5),(x+5.75,11.75,6.25),"army",north=("jerry",6,8))
        b("Handle",(x+2,12.5,3.5),(x+5,13,4.5),"olive",up="khaki")
        for d in (2,4.5):
            b("Handle leg",(x+d,11.75,3.5),(x+d+.5,12.5,4.5),"olive")
        b("Cap",(x+.25,11.75,3),(x+1.75,12.5,5),"brake",up="caution")
    for x in (2.5,15.875,29.75):
        b("Rack post",(x,4,.5),(x+.875,10,1.5),"blued",up="steel")
    b("Retainer",(2,6,0),(30.75,7,.5),"steel",up="zinc")
    m.export(facing=False)


def verify():
    """Check the generated files exactly as selected by blockstate rotations."""
    count, faces = 0,0
    names = ("logistics_dispatch_terminal","weapon_hardpoint_placeholder","barracks_core",
             "airport_control","industrial_materials","fuel_supply","fob_core","fob_core_part")
    for index, name in enumerate(names):
        limit = 16 if index<4 else 32
        state = json.loads((ROOT/"blockstates"/(name+".json")).read_text(encoding="utf8"))
        rules = list(state.get("variants",{}).values()) or [part["apply"] for part in state["multipart"]]
        assert len(rules)==(12,18,4,4,1,1,4,1)[index]
        if not name.endswith("_part"):
            rules.append({"item":name})
        for rule in rules:
            item = "item" in rule
            path = ("item/"+name if item else rule["model"].replace(TAG,"block/"))+".json"
            model = json.loads((ROOT/"models"/path).read_text(encoding="utf8"))
            if item and "elements" not in model:
                assert model["parent"] == TAG + name
                continue
            textures = model["textures"]
            assert all(key.startswith(TAG+"factory07/") and key.split("/")[-1] in SIZES
                       for key in textures.values())
            for el in model["elements"]:
                a,b = el["from"],el["to"]
                assert all(-16 <= u < v <= 32 for u,v in zip(a,b))
                assert el["faces"]
                for face,props in el["faces"].items():
                    u,v,s,t=props["uv"]
                    assert 0<=u<s<=16 and 0<=v<t<=16 and props["texture"][1:] in textures, (el,face)
                    faces+=1
                for x,y,z in itertools.product(*zip(a,b)):
                    if r:=el.get("rotation"):
                        assert r["axis"]=="x" and r["angle"] in (-45,-22.5,22.5,45)
                        _,oy,oz=r["origin"]
                        c,s=math.cos(math.radians(r["angle"])),math.sin(math.radians(r["angle"]))
                        y,z=oy+c*(y-oy)-s*(z-oz),oz+s*(y-oy)+c*(z-oz)
                    for _ in range(rule.get("x",0)//90):
                        y,z=z,16-y
                    for _ in range(rule.get("y",0)//90):
                        x,z=16-z,x
                    if item:
                        d=(limit-16)/2
                        x,y,z=x+d,y+d,z+d
                    assert all(-.0001<=i<=limit+.0001 for i in (x,y,z)), (path,rule,el,x,y,z)
                count+=1
    print(f"{len(names)} blockstates, {len(SIZES)} sprites, {count} elements / {faces} faces across variants and items verified")


if __name__ == "__main__":
    common_art()
    hardpoint()
    dispatch()
    barracks()
    airport()
    fob()
    materials()
    fuel()
    verify()
