"""PL-008 A3 offline preview: rasterise the REAL meshes dumped by tools/ai/test_console_a3.py --preview.

Input: mesh dump (part / cable quads from ConsolePartMesh / ConsoleCableMesh / ConsoleCablePath.route, block list of
the search_operator template). Textures: src/main/resources/.../textures/block/console (A+). Minecraft-style face
shading (top 1.0, N/S 0.8, E/W 0.6, bottom 0.5), glow = full bright, ghost = alpha blended. Nearest texel sampling.
Usage: python3 render_a3.py <dump.txt> <outdir>
"""
import math
import re
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[3]
TEX = ROOT / "src/main/resources/assets/radaraddon/textures/block/console"
SPRITE_SRC = ROOT / "src/main/java/com/yourname/radaraddon/client/console/ConsolePartSprite.java"
SPRITES = re.findall(r'\("(part_[a-z_]+)"', SPRITE_SRC.read_text(encoding="utf-8"))
_tex = {}
ANCHORS = {}  # scene -> part id -> world centre (manual callouts)


def crt_picture(kind, n=128):
    """预览用琥珀示意画面（游戏里由 D4 ConsoleCrtRenderer 按真回波画）：α 荧光 #FFA826 / 底 #0E0B07"""
    bg, fg = np.array([14, 11, 7]) / 255.0, np.array([255, 168, 38]) / 255.0
    yy, xx = np.mgrid[0:n, 0:n] / (n - 1) * 2 - 1
    img = np.zeros((n, n, 4), np.float32)
    img[..., :3] = bg
    img[..., 3] = 1
    a = np.zeros((n, n))
    if kind == "__ppi":
        r = np.hypot(xx, yy)
        ang = (np.degrees(np.arctan2(yy, xx)) + 360) % 360
        a += 0.35 * (np.abs((r * 4) % 1 - 0.5) > 0.47) * (r < 1)
        a += 0.6 * np.clip(1 - ((300 - ang) % 360) / 70, 0, 1) * (r < 0.98)
        for bx, by in ((0.3, -0.4), (-0.5, 0.2), (0.55, 0.45)):
            a += np.exp(-((xx - bx) ** 2 + (yy - by) ** 2) / 0.002)
    elif kind == "__ascope":
        trace = -0.6 + 0.08 * np.sin(xx * 40) + 0.9 * np.exp(-((xx - 0.2) ** 2) / 0.002) + 0.5 * np.exp(-((xx + 0.4) ** 2) / 0.003)
        a += np.exp(-((-yy) - trace) ** 2 / 0.002)
        a += 0.3 * (np.abs(xx - 0.2) < 0.01)
    elif kind == "__escope":
        a += 0.25 * (np.abs((-yy * 6) % 1 - 0.5) > 0.48) + 0.25 * (np.abs((xx * 5) % 1 - 0.5) > 0.48)
        a += 0.6 * (np.abs(yy - 0.97) < 0.01)
        for bx, by in ((-0.2, 0.6), (0.4, 0.3), (0.65, 0.8)):
            a += np.exp(-((xx - bx) ** 2 / 0.0015 + (yy - by) ** 2 / 0.004))
    else:
        a += 0.25 * (np.abs((xx * 4) % 1 - 0.5) > 0.48)
        for bx, by in ((0.1, -0.2), (-0.3, 0.4)):
            a += np.exp(-((xx - bx) ** 2 / 0.003 + (yy - by) ** 2 / 0.0008))
    a = np.clip(a, 0, 1)[..., None]
    img[..., :3] = bg * (1 - a) + fg * a
    return img


def tex(name):
    if name.startswith("__"):
        if name not in _tex:
            here = Path(__file__).resolve().parent
            fc = here / ("fc3_scope_clean.png" if name == "__fcscope" else "fc3_range_clean.png")
            if name in ("__fcscope", "__fcrange") and fc.is_file():
                # FC-3：火控两屏贴 test_console_fcwave --preview 出的真画面（FcScopePainter.paint / paintRange 输出）
                im = np.asarray(Image.open(fc).convert("RGB").resize((128, 128), Image.NEAREST), np.float32) / 255.0
                pad = np.ones((128, 128, 4), np.float32)
                pad[..., :3] = im
                _tex[name] = pad
            else:
                _tex[name] = crt_picture(name)
        return _tex[name]
    if name not in _tex:
        _tex[name] = np.asarray(Image.open(TEX / f"{name}.png").convert("RGBA"), dtype=np.float32) / 255.0
    return _tex[name]


