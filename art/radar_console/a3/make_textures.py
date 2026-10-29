"""PL-008 A3: A+ block / part textures for src/main/resources (palette = A1 card §3.4, art/pl008-console-a1).

Panel / desk / side / core front are the A+ drafts (textures_draft/a_plus, read from git); part sprites are drawn here
at 16 texel so they map onto the 3D part meshes (ConsolePartMesh) as top-face / side-strip UV. Light from top-left.
Run from the repo root:  python3 art/radar_console/a3/make_textures.py
"""
import io
import subprocess
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[3]
OUT = ROOT / "src/main/resources/assets/radaraddon/textures/block/console"
ART_REV = "8dbaf284"  # origin/art/pl008-console-a1
DRAFT = "art/radar_console/textures_draft/a_plus/"

def hx(s, a=255):
    s = s.lstrip("#")
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), a)

PANEL = [hx(c) for c in ("3E4840", "5F6B61", "8A978A", "AEBAAB")]
BAKE = [hx(c) for c in ("151514", "262521", "3B3833", "5E5A52")]
# A3 r2（用户："怎么都黑黑的"）：旋钮 / 手轮用提亮的灰胶木，外壳用机柜同系灰绿漆，铭牌铝底
KNOB = [hx(c) for c in ("2E2C28", "4A4740", "6A665C", "938E80")]
HOUSING = [hx(c) for c in ("323A34", "4A564D", "68766B", "8E9C8F")]
ALU = [hx(c) for c in ("8E9290", "B4B8B4", "CDD0CB", "E6E8E3")]
CHROME = [hx(c) for c in ("4E5355", "7E8587", "AEB4B5", "DDE2E1")]
RUBBER = [hx(c) for c in ("161816", "262926", "383C38", "4A4F4A")]
RED = [hx(c) for c in ("4A120E", "8E241C", "C4392C", "E86A58")]
DIAL = [hx(c) for c in ("8C8470", "C9C1A6", "E6DFC8", "F6F1E2")]
NEEDLE = hx("B0281E")
LEATHER = [hx(c) for c in ("3A2018", "5A3326", "7A4733", "9A6248")]
LAMP = {"green": [hx("2C5230"), hx("3FCF5A"), hx("B8FFC4")],
        "amber": [hx("5E4418"), hx("FFAA30"), hx("FFE2A8")],
        "red": [hx("5E2018"), hx("F0503E"), hx("FFC0B0")]}
LABEL_BG, LABEL_FG = hx("1B1E1B"), hx("A9B0A3")
CRT_OFF = hx("0E0B07")


def noise(x, y, seed=0):
    v = (x * 73856093) ^ (y * 19349663) ^ (seed * 83492791)
    return ((v >> 3) & 0xFF) / 255.0


def ramp_img(r, seed=0, size=16, streak=False):
    im = Image.new("RGBA", (size, size))
    for y in range(size):
        for x in range(size):
            n = noise(x if not streak else 0, y if streak else y, seed)
            i = 1 if n < 0.55 else 2 if n < 0.92 else (0 if seed % 2 else 3)
            if x == 0 or y == 0:
                i = min(3, i + 1)
            if x == size - 1 or y == size - 1:
                i = max(0, i - 1)
            im.putpixel((x, y), r[i])
    return im


def disc(im, cx, cy, r, col, ring=None, rw=1.0):
    for y in range(im.size[1]):
        for x in range(im.size[0]):
            # A3 r3（用户：圆形少一点 / 改多边形）：正八边形度量，不画圆
            dx, dy = abs(x + .5 - cx), abs(y + .5 - cy)
            d = max(dx, dy, (dx + dy) / 2 ** .5)
            if d <= r:
                im.putpixel((x, y), col if ring is None or d < r - rw else ring)


def knob_top():
    im = Image.new("RGBA", (16, 16), KNOB[1])
    disc(im, 8, 8, 8, KNOB[1], KNOB[0], 1.2)
    # 铝帽 + 白指示线（12 点钟，随几何转）
    disc(im, 8, 8, 4.2, ALU[2], ALU[0], 0.8)
    disc(im, 6.8, 6.8, 1.6, ALU[3])
    for y in range(1, 8):
        im.putpixel((7, y), (250, 248, 238, 255)); im.putpixel((8, y), DIAL[2])
    return im


def knob_skirt():
    im = Image.new("RGBA", (16, 16), CHROME[1])
    disc(im, 8, 8, 8, CHROME[2], CHROME[0], 1.0)
    disc(im, 8, 8, 5, CHROME[1])
    import math
    for k in range(11):  # 11 detents, -135..+135 deg
        a = math.radians(-135 + 27 * k)
        x, y = 8 + 6.2 * math.sin(a), 8 - 6.2 * math.cos(a)
        im.putpixel((int(x), int(y)), CHROME[3] if k in (0, 5, 10) else BAKE[0])
    return im


