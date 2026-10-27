"""舰载阻拦索（AG-1）美术资源生成：一份几何 → Java 方块模型（阻拦索滑轮座、尾钩、菲涅尔透镜）、尾钩钩臂 / 钩头 partial、
物品模型、方块状态、掉落表、贴图、校验报告、3D 演示网页。确定性输出（同输入同字节）。

用法（仓库根目录）：
  python art/arrest/build.py            # 生成 art/arrest/ 下全部资产 + 演示，并复制游戏资源到 src/main/resources
  python art/arrest/build.py --check    # 只核对：重新生成到内存，与仓库里的文件逐字节比较
演示的拦阻回放来自离线仿真：python tools/ai/test_arrest_sim.py --dump art/arrest/preview/replays.json
坐标：Java 方块模型空间（0..16 px = 1 格）。滑轮座：模型北面（−Z）= 钢索伸出方向；尾钩：北 = 机头，partial 臂轴沿 +Z、
过 (8, 8)；透镜：北面 = 灯面（迎着来机）。方块状态按 FACING 转 y。依赖：Pillow。
"""
import argparse
import base64
import hashlib
import io
import json
import math
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import texture as T  # noqa: E402
from texture import COLS, H, ROWS, TILES, W, paint  # noqa: E402

ROOT = HERE.parents[1]
RES = ROOT / "src/main/resources"

TEX = "radaraddon:block/arrest"
FACES = ("north", "south", "east", "west", "up", "down")
LEGAL_ANGLES = (0.0, 22.5, -22.5, 45.0, -45.0)
FACING_Y = {"north": 0, "east": 90, "south": 180, "west": 270}

# ---- 与 Java 对应的尺寸（tools/ai/test_arrest_assets.py 核对 ArrestTuning / 渲染器常量） ----
WIRE_HEIGHT = 0.10          # ArrestTuning.WIRE_HEIGHT：钢索中心在甲板上方 m
CABLE_HALF = 0.035          # ArrestSheaveRenderer.CABLE_HALF：钢索半粗 m
HEAD_EXT, HEAD_DROP = 0.15, 0.15                 # ArrestTuning：钩尖沿臂再伸 / 垂直臂向下 m
PIVOT_BELOW, PIVOT_FWD = 1 / 16, 4 / 16          # ArrestTuning：铰点在方块底面下 / 向机头前移 m
HOOK_MAX_DEG = 50.0                              # ArrestTuning.HOOK_MAX_DEG
ARM_HALF = 0.75                                  # 钩臂方截面半宽 px
RUNOUTS = (40, 60, 80, 100)                      # ArrestTuning.RUNOUTS
GLIDE_DEGS = (3.0, 3.5, 4.0)                     # ArrestTuning.GLIDE_DEGS
LENS_CELL_DEG = 0.25                             # ArrestTuning.LENS_CELL_DEG
LENS_FACE_Z = 1.0                                # 透镜灯箱正面（模型 z；方块形状 1..15）

CABLE_Y = 16 + WIRE_HEIGHT * 16                  # 钢索中心高 px（滑轮座顶面 = 甲板 = y 16）
CABLE_R = CABLE_HALF * 16
PIVOT = (8.0, -PIVOT_BELOW * 16, 8.0 - PIVOT_FWD * 16)   # 尾钩方块模型里的铰点 px
TIP = (8.0, 8.0 - HEAD_DROP * 16, HEAD_EXT * 16)          # 钩头 partial 里的钩尖 px（臂端 = (8, 8, 0)）


class Model:
    def __init__(self, name):
        self.name = name
        self.els = []  # dict(from, to, mats{face: material|None}, rot, part)

    def box(self, lo, hi, mats, rot=None, part=""):
        assert all(hi[i] - lo[i] > 0 for i in range(3)), (self.name, lo, hi)
        self.els.append({"from": [float(v) for v in lo], "to": [float(v) for v in hi], "mats": mats, "rot": rot, "part": part})