def font(size):
    for f in ("/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc", "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc",
              "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"):
        if Path(f).is_file():
            return ImageFont.truetype(f, size)
    return ImageFont.load_default()


class Quad:
    __slots__ = ("p", "uv", "n", "tex", "col", "glow", "alpha")

    def __init__(self, p, uv, n, texname, col, glow, alpha):
        self.p, self.uv, self.n, self.tex, self.col, self.glow, self.alpha = p, uv, n, texname, col, glow, alpha


def load(path):
    scenes, blocks, sizes = {}, {}, {}
    cur = []
    for line in open(path, encoding="utf-8"):
        t = line.split()
        if not t:
            continue
        if t[0] == "scene":
            scenes.setdefault(t[1], [])
        elif t[0] == "block":
            blocks.setdefault(t[1], []).append((t[2], int(t[3]), int(t[4]), int(t[5]), t[6], t[7]))
        elif t[0] == "anchor":
            ANCHORS.setdefault(t[1], {})[t[2]] = np.array([float(t[3]), float(t[4]), float(t[5])])
        elif t[0] == "size":
            sizes[t[1]] = (int(t[2]), int(t[3]))
        elif t[0] == "v":
            s = t[1]
            cur.append([int(t[2])] + [float(x) for x in t[3:11]] + [int(t[11]), int(t[12]), float(t[13])])
            if len(cur) == 4:
                p = np.array([[c[1], c[2], c[3]] for c in cur])
                uv = np.array([[c[4], c[5]] for c in cur])
                argb = cur[0][9] & 0xFFFFFFFF
                col = np.array([(argb >> 16) & 255, (argb >> 8) & 255, argb & 255]) / 255.0
                sp = cur[0][0]
                name = SPRITES[sp] if sp < 1000 else ("__ppi", "__ascope", "__bscope", "__escope", "__fcscope", "__fcrange")[sp - 1000]
                scenes[s].append(Quad(p, uv, np.array(cur[0][6:9]), name, col, cur[0][10] == 1, cur[0][11]))
                cur = []
    return scenes, blocks, sizes


FACES = {  # name: (normal, 4 corners in unit cube, ccw from outside)
    "north": ((0, 0, -1), [(1, 0, 0), (0, 0, 0), (0, 1, 0), (1, 1, 0)]),
    "south": ((0, 0, 1), [(0, 0, 1), (1, 0, 1), (1, 1, 1), (0, 1, 1)]),
    "west": ((-1, 0, 0), [(0, 0, 0), (0, 0, 1), (0, 1, 1), (0, 1, 0)]),
    "east": ((1, 0, 0), [(1, 0, 1), (1, 0, 0), (1, 1, 0), (1, 1, 1)]),
    "up": ((0, 1, 0), [(0, 1, 1), (1, 1, 1), (1, 1, 0), (0, 1, 0)]),
    "down": ((0, -1, 0), [(0, 0, 0), (1, 0, 0), (1, 0, 1), (0, 0, 1)]),
}
UVQ = np.array([[0, 16], [16, 16], [16, 0], [0, 0]], dtype=float)


def slant_quads(x, y, z, facing):
    """30° 斜台楔形（与 ConsoleFaceFrame SLANT 同：前下沿起、向后仰 30°，顶深 1 − tan30）"""
    k = math.tan(math.radians(30))
    # 朝北作图：前 = z0，后 = z1
    P = {"fb0": (0, 0, 0), "fb1": (1, 0, 0), "bb0": (0, 0, 1), "bb1": (1, 0, 1), "ft0": (0, 1, k), "ft1": (1, 1, k), "bt0": (0, 1, 1), "bt1": (1, 1, 1)}
    faces = [("panel_face", ("fb1", "fb0", "ft0", "ft1")), ("panel_side", ("bb0", "bb1", "bt1", "bt0")),
             ("panel_side", ("ft0", "bt0", "bt1", "ft1")), ("panel_side", ("fb0", "fb1", "bb1", "bb0")),
             ("panel_side", ("fb0", "bb0", "bt0", "ft0")), ("panel_side", ("bb1", "fb1", "ft1", "bt1"))]
    turns = {"NORTH": 0, "EAST": 1, "SOUTH": 2, "WEST": 3}[facing]
    out = []
    for texname, names in faces:
        pts = []
        for nm in names:
            px, py, pz = P[nm]
            for _ in range(turns):  # 绕方块中心顺时针 90°（俯视）：北 → 东
                px, pz = 1 - pz, px
            pts.append((x + px, y + py, z + pz))
        p = np.array(pts, float)
        n = np.cross(p[1] - p[0], p[2] - p[0])
        n /= np.linalg.norm(n)
        out.append(Quad(p, UVQ, n, texname, np.ones(3), False, 1.0))
    return out