def button(col, pressed):
    im = Image.new("RGBA", (16, 16), col[1] if pressed else col[2])
    for i in range(16):
        im.putpixel((i, 15), col[0]); im.putpixel((15, i), col[0])
        if not pressed:
            im.putpixel((i, 0), col[3]); im.putpixel((0, i), col[3])
    if not pressed:
        for x in range(2, 5):
            for y in range(2, 4):
                im.putpixel((x, y), col[3])
    return im


def lamp(colour, on):
    off, lit, hot = LAMP[colour]
    im = Image.new("RGBA", (16, 16), lit if on else off)
    disc(im, 8, 8, 8, lit if on else off, (lit if on else off), 0)
    if on:
        disc(im, 6, 6, 3.2, hot)
    else:
        disc(im, 6, 6, 2.2, tuple(min(255, c + 55) for c in off[:3]) + (255,))
    # faceted lens: darker cross
    for i in range(16):
        c = im.getpixel((i, 8)); im.putpixel((i, 8), tuple(int(v * .82) for v in c[:3]) + (255,))
        c = im.getpixel((8, i)); im.putpixel((8, i), tuple(int(v * .82) for v in c[:3]) + (255,))
    return im


def gauge_face():
    import math
    im = Image.new("RGBA", (16, 16), DIAL[2])
    for i in range(16):
        im.putpixel((i, 0), DIAL[3]); im.putpixel((0, i), DIAL[3]); im.putpixel((i, 15), DIAL[0]); im.putpixel((15, i), DIAL[0])
    for k in range(11):  # scale arc -50..+50 deg around pivot (8, 13); red zone 75..100 %
        a = math.radians(-50 + 10 * k)
        for rr in (8.5, 9.5):
            x, y = 8 + rr * math.sin(a), 13 - rr * math.cos(a)
            if 0 <= x < 16 and 0 <= y < 16:
                im.putpixel((int(x), int(y)), RED[2] if k >= 8 else BAKE[1])
    return im


def wheel_top():
    im = Image.new("RGBA", (16, 16), KNOB[2])
    for y in range(16):
        for x in range(16):
            n = noise(x, y, 7)
            im.putpixel((x, y), KNOB[3] if (x + y) % 5 == 0 else KNOB[2] if n < .7 else KNOB[1])
    return im


def crt_bezel():
    """灰绿漆框（与机柜同系、暗一阶）；四周 1 texel 亮边 / 暗缝"""
    return ramp_img(HOUSING, 3)


def housing():
    return ramp_img(HOUSING, 8)


def crt_glass():
    im = Image.new("RGBA", (16, 16), CRT_OFF)
    for y in range(16):
        for x in range(16):
            if x + y < 7:
                im.putpixel((x, y), hx("1E1810"))
            if y % 2:
                c = im.getpixel((x, y)); im.putpixel((x, y), tuple(int(v * .85) for v in c[:3]) + (255,))
    return im


def digits_window():
    im = Image.new("RGBA", (16, 16), hx("120C08"))
    for x in range(16):
        im.putpixel((x, 0), BAKE[0])
    return im


def label_plate():
    """2:1 铝牌画在上半 16×8（网格按 uv(0,0,16,8) 贴，不拉伸）；下半复制作侧边取样"""
    im = Image.new("RGBA", (16, 16), ALU[2])
    for y in range(8):
        for x in range(16):
            if noise(x, 0, 12) > 0.8:
                im.putpixel((x, y), ALU[1])
    for i in range(16):
        im.putpixel((i, 0), ALU[3]); im.putpixel((i, 7), ALU[0])
    for i in range(8):
        im.putpixel((0, i), ALU[3]); im.putpixel((15, i), ALU[0])
    for x in (1, 14):
        im.putpixel((x, 1), HOUSING[0]); im.putpixel((x, 6), HOUSING[0])
    for y in range(8, 16):
        for x in range(16):
            im.putpixel((x, y), im.getpixel((x, y - 8)))
    return im