def m_all(mat, **kw):
    m = {f: mat for f in FACES}
    for k, v in kw.items():
        if k == "sides":
            for f in ("north", "south", "east", "west"):
                m[f] = v
        else:
            m[k] = v
    return m


# ---------------- 几何 ----------------

def sheave():
    """滑轮座：整块、顶面 = 甲板（y 16），朝索一侧（北）顶上一对导缆器侧板夹着辊子，钢索从辊子上伸出（中心 y = CABLE_Y、
    出口 z 0），往后一截钻进甲板槽口通往甲板下的阻拦机。"""
    m = Model("arrest_sheave")
    m.box([0, 0, 0], [16, 16, 16], m_all("steel", up="deck_sheave"), part="base")
    for x0 in (4.5, 9.5):
        m.box([x0, 16, 0], [x0 + 2, 18.8, 4.5], m_all("fairlead", down=None), part="cheek")
    m.box([6.5, 16, 1.0], [9.5, 17.0, 2.5], m_all("sheave", down=None), part="roller")
    m.box([6.5, 18.4, 0.5], [9.5, 18.8, 4.0], m_all("fairlead"), part="keeper")
    m.box([8 - CABLE_R, CABLE_Y - CABLE_R, 0], [8 + CABLE_R, CABLE_Y + CABLE_R, 4.6], m_all("cable"), part="cable")
    m.box([8 - CABLE_R, 16, 4.6 - 2 * CABLE_R], [8 + CABLE_R, CABLE_Y - CABLE_R, 4.6], m_all("cable", down=None), part="cable")
    return m


def tailhook():
    """尾钩座：机身里的一块（机身蒙皮 + 底面钩臂收纳槽），底面下一对耳片夹着铰销（铰点 = PIVOT）。"""
    m = Model("tailhook")
    m.box([0, 0, 0], [16, 16, 16], m_all("hull", down="hull_well"), part="body")
    px, py, pz = PIVOT
    for x0 in (6.0, 9.0):
        m.box([x0, py - 1.0, pz - 1.5], [x0 + 1.0, 0, pz + 1.5], m_all("steel", up=None), part="lug")
    m.box([5.6, py - 0.4, pz - 0.4], [10.4, py + 0.4, pz + 0.4], m_all("steel"), part="pin")
    return m


def tailhook_arm():
    """钩臂 partial：1 m 一段，方截面，臂轴沿 +Z 过 (8, 8)。渲染器按臂长画几段。"""
    m = Model("tailhook_arm")
    m.box([8 - ARM_HALF, 8 - ARM_HALF, 0], [8 + ARM_HALF, 8 + ARM_HALF, 16], m_all("hook_arm"), part="arm")
    return m


def tailhook_head():
    """钩头 partial（臂端 = (8, 8, 0)）：套在臂端的钩身 + 下面的钩爪；钩爪后下棱 = 钩尖（TIP，物理同一点），
    钩爪前面到钩身下沿是喉口（钢索沿臂下滑进来卡在钩爪前）。"""
    m = Model("tailhook_head")
    tx, ty, tz = TIP
    m.box([6.75, ty + 0.8, -1.6], [9.25, 8 + ARM_HALF, tz], m_all("hook_point"), part="shank")
    m.box([7.0, ty, 0.4], [9.0, ty + 0.8, tz], m_all("hook_point"), part="claw")
    return m


def landing_lens():
    """菲涅尔透镜：底座 + 灯箱（北面 = 灯面，不亮的灯座画在贴图上，亮灯由渲染器画）+ 灯面上方遮光檐。"""
    m = Model("landing_lens")
    m.box([2, 0, 2], [14, 2, 14], m_all("steel"), part="base")
    m.box([1, 2, LENS_FACE_Z], [15, 16, 15], m_all("lens_frame", north="lens_face"), part="housing")
    m.box([1, 14.5, 0], [15, 15, LENS_FACE_Z], m_all("lens_frame"), part="hood")
    return m


def all_models():
    return {"arrest_sheave": sheave(), "tailhook": tailhook(), "tailhook_arm": tailhook_arm(), "tailhook_head": tailhook_head(),
            "landing_lens": landing_lens()}