def block_quads(blocks):
    out = []
    for kind, x, y, z, facing, orient in blocks:
        if kind == "SLANT":
            out += slant_quads(x, y, z, facing)
            continue
        for name, (n, corners) in FACES.items():
            texname = "panel_side"
            if kind == "FRAME":
                texname = "frame"
            elif kind == "CORE" and name in ("north", "south", "east", "west"):
                texname = "core_front"
            elif kind == "WALL" and name == facing.lower():
                texname = "panel_face"
            elif kind == "DESK" and name == "up":
                texname = "desk_face"
            p = np.array([[x + c[0], y + c[1], z + c[2]] for c in corners], dtype=float)
            out.append(Quad(p, UVQ, np.array(n, float), texname, np.ones(3), False, 1.0))
    return out


def ground(y=0.0, x0=-7, x1=3, z0=-4, z1=4):
    p = np.array([[x0, y, z1], [x1, y, z1], [x1, y, z0], [x0, y, z0]], float)
    q = Quad(p, UVQ, np.array([0, 1.0, 0]), None, np.array([0.18, 0.22, 0.17]), False, 1.0)
    return [q]


def look_at(eye, target, up=(0, 1, 0)):
    eye, target, up = map(lambda a: np.array(a, float), (eye, target, up))
    f = target - eye
    f /= np.linalg.norm(f)
    r = np.cross(f, up)
    r /= np.linalg.norm(r)
    u = np.cross(r, f)
    return eye, r, u, f


def render(quads, cam, W, H, fov=50.0, ortho=None, bg=(24, 26, 24), ss=2, zout=None):
    eye, r, u, f = cam
    w, h = W * ss, H * ss
    img = np.zeros((h, w, 3), np.float32)
    img[:] = np.array(bg, np.float32) / 255.0
    zbuf = np.full((h, w), np.inf, np.float32)
    focal = (h / 2) / math.tan(math.radians(fov) / 2)

    def project(P):
        d = P - eye
        x, y, z = d @ r, d @ u, d @ f
        if ortho:
            return np.stack([w / 2 + x * ortho * ss, h / 2 - y * ortho * ss, z], 1)
        z = np.maximum(z, 1e-3)
        return np.stack([w / 2 + x / z * focal, h / 2 - y / z * focal, z], 1)

    opaque = [q for q in quads if q.alpha >= 0.999]
    trans = [q for q in quads if q.alpha < 0.999]
    trans.sort(key=lambda q: -float(((q.p.mean(0) - eye) @ f)))
    for group, blend in ((opaque, False), (trans, True)):
        for q in group:
            P = project(q.p)
            if np.any(P[:, 2] <= 1e-3):
                continue
            n = q.n
            shade = 1.0 if q.glow else (n[0] ** 2 * 0.6 + n[1] ** 2 * (1.0 if n[1] > 0 else 0.5) + n[2] ** 2 * 0.8)
            for tri in ((0, 1, 2), (0, 2, 3)):
                raster(img, zbuf, P[list(tri)], q.uv[list(tri)], q, shade, blend)
    if zout is not None:  # manual callouts: depth buffer (supersampled) for visibility tests
        zout.append((zbuf, focal, ss))
    out = Image.fromarray((np.clip(img, 0, 1) * 255).astype(np.uint8))
    return out.resize((W, H), Image.LANCZOS) if ss > 1 else out


