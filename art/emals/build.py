"""电磁弹射器（EM-1 P2）美术资源生成：一份几何 → Java 方块模型（轨道起点 / 中段 / 末端、控制台、储能飞轮）、
两个 partial（梭车、飞轮转子）、物品模型、方块状态、掉落表、贴图、校验报告、3D 演示网页。确定性输出（同输入同字节）。

用法（仓库根目录）：
  python art/emals/build.py            # 生成 art/emals/ 下全部资产 + 演示，并复制游戏资源到 src/main/resources
  python art/emals/build.py --check    # 只核对：重新生成到内存，与仓库里的文件逐字节比较
演示的弹射回放来自离线仿真：python tools/ai/test_emals_sim.py --dump art/emals/preview/replays.json
坐标：Java 方块模型空间（0..16 px = 1 格），模型正面 / 弹射方向 = 北（−Z），方块状态按 FACING 转 y。依赖：Pillow。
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
from texture import COLS, H, ROWS, TILES, W, paint  # noqa: E402

ROOT = HERE.parents[1]
RES = ROOT / "src/main/resources"
sys.path.insert(0, str(ROOT / "art/landing_gear"))
import geometry as LG  # noqa: E402  前起落架弹射杆尺寸（挂头要落进梭车的夹爪）

TEX = "radaraddon:block/emals"
FACES = ("north", "south", "east", "west", "up", "down")
LEGAL_ANGLES = (0.0, 22.5, -22.5, 45.0, -45.0)
FACING_Y = {"north": 0, "east": 90, "south": 180, "west": 270}

# ---- 关键尺寸（px；与 Java 渲染 / 物理对应的写在这里，测试核对） ----
SLOT_X0, SLOT_X1, SLOT_FLOOR = 6.0, 10.0, 12.0       # 甲板槽：宽 4 px（0.25 m），深 4 px
RAIL_W = 0.75                                        # 槽底两侧导轨
SHUTTLE_Z0, SHUTTLE_Z1 = 3.0, 13.0                   # 梭车车体长 10 px，中心在方块中心（渲染按梭车中心放）
JAW_X0, JAW_X1 = 5.5, 6.75                           # 梭车后部夹爪（左；右侧镜像）：接弹射杆挂头
ROTOR_R, ROTOR_Z0, ROTOR_Z1 = 6.25, 5.5, 10.5        # 飞轮转子
CAGE_IN = 2.25                                       # 防护笼立柱内角（离方块边）
SHUTTLE_REACH_M = 0.70                               # 梭车中心在前轮轮轴前多少 m（CatapultTuning.SHUTTLE_REACH）


def bar_tip_ahead_px():
    """前起落架弹射杆放下后挂头中心在轮轴前多少 px（铰点前移 + 臂长水平分量）。"""
    return -LG.LB_ZC + LG.LB_LEN * math.cos(LG.LB_DEPLOY - math.pi / 2)


def oct_bars(r):
    """正八边形截面 = 4 根宽 e 的条（0/90° 两根不转，±45° 两根绕轴转）；返回 (半长, 半宽)。"""
    return r, r * math.tan(math.pi / 8)


class Model:
    def __init__(self, name):
        self.name = name
        self.els = []  # dict(from, to, mats{face: material|None}, rot(axis, angle, origin)|None, part)

    def box(self, lo, hi, mats, rot=None, part=""):
        assert all(hi[i] - lo[i] > 0 for i in range(3)), (self.name, lo, hi)
        self.els.append({"from": [float(v) for v in lo], "to": [float(v) for v in hi], "mats": mats, "rot": rot, "part": part})

    def octagon(self, axis, c, r, a0, a1, mats, part=""):
        """沿 axis（'z' 或 'x'）的正八边形柱：中心 c=(u,v)（垂直于轴的两坐标），外接于半径 r 的内切圆，轴向 a0..a1。"""
        L, e = oct_bars(r)
        cu, cv = c
        for k, (hu, hv) in enumerate(((L, e), (e, L), (L, e), (L, e))):
            rot = None if k < 2 else (axis, 45.0 if k == 2 else -45.0, [cu, cv, (a0 + a1) / 2] if axis == "z" else [(a0 + a1) / 2, cu, cv])
            if axis == "z":
                self.box([cu - hu, cv - hv, a0], [cu + hu, cv + hv, a1], mats, rot, part)
            else:
                self.box([a0, cu - hu, cv - hv], [a1, cu + hu, cv + hv], mats, rot, part)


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

def track(part):
    """轨道段：整块、顶面 = 甲板（y 16）。中央槽 x 6..10 深 4 px，槽底两侧导轨；起点后端、末端前端封槽，末端槽里有制动缓冲块。"""
    m = Model(f"emals_track_{part}")
    deck = {"start": "deck_start", "mid": "deck_track", "end": "deck_end"}[part]
    m.box([0, 0, 0], [16, SLOT_FLOOR, 16], m_all("casing", up="slot", east="stator", west="stator"), part="base")
    m.box([0, SLOT_FLOOR, 0], [SLOT_X0, 16, 16], m_all("casing", up=deck, east="slot", down=None), part="deck")
    m.box([SLOT_X1, SLOT_FLOOR, 0], [16, 16, 16], m_all("casing", up=deck, west="slot", down=None), part="deck")
    m.box([SLOT_X0, SLOT_FLOOR, 0], [SLOT_X0 + RAIL_W, SLOT_FLOOR + 1, 16], m_all("rail", down=None), part="rail")
    m.box([SLOT_X1 - RAIL_W, SLOT_FLOOR, 0], [SLOT_X1, SLOT_FLOOR + 1, 16], m_all("rail", down=None), part="rail")
    if part == "start":
        m.box([SLOT_X0, SLOT_FLOOR, 15], [SLOT_X1, 16, 16], m_all("casing", up=deck, north="slot", down=None), part="cap")
    if part == "end":
        m.box([SLOT_X0, SLOT_FLOOR, 0], [SLOT_X1, 16, 1], m_all("casing", up=deck, south="hazard", down=None), part="cap")
        m.box([SLOT_X0 + RAIL_W, SLOT_FLOOR, 1], [SLOT_X1 - RAIL_W, 15, 4], m_all("brake", down=None), part="brake")
    return m


def controller():
    """控制台：机柜 + 斜面操作台（−22.5°，面向北）+ 显示屏罩 + 顶部三色灯。"""
    m = Model("emals_controller")
    m.box([1, 0, 1], [15, 1, 15], m_all("cabinet", up=None), part="plinth")
    m.box([1.5, 1, 3], [14.5, 9, 14.5], m_all("cabinet", north="vent", up=None, down=None), part="body")
    m.box([1.5, 8, 1.5], [14.5, 9.5, 9.5], m_all("cabinet", up="panel"), rot=("x", -22.5, [8, 9, 9]), part="desk")
    m.box([1.5, 9, 9], [14.5, 14, 14.5], m_all("cabinet", down=None), part="hood")
    m.box([3, 10, 8.5], [13, 13.5, 9], m_all("cabinet", north="screen"), part="screen")
    m.box([4, 14, 10], [12, 15, 13], m_all("cabinet", north="lamp", up="panel"), part="lamps")
    m.box([12, 9.5, 4], [13.5, 10.5, 5.5], m_all("knob"), rot=("x", -22.5, [8, 9, 9]), part="knob")
    return m


def storage(with_rotor=False):
    """储能飞轮（轴沿 Z）：两端方形端板 + 八角轴承座 + 四角黄色防护笼；中间露出转子（partial，渲染器转）。"""
    m = Model("emals_storage")
    for z0, z1 in ((0, 2.5), (13.5, 16)):
        inner = "south" if z0 == 0 else "north"
        m.box([0.5, 0.5, z0], [15.5, 15.5, z1], m_all("endplate", **{inner: "housing"}), part="endplate")
    for z0, z1 in ((2.5, 4.5), (11.5, 13.5)):
        m.octagon("z", (8, 8), 3.5, z0, z1, m_all("housing"), part="bearing")
    for cx in (0.75, 16 - CAGE_IN):
        for cy in (0.75, 16 - CAGE_IN):
            m.box([cx, cy, 2.5], [cx + 1.5, cy + 1.5, 13.5], m_all("cage", north=None, south=None), part="cage")
    if with_rotor:
        for e in rotor().els:
            m.els.append(e)
    return m


def rotor():
    """转子（partial，轴沿 Z，绕方块中心转）：盘 R 6.25、厚 5 px，端面 8 扇区铜 / 钢交替，外缘永磁体；轮毂贯通到轴承座。"""
    m = Model("emals_rotor")
    m.octagon("z", (8, 8), ROTOR_R, ROTOR_Z0, ROTOR_Z1, m_all("rotor_rim", north="rotor", south="rotor"), part="disk")
    m.octagon("z", (8, 8), 2.5, 4.5, ROTOR_Z0, m_all("hub"), part="hub")
    m.octagon("z", (8, 8), 2.5, ROTOR_Z1, 11.5, m_all("hub"), part="hub")
    return m


def shuttle():
    """梭车（partial，朝北；y 0 = 甲板顶面，车体中心在方块中心）：槽里的车架 + 颈 + 甲板上的牵引头 + 后部夹爪（夹住弹射杆挂头）。"""
    m = Model("emals_shuttle")
    depth = 16 - SLOT_FLOOR
    m.box([SLOT_X0 + RAIL_W + 0.05, -depth + 0.25, SHUTTLE_Z0], [SLOT_X1 - RAIL_W - 0.05, 0, SHUTTLE_Z1],
          m_all("shuttle_dark"), part="carriage")
    m.box([7.25, 0, 5], [8.75, 0.75, 11], m_all("shuttle_dark"), part="neck")
    m.box([5.5, 0.75, 4.5], [10.5, 2.0, 11], m_all("shuttle"), part="head")
    m.box([6.25, 0.75, 3.25], [9.75, 1.5, 4.5], m_all("shuttle"), part="nose")
    m.box([JAW_X0, 2.0, 9.5], [JAW_X1, 3.25, 11.5], m_all("shuttle_dark"), part="jaw")
    m.box([16 - JAW_X1, 2.0, 9.5], [16 - JAW_X0, 3.25, 11.5], m_all("shuttle_dark"), part="jaw")
    return m


def all_models():
    return {"emals_track_start": track("start"), "emals_track_mid": track("mid"), "emals_track_end": track("end"),
            "emals_controller": controller(), "emals_storage": storage(), "emals_rotor": rotor(), "emals_shuttle": shuttle()}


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
    track = {"variants": {}}
    for part in ("start", "mid", "end"):
        for f, y in FACING_Y.items():
            v = {"model": f"radaraddon:block/emals_track_{part}"}
            if y:
                v["y"] = y
            track["variants"][f"facing={f},part={part}"] = v
    ctrl = {"variants": {}}
    for f, y in FACING_Y.items():
        for pw in ("false", "true"):
            v = {"model": "radaraddon:block/emals_controller"}
            if y:
                v["y"] = y
            ctrl["variants"][f"facing={f},powered={pw}"] = v
    store = {"variants": {"axis=z": {"model": "radaraddon:block/emals_storage"},
                          "axis=x": {"model": "radaraddon:block/emals_storage", "y": 90},
                          "axis=y": {"model": "radaraddon:block/emals_storage", "x": 90}}}
    return {"emals_track": track, "emals_controller": ctrl, "emals_storage": store}


def loot(block):
    return {"type": "minecraft:block", "pools": [{"rolls": 1, "bonus_rolls": 0.0,
            "entries": [{"type": "minecraft:item", "name": f"radaraddon:{block}"}],
            "conditions": [{"condition": "minecraft:survives_explosion"}]}]}


# ---------------- 校验 ----------------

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
    full = ("emals_track_start", "emals_track_mid", "emals_track_end", "emals_controller", "emals_storage")
    for name in full:
        for el in models[name].els:
            if el["rot"] is None and (min(el["from"]) < 0 or max(el["to"]) > 16):
                errs.append(f"{name}: element leaves the block")
    # 轨道：顶面齐平 y 16；槽两侧甲板板与槽宽一致
    for part in ("start", "mid", "end"):
        decks = [e for e in models[f"emals_track_{part}"].els if e["part"] == "deck"]
        if not decks or any(e["to"][1] != 16 for e in decks):
            errs.append(f"track {part}: deck top not flush at y 16")
    # 梭车：车架在槽里、两条导轨之间，牵引头在甲板上；后部夹爪罩住弹射杆挂头（前起落架模型的 LB_X1..LB_PAD）
    sh = {e["part"]: e for e in models["emals_shuttle"].els}
    car = sh["carriage"]
    if not (car["from"][0] >= SLOT_X0 + RAIL_W and car["to"][0] <= SLOT_X1 - RAIL_W and car["from"][1] >= -(16 - SLOT_FLOOR)):
        errs.append("shuttle carriage does not fit between the slot rails")
    if sh["head"]["from"][1] < 0:
        errs.append("shuttle head below deck")
    pad_lo, pad_hi = 8 - LG.LB_PAD, 8 - LG.LB_X1
    if not (JAW_X0 <= pad_lo and pad_hi <= JAW_X1):
        errs.append(f"shuttle jaws {JAW_X0}..{JAW_X1} do not cover launch-bar pads {pad_lo}..{pad_hi}")
    # 纵向：梭车中心在轮轴前 SHUTTLE_REACH，挂头（轮轴前 bar_tip_ahead_px）要落在夹爪 z 范围里（模型朝北，z 大 = 靠后）
    tip_z = 8 + SHUTTLE_REACH_M * 16 - bar_tip_ahead_px()
    jaw = sh["jaw"]
    if not (jaw["from"][2] <= tip_z <= jaw["to"][2]):
        errs.append(f"launch-bar tip z {tip_z:.2f} px not inside shuttle jaws {jaw['from'][2]}..{jaw['to'][2]}")
    # 飞轮：转子八角外接圆在防护笼立柱内角之内、轴向在两轴承座之间
    vert = ROTOR_R / math.cos(math.pi / 8)
    if vert >= math.hypot(8 - CAGE_IN, 8 - CAGE_IN):
        errs.append("rotor sweeps into the cage posts")
    if not (4.5 <= ROTOR_Z0 < ROTOR_Z1 <= 11.5):
        errs.append("rotor overlaps the bearing housings")
    if 8 + vert > 15.5:
        errs.append("rotor sticks out of the end plates' footprint")
    stats["checks"] = {"rotorVertexPx": r4(vert), "cagePostPx": r4(math.hypot(8 - CAGE_IN, 8 - CAGE_IN)),
                       "launchBarPads": [r4(pad_lo), r4(pad_hi)], "jaws": [JAW_X0, JAW_X1], "barTipZ": r4(tip_z)}
    return errs, stats


# ---------------- 演示 ----------------

def preview_payload(models, png_b64, replays):
    nose = LG.build("nose")
    lg_cubes = [{"bone": c["bone"], "min": c["min"], "size": c["size"], "rot": c["rot"], "pivot": c["pivot"]} for c in nose.cubes]
    data = {"texture": "data:image/png;base64," + png_b64, "tex": [W, H, COLS, ROWS], "tiles": TILES, "replays": replays,
            "models": {}, "nose": {"bones": nose.bones, "cubes": lg_cubes, "lbDeploy": LG.LB_DEPLOY,
                                   "hubY": LG.hub_y("nose"), "radius": LG.KINDS["nose"]["radius"], "sag": LG.KINDS["nose"]["sag"],
                                   "travel": LG.KINDS["nose"]["travel"]},
            "consts": {"slot": [SLOT_X0, SLOT_X1, SLOT_FLOOR], "rotorZ": [ROTOR_Z0, ROTOR_Z1], "reach": SHUTTLE_REACH_M}}
    k = LG.KINDS["nose"]
    data["nose"]["link"] = {"d0": LG.link_top_y("nose") - (LG.hub_y("nose") + LG.LINK_ABOVE_HUB), "len": k["link_len"],
                            "side": k["link_side"], "door": k["door_dir"] * math.radians(k["door_deg"])}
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

    files["assets/radaraddon/textures/block/emals.png"] = png
    for name, mdl in models.items():
        put_json(f"assets/radaraddon/models/block/{name}.json", to_json_model(mdl))
    put_json("assets/radaraddon/models/item/emals_track.json", {"parent": "radaraddon:block/emals_track_start"})
    put_json("assets/radaraddon/models/item/emals_controller.json", {"parent": "radaraddon:block/emals_controller"})
    put_json("assets/radaraddon/models/item/emals_storage.json", to_json_model(storage(with_rotor=True), item=True))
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
              "checks": ["Java 坐标 −16..32", "整块模型不出方块", "旋转合法（单轴 0/±22.5/±45）", "最薄 0.2 px", "UV 在贴图格内",
                         "轨道顶面齐平 y 16", "梭车车架在槽里两导轨之间", "梭车夹爪罩住弹射杆挂头（横向 + 纵向）", "转子不扫到防护笼 / 轴承座",
                         "贴图全不透明"],
              "replays": sorted(replays)}
    put_json("validation.json", report)
    return files, errs


GAME_PREFIXES = ("assets/radaraddon/textures/block/emals", "assets/radaraddon/models/block/emals",
                 "assets/radaraddon/models/item/emals", "assets/radaraddon/blockstates/emals", "data/radaraddon/loot_tables/blocks/emals")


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