# ---------------- 导出 ----------------

def r4(v):
    return float(f"{v:.4f}") + 0.0


def face_px(el, face):
    """原版"自动 UV"约定下该面在 16 px 贴图格里的 (u0, v0, u1, v1)，跨格时平移进 0..16。"""
    (x0, y0, z0), (x1, y1, z1) = el["from"], el["to"]
    u = {"up": (x0, x1), "down": (x0, x1), "north": (16 - x1, 16 - x0), "south": (x0, x1),
         "west": (z0, z1), "east": (16 - z1, 16 - z0)}[face]
    v = {"up": (z0, z1), "down": (16 - z1, 16 - z0)}.get(face, (16 - y1, 16 - y0))

    def fold(a, b):
        span = min(b - a, 16.0)
        lo = a % 16.0
        if lo + span > 16.0 + 1e-9:
            lo = 16.0 - span
        return lo, lo + span

    (u0, u1), (v0, v1) = fold(*u), fold(*v)
    return u0, v0, u1, v1


def to_json_model(mdl, item=False):
    els = []
    for el in mdl.els:
        faces = {}
        for f in FACES:
            mat = el["mats"].get(f)
            if mat is None:
                continue
            tx, ty = (TILES[mat] % COLS) * 16, (TILES[mat] // COLS) * 16
            u0, v0, u1, v1 = face_px(el, f)
            uv = [r4((tx + u0) * 16 / W), r4((ty + v0) * 16 / H), r4((tx + u1) * 16 / W), r4((ty + v1) * 16 / H)]
            fd = {"uv": uv, "texture": "#t"}
            on_edge = {"north": el["from"][2] == 0, "south": el["to"][2] == 16, "west": el["from"][0] == 0,
                       "east": el["to"][0] == 16, "down": el["from"][1] == 0, "up": el["to"][1] == 16}[f]
            if on_edge and el["rot"] is None and not item:
                fd["cullface"] = f
            faces[f] = fd
        e = {"from": [r4(v) for v in el["from"]], "to": [r4(v) for v in el["to"]], "faces": faces}
        if el["rot"] is not None:
            ax, ang, org = el["rot"]
            e["rotation"] = {"angle": ang, "axis": ax, "origin": [r4(v) for v in org]}
        els.append(e)
    return {"parent": "block/block", "textures": {"t": TEX, "particle": TEX}, "elements": els}


def blockstates():
    out = {}
    for block in ("arrest_sheave", "tailhook", "landing_lens"):
        st = {"variants": {}}
        for f, y in FACING_Y.items():
            v = {"model": f"radaraddon:block/{block}"}
            if y:
                v["y"] = y
            st["variants"][f"facing={f}"] = v
        out[block] = st
    return out


def loot(block):
    return {"type": "minecraft:block", "pools": [{"rolls": 1, "bonus_rolls": 0.0,
            "entries": [{"type": "minecraft:item", "name": f"radaraddon:{block}"}],
            "conditions": [{"condition": "minecraft:survives_explosion"}]}]}


# ---------------- 校验 ----------------

def head_lowest(models, theta):
    """臂角 θ 时钩头 + 臂端那段的最低角点，相对臂端、沿甲板法向向上为正（px）；以及该点。模型 +Z 绕 X 向下转 θ。"""
    best = (1e9, None)
    for name in ("tailhook_head", "tailhook_arm"):
        for e in models[name].els:
            for x in (e["from"][0], e["to"][0]):
                for y in (e["from"][1], e["to"][1]):
                    for z in (e["from"][2], e["to"][2]):
                        zz = z - 16 if name == "tailhook_arm" else z   # 最后一段臂：臂端在 z 16
                        h = (y - 8) * math.cos(theta) - zz * math.sin(theta)
                        if h < best[0] - 1e-9:
                            best = (h, (x, y, zz))
    return best


def validate(models, img):
    errs = []
    if img.size != (W, H):
        errs.append("texture size")
    if img.getchannel("A").getextrema() != (255, 255):
        errs.append("texture not fully opaque")
    stats = {}
    for name, mdl in models.items():
        for el in mdl.els:
            if min(el["from"]) < -16 or max(el["to"]) > 32:
                errs.append(f"{name}: element outside java range -16..32")
            if el["rot"] is not None and el["rot"][1] not in LEGAL_ANGLES:
                errs.append(f"{name}: illegal rotation {el['rot'][1]}")
            if min(el["to"][i] - el["from"][i] for i in range(3)) < 0.2:
                errs.append(f"{name}: element thinner than 0.2 px")
            for f in FACES:
                if el["mats"].get(f) is not None:
                    u0, v0, u1, v1 = face_px(el, f)
                    if not (0 <= u0 <= u1 <= 16 and 0 <= v0 <= v1 <= 16):
                        errs.append(f"{name}: uv outside tile")
        stats[name] = {"elements": len(mdl.els)}
    # 方块模型只许规定的部件出方块：滑轮座导缆器在甲板上（≤ 0.2 m）、尾钩耳片在机腹下
    allowed = {"arrest_sheave": ("cheek", "roller", "keeper", "cable"), "tailhook": ("lug", "pin"), "landing_lens": ()}
    for name, parts in allowed.items():
        for el in models[name].els:
            out = min(el["from"]) < 0 or max(el["to"]) > 16
            if out and el["part"] not in parts:
                errs.append(f"{name}: {el['part']} leaves the block")
            if name == "arrest_sheave" and el["to"][1] > 16 + 3.2:
                errs.append("arrest_sheave: fairlead hump taller than 0.2 m above deck")
    # 滑轮座：顶面齐平甲板；钢索出口 = ArrestWireGeom.endA（方块北面中心、甲板上 WIRE_HEIGHT）；钢索搁在辊子上、辊子不顶出
    sh = models["arrest_sheave"].els
    base = [e for e in sh if e["part"] == "base"][0]
    if base["to"][1] != 16 or base["mats"]["up"] != "deck_sheave":
        errs.append("arrest_sheave: base top not flush deck at y 16")
    cab = [e for e in sh if e["part"] == "cable"][0]
    cc = ((cab["from"][0] + cab["to"][0]) / 2, (cab["from"][1] + cab["to"][1]) / 2)
    if abs(cc[0] - 8) > 1e-6 or abs(cc[1] - CABLE_Y) > 1e-6 or cab["from"][2] != 0:
        errs.append(f"arrest_sheave: cable exit {cc} not at (8, {CABLE_Y}) on the north face")
    roller = [e for e in sh if e["part"] == "roller"][0]
    keeper = [e for e in sh if e["part"] == "keeper"][0]
    if not (roller["to"][1] <= CABLE_Y - CABLE_R + 1e-6 and keeper["from"][1] >= CABLE_Y + CABLE_R - 1e-6):
        errs.append("arrest_sheave: cable not between roller and keeper")
    # 尾钩座：铰销中心 = 铰点；耳片夹住钩臂（不碰）；收起的钩臂贴机腹但不进方块
    th = models["tailhook"].els
    pin = [e for e in th if e["part"] == "pin"][0]
    pc = tuple((pin["from"][i] + pin["to"][i]) / 2 for i in range(3))
    if any(abs(pc[i] - PIVOT[i]) > 1e-6 for i in range(3)):
        errs.append(f"tailhook: pin centre {pc} != pivot {PIVOT}")
    lugs = sorted([e for e in th if e["part"] == "lug"], key=lambda e: e["from"][0])
    if not (lugs[0]["to"][0] <= 8 - ARM_HALF - 0.2 and lugs[1]["from"][0] >= 8 + ARM_HALF + 0.2):
        errs.append("tailhook: lugs do not clear the arm")
    head_top = max(e["to"][1] for e in models["tailhook_head"].els)
    if PIVOT[1] + (head_top - 8) > -0.2 or PIVOT[1] + ARM_HALF > -0.2:
        errs.append("tailhook: stowed arm / head touches the hull bottom")
    arm = models["tailhook_arm"].els[0]
    if (arm["from"][0] + arm["to"][0]) / 2 != 8 or (arm["from"][1] + arm["to"][1]) / 2 != 8 or arm["to"][2] - arm["from"][2] != 16:
        errs.append("tailhook_arm: axis not through (8, 8) along +Z, 16 px per segment")
    # 钩头最低点 = 物理钩尖（TailhookGeom.tip）：臂角 0..最大下垂角逐度核对，甲板接触 / 回弹判定与画面同一点
    tip_h = lambda t: (TIP[1] - 8) * math.cos(t) - TIP[2] * math.sin(t)  # noqa: E731
    worst = 0.0
    for k in range(0, int(HOOK_MAX_DEG) + 1):
        t = math.radians(k)
        low, pt = head_lowest(models, t)
        worst = max(worst, tip_h(t) - low)
    if worst > 1e-6:
        errs.append(f"tailhook_head: a corner hangs {worst:.4f} px below the physics tip")
    # 透镜：灯面在方块中心前 7/16（渲染器 FACE_OUT）；灯座都在灯面上
    hous = [e for e in models["landing_lens"].els if e["part"] == "housing"][0]
    if hous["from"][2] != LENS_FACE_Z or abs((8 - LENS_FACE_Z) / 16 - 7 / 16) > 1e-9:
        errs.append("landing_lens: lamp face not 7/16 in front of the block centre")
    face_u = (16 - hous["to"][0], 16 - hous["from"][0])
    face_v = (16 - hous["to"][1], 16 - hous["from"][1])
    for (c, r) in T.lens_pixels():
        if not (face_u[0] <= c < face_u[1] and face_v[0] <= r < face_v[1]):
            errs.append(f"landing_lens: lamp pixel ({c},{r}) off the face")
            break
    mid_row = int(round(16 - (T.LENS_CELL_Y0 + (T.LENS_CELLS // 2 + 1) * T.LENS_CELL_H)))
    datum_row = int(round(16 - T.LENS_DATUM_Y - 0.5))
    if mid_row != datum_row:
        errs.append("landing_lens: datum lights not level with the centre cell")
    stats["checks"] = {"cableY": r4(CABLE_Y), "pivot": [r4(v) for v in PIVOT], "tip": [r4(v) for v in TIP],
                       "tipBelowLowestCornerPx": r4(-worst), "lensDatumRow": datum_row}
    return errs, stats


# ---------------- 演示 ----------------

def preview_payload(models, png_b64, replays):
    data = {"texture": "data:image/png;base64," + png_b64, "tex": [W, H, COLS, ROWS], "tiles": TILES, "replays": replays, "models": {},
            "consts": {"wireH": WIRE_HEIGHT, "cableHalf": CABLE_HALF, "headExt": HEAD_EXT, "headDrop": HEAD_DROP,
                       "pivotBelow": PIVOT_BELOW, "pivotFwd": PIVOT_FWD, "hookMaxDeg": HOOK_MAX_DEG, "runouts": list(RUNOUTS),
                       "glides": list(GLIDE_DEGS), "cellDeg": LENS_CELL_DEG,
                       "lens": {"cellHalfW": T.LENS_CELL_HALF_W, "cellY0": T.LENS_CELL_Y0, "cellH": T.LENS_CELL_H, "cells": T.LENS_CELLS,
                                "red": T.LENS_RED_CELLS, "datumY": T.LENS_DATUM_Y, "datumH": list(T.LENS_DATUM_H),
                                "wave": [T.LENS_WAVE_H0, T.LENS_WAVE_H1, T.LENS_WAVE_Y0, T.LENS_WAVE_Y1]}}}
    for name, mdl in models.items():
        data["models"][name] = [{"from": e["from"], "to": e["to"], "rot": e["rot"],
                                 "uv": {f: (list(face_px(e, f)), e["mats"][f]) for f in FACES if e["mats"].get(f)}} for e in mdl.els]
    return data


def outputs():
    models = all_models()
    img = paint()
    buf = io.BytesIO()
    img.save(buf, format="PNG", optimize=False)
    png = buf.getvalue()
    png_b64 = base64.b64encode(png).decode()
    errs, stats = validate(models, img)
    files = {}

    def put_json(rel, obj):
        files[rel] = (json.dumps(obj, ensure_ascii=False, indent=1) + "\n").encode("utf-8")

    files["assets/radaraddon/textures/block/arrest.png"] = png
    for name, mdl in models.items():
        put_json(f"assets/radaraddon/models/block/{name}.json", to_json_model(mdl))
    for block in ("arrest_sheave", "tailhook", "landing_lens"):
        put_json(f"assets/radaraddon/models/item/{block}.json", {"parent": f"radaraddon:block/{block}"})
    for block, state in blockstates().items():
        put_json(f"assets/radaraddon/blockstates/{block}.json", state)
        put_json(f"data/radaraddon/loot_tables/blocks/{block}.json", loot(block))
    replay_path = HERE / "preview/replays.json"
    replays = json.loads(replay_path.read_text(encoding="utf-8")) if replay_path.is_file() else {}
    template = (HERE / "preview/template.html").read_text(encoding="utf-8")
    payload = json.dumps(preview_payload(models, png_b64, replays), separators=(",", ":"))
    files["preview/index.html"] = template.replace("/*__DATA__*/null", payload).encode("utf-8")
    report = {"errors": errs, "models": stats,
              "texture": {"size": [W, H], "opaque": "texture not fully opaque" not in errs, "sha256": hashlib.sha256(png).hexdigest()},
              "checks": ["Java 坐标 −16..32", "方块模型只有导缆器 / 耳片出方块", "导缆器高出甲板 ≤ 0.2 m", "旋转合法", "最薄 0.2 px",
                         "UV 在贴图格内", "滑轮座顶面齐平甲板、钢索出口 = 北面中心甲板上 WIRE_HEIGHT、钢索夹在辊子和压板之间",
                         "铰销中心 = 物理铰点", "耳片不碰钩臂", "收起的钩臂 / 钩头不碰机腹",
                         "钩头最低点 = 物理钩尖（臂角 0..最大下垂角逐度）", "透镜灯面在中心前 7/16、灯座都在灯面上、基准灯与正中格同高",
                         "贴图全不透明"],
              "replays": sorted(replays)}
    put_json("validation.json", report)
    return files, errs


GAME_PREFIXES = ("assets/radaraddon/textures/block/arrest", "assets/radaraddon/models/block/arrest_sheave",
                 "assets/radaraddon/models/block/tailhook", "assets/radaraddon/models/block/landing_lens",
                 "assets/radaraddon/models/item/arrest_sheave", "assets/radaraddon/models/item/tailhook",
                 "assets/radaraddon/models/item/landing_lens", "assets/radaraddon/blockstates/arrest_sheave",
                 "assets/radaraddon/blockstates/tailhook", "assets/radaraddon/blockstates/landing_lens",
                 "data/radaraddon/loot_tables/blocks/arrest_sheave", "data/radaraddon/loot_tables/blocks/tailhook",
                 "data/radaraddon/loot_tables/blocks/landing_lens")


def game_files(files):
    return {rel: data for rel, data in files.items() if rel.startswith(GAME_PREFIXES)}


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--check", action="store_true")
    args = ap.parse_args()
    files, errs = outputs()
    targets = {HERE / rel: data for rel, data in files.items()}
    targets.update({RES / rel: data for rel, data in game_files(files).items()})
    if args.check:
        stale = [str(p.relative_to(ROOT)) for p, d in targets.items() if not p.is_file() or p.read_bytes() != d]
        for s in stale:
            print("STALE", s)
        for e in errs:
            print("ERROR", e)
        print("OK" if not stale and not errs else f"FAILED stale={len(stale)} errors={len(errs)}")
        sys.exit(1 if stale or errs else 0)
    for p, d in targets.items():
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_bytes(d)
    for e in errs:
        print("ERROR", e)
    print(f"wrote {len(targets)} files; errors={len(errs)}")
    sys.exit(1 if errs else 0)


if __name__ == "__main__":
    main()