def raster(img, zbuf, P, UV, q, shade, blend):
    h, w = zbuf.shape
    x0, x1 = int(max(0, math.floor(P[:, 0].min()))), int(min(w - 1, math.ceil(P[:, 0].max())))
    y0, y1 = int(max(0, math.floor(P[:, 1].min()))), int(min(h - 1, math.ceil(P[:, 1].max())))
    if x1 < x0 or y1 < y0:
        return
    (ax, ay, az), (bx, by, bz), (cx, cy, cz) = P
    den = (by - cy) * (ax - cx) + (cx - bx) * (ay - cy)
    if abs(den) < 1e-9:
        return
    xs, ys = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)
    l0 = ((by - cy) * (xs - cx) + (cx - bx) * (ys - cy)) / den
    l1 = ((cy - ay) * (xs - cx) + (ax - cx) * (ys - cy)) / den
    l2 = 1 - l0 - l1
    m = (l0 >= -1e-6) & (l1 >= -1e-6) & (l2 >= -1e-6)
    if not m.any():
        return
    iz = l0 / az + l1 / bz + l2 / cz  # perspective-correct
    z = 1 / iz
    sub = zbuf[y0:y1 + 1, x0:x1 + 1]
    m &= z < sub - 1e-5
    if not m.any():
        return
    u = (l0 * UV[0, 0] / az + l1 * UV[1, 0] / bz + l2 * UV[2, 0] / cz) * z
    v = (l0 * UV[0, 1] / az + l1 * UV[1, 1] / bz + l2 * UV[2, 1] / cz) * z
    if q.tex is None:
        rgb = np.broadcast_to(q.col, m.shape + (3,))
        a = np.ones(m.shape)
    else:
        t = tex(q.tex)
        th, tw = t.shape[:2]
        tu = np.clip((u / 16.0 * tw).astype(int), 0, tw - 1)
        tv = np.clip((v / 16.0 * th).astype(int), 0, th - 1)
        px = t[tv, tu]
        rgb = px[..., :3] * q.col
        a = px[..., 3]
        m &= a > 0.1
    col = rgb * shade
    region = img[y0:y1 + 1, x0:x1 + 1]
    if blend:
        al = (q.alpha * a)[..., None]
        region[m] = (region * (1 - al) + col * al)[m]
    else:
        region[m] = col[m]
        sub[m] = z[m]


def label(im, text, xy=(16, 12), size=26, col=(255, 176, 48)):
    d = ImageDraw.Draw(im)
    d.text(xy, text, font=font(size), fill=col)
    return im


def part_scene(quads, size):
    """part close-up: part units (cells) -> blocks (x0.25), lying on a panel tile, normal = +Z towards the camera"""
    w, h = size
    out = []
    for q in quads:
        out.append(Quad(q.p * 0.25, q.uv, q.n, q.tex, q.col, q.glow, q.alpha))
    p = np.array([[-0.05, -0.05, 0], [w * 0.25 + 0.05, -0.05, 0], [w * 0.25 + 0.05, h * 0.25 + 0.05, 0], [-0.05, h * 0.25 + 0.05, 0]])
    out.append(Quad(p, UVQ, np.array([0, 0, 1.0]), "panel_face", np.ones(3), False, 1.0))
    return out