def guard():
    """罩盖：黄黑 45° 斜纹，每道 3 texel；左上 1 texel 亮边"""
    yel, blk = hx("E0B020"), hx("1A1A18")
    im = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            im.putpixel((x, y), yel if ((x + y) // 3) % 2 == 0 else blk)
    for i in range(16):
        im.putpixel((i, 0), hx("F4D460")); im.putpixel((i, 15), hx("6A5410"))
    return im


def lens():
    """磨砂灯罩（灰度，乘灯色）：亮心、暗边、左上高光"""
    im = Image.new("RGBA", (16, 16), (200, 200, 200, 255))
    for y in range(16):
        for x in range(16):
            e = min(x, y, 15 - x, 15 - y)
            v = 150 if e == 0 else 185 if e == 1 else 225 + int(noise(x, y, 21) * 20)
            im.putpixel((x, y), (v, v, v, 255))
    for x, y in ((3, 3), (4, 3), (3, 4)):
        im.putpixel((x, y), (255, 255, 255, 255))
    return im


def annunciator():
    """字牌玻璃 2:1（上半 16×8），灰度乘颜色；横向磨砂纹；下半同上"""
    im = Image.new("RGBA", (16, 16))
    for y in range(16):
        yy = y % 8
        for x in range(16):
            e = min(x, yy, 15 - x, 7 - yy)
            v = 140 if e == 0 else 230 + int(noise(x, yy, 31) * 22) - (8 if yy % 3 == 0 else 0)
            im.putpixel((x, y), (v, v, v, 255))
    return im


def label_glyph():
    im = Image.new("RGBA", (16, 16), LABEL_FG)
    return im


def terminal():
    im = Image.new("RGBA", (16, 16), hx("0A0A0A"))
    disc(im, 8, 8, 8, hx("2A2A28"), hx("0A0A0A"), 1)
    disc(im, 8, 8, 3.5, hx("050505"))
    im.putpixel((5, 5), CHROME[3])
    return im


def socket():
    """grey ring (multiplied by the signal colour in game) + black core; top-left highlight"""
    im = Image.new("RGBA", (16, 16), (200, 200, 200, 255))
    for i in range(16):
        im.putpixel((i, 0), (255, 255, 255, 255)); im.putpixel((0, i), (255, 255, 255, 255))
        im.putpixel((i, 15), (130, 130, 130, 255)); im.putpixel((15, i), (130, 130, 130, 255))
    disc(im, 8, 8, 4.5, (12, 12, 12, 255))
    im.putpixel((6, 6), (90, 90, 90, 255))
    return im


def paint():
    im = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            v = 236 + int(noise(x, y, 11) * 19)
            im.putpixel((x, y), (v, v, v, 255))
    return im


def seat_leather():
    im = ramp_img(LEATHER, 5, streak=True)
    for x in range(0, 16, 4):
        for y in range(16):
            im.putpixel((x, y), LEATHER[0])
    return im


def draft(name):
    r = subprocess.run(["git", "-C", str(ROOT), "show", f"{ART_REV}:{DRAFT}{name}"], capture_output=True)
    if r.returncode:
        raise SystemExit(f"draft {name} missing: fetch origin/art/pl008-console-a1 first")
    return Image.open(io.BytesIO(r.stdout)).convert("RGBA")


def frame_tex():
    im = draft("console_panel_side.png").copy()
    for x, y in ((1, 1), (14, 1), (1, 14), (14, 14)):
        im.putpixel((x, y), PANEL[3])
    return im


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    sprites = {
        # blocks (A+ drafts, project naming)
        "panel_face": draft("console_panel_face.png"),
        "desk_face": draft("console_desk_face.png"),
        "panel_side": draft("console_panel_side.png"),
        "core_front": draft("console_core_front.png"),
        "frame": frame_tex(),
        "seat_leather": seat_leather(),
        # part materials
        "part_bakelite": ramp_img(BAKE, 1),
        "part_chrome": ramp_img(CHROME, 2, streak=True),
        "part_rubber": ramp_img(RUBBER, 4),
        "part_paint": paint(),
        "part_knob_top": knob_top(),
        "part_knob_skirt": knob_skirt(),
        "part_button_red": button(RED, False),
        "part_button_red_pressed": button(RED, True),
        "part_button_black": button(BAKE, False),
        "part_button_black_pressed": button(BAKE, True),
        "part_gauge_face": gauge_face(),
        "part_wheel": wheel_top(),
        "part_crt_bezel": crt_bezel(),
        "part_crt_glass": crt_glass(),
        "part_digits_window": digits_window(),
        "part_label_plate": label_plate(),
        "part_terminal": terminal(),
        "part_socket": socket(),
        "part_housing": housing(),
        "part_guard": guard(),
        "part_lens": lens(),
        "part_annunciator": annunciator(),
    }
    for c in ("red", "green", "amber"):
        sprites[f"part_lamp_{c}_off"] = lamp(c, False)
        sprites[f"part_lamp_{c}_on"] = lamp(c, True)
    for k, im in sprites.items():
        im.save(OUT / f"{k}.png")
    print(len(sprites), "textures ->", OUT.relative_to(ROOT))


if __name__ == "__main__":
    main()