def main():
    dump, outdir = Path(sys.argv[1]), Path(sys.argv[2])
    scenes, blocks, sizes = load(dump)
    centre = np.array([-1.5, 1.0, 0.0])
    base = block_quads(blocks["front"]) + ground(-0.0005)
    # 1. front (operator side): no cables, only plugs on the terminals
    cam = look_at(centre + [0.4, 1.4, -5.2], centre + [0, 0.1, 0])
    im = render(scenes["front"] + base, cam, 1400, 900)
    label(im, "A3 正面（操作员视角）：线全走背面，正面只见端子插头（CRT 为示意画面）")
    im.save(outdir / "console_front.png")
    # 2. back: routes along the back of the top-row panels, drops behind the frames, runs under the desk (below ground)
    cam = look_at(centre + [1.2, 2.2, 5.0], centre + [0, 0.4, 0.5])
    im = render(scenes["back"] + base, cam, 1400, 900)
    label(im, "A3 背面：竖板背后走线槽，按信号色区分（B 黄 / N 蓝 / E 红 / V 黑+琥珀环 / T 紫）")
    im.save(outdir / "console_back.png")
    # 2b. back without ground: shows the under-desk runs too
    im = render(scenes["back"] + block_quads(blocks["front"]), look_at(centre + [1.5, -1.6, 4.6], centre + [0, 0.2, 0]), 1400, 900)
    label(im, "A3 背面仰视（去掉地面）：台面部件从台下穿出、贴地走线")
    im.save(outdir / "console_back_under.png")
    # 3. wiring mode: ghost catenaries on the front, translucent
    cam = look_at(centre + [0.4, 1.4, -5.2], centre + [0, 0.1, 0])
    im = render(scenes["wiring"] + base, cam, 1400, 900)
    label(im, "A3 接线模式（手持线缆 / 剪线钳）：正面半透明接线示意，可点选 / 剪线")
    im.save(outdir / "console_wiring.png")
    # 3c. fire-control seat template (FC-1)
    if "fc_front" in scenes:
        fcc = np.array([2.5, 1.0, 0.0])
        fb = block_quads(blocks["fc_front"]) + ground(-0.0005, -3, 8)
        im = render(scenes["fc_front"] + fb, look_at(fcc + [-0.6, 1.4, -4.6], fcc + [0, 0.1, 0]), 1400, 900)
        label(im, "火控席（FC-1~4）：右起 指示雷达 / 火控操作+SLAVE / E 显告警 / 手动跟踪+ANT+两屏+IFF")
        im.save(outdir / "fire_control_front.png")
        im = render(scenes["fc_front"] + fb, look_at(fcc + [-1.6, 0.9, -2.1], fcc + [-0.2, 0.0, -0.6]), 1400, 900)
        label(im, "火控席台面特写：钥匙总保险、罩盖发射、SLAVE 随动拨杆、制导 / 武器旋转开关、锁定带灯按钮")
        im.save(outdir / "fire_control_desk.png")
        im = render(scenes["fc_front"] + fb, look_at(np.array([4.35, 2.2, -2.6]), np.array([4.3, 1.1, 0.1])), 1400, 900)
        label(im, "第 4 列特写：IFF（1234 / 友方灯）、ANT（远程绑 BRAVO：BOUND + REMOTE）、方位–仰角屏 + 距离屏、操纵杆 / 门推子")
        im.save(outdir / "fire_control_fc3.png")
        im = render(scenes["fc_back"] + fb, look_at(fcc + [-1.0, 2.0, 4.6], fcc + [0, 0.4, 0.5]), 1400, 900)
        label(im, "火控席背面：线走背面，含核心左面 ext.fc_* 端口的线")
        im.save(outdir / "fire_control_back.png")
    # 4. part close-ups
    shots = [k for k in scenes if k.startswith("part_")]
    cols, cw, ch = 6, 300, 260
    sheet = Image.new("RGB", (cols * cw, ((len(shots) + cols - 1) // cols) * ch + 60), (24, 26, 24))
    for i, k in enumerate(shots):
        w, h = sizes[k]
        q = part_scene(scenes[k], (w, h))
        c = np.array([w * 0.125, h * 0.125, 0.05])
        span = max(w, h) * 0.25
        cam = look_at(c + np.array([0.35, -0.55, 1.0]) * span * 2.1, c)
        im = render(q, cam, cw, ch - 30, fov=40, bg=(34, 37, 34))
        sheet.paste(im, ((i % cols) * cw, 60 + (i // cols) * ch))
        _, typ, key, val = k.split("_", 3) if k.count("_") >= 3 else (None, k, "", "")
        ImageDraw.Draw(sheet).text(((i % cols) * cw + 8, 60 + (i // cols) * ch + ch - 28), k[5:], font=font(18), fill=(220, 220, 200))
    label(sheet, "A3 部件 3D 特写与状态（真实网格；斜 35° 俯视；CRT 为示意画面）", (16, 14))
    sheet.save(outdir / "parts_closeup.png")
    # 5. item icons: same view as the GUI transform (rotation 30/225), orthographic, part lying flat
    items = [k for k in scenes if k.startswith("item_")]
    cols, cw = 7, 200
    sheet = Image.new("RGB", (cols * cw, ((len(items) + cols - 1) // cols) * (cw + 30) + 60), (139, 139, 139))
    for i, k in enumerate(items):
        w, h = sizes[k]
        s = 0.85 / max(w, h)
        q = []
        for qq in scenes[k]:  # part (x right, y up, z normal) -> item space: lay flat (normal = +Y), centred
            p = qq.p.copy()
            P = np.stack([(p[:, 0] - w / 2) * s, p[:, 2] * s, -(p[:, 1] - h / 2) * s], 1)
            n = np.array([qq.n[0], qq.n[2], -qq.n[1]])
            q.append(Quad(P, qq.uv, n, qq.tex, qq.col, qq.glow, qq.alpha))
        az, el = math.radians(225), math.radians(30)
        d = np.array([-math.sin(az) * math.cos(el), math.sin(el), -math.cos(az) * math.cos(el)])
        cam = look_at(d * 5, (0, 0, 0))
        im = render(q, cam, cw, cw, ortho=cw * 0.62, bg=(139, 139, 139))
        sheet.paste(im, ((i % cols) * cw, 60 + (i // cols) * (cw + 30)))
        ImageDraw.Draw(sheet).text(((i % cols) * cw + 8, 60 + (i // cols) * (cw + 30) + cw), k[5:], font=font(16), fill=(20, 20, 20))
    label(sheet, "A3 物品栏 3D 图标（BEWLR，同一份部件网格；GUI 视角 30°/225°）", (16, 14), col=(30, 20, 0))
    sheet.save(outdir / "items.png")
    print("previews ->", outdir)


if __name__ == "__main__":
    main()
