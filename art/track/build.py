"""TR-1 履带资源生成（R1 仿 M1 艾布拉姆斯）：一份几何（geometry.py）→ GeckoLib geo / 动画 / Blockbench 工程 / 静态方块模型
（安装板 + 侧裙 + 挡泥板，按格种类与左右 8 个变体）/ 物品模型 / 贴图 / 方块状态 / 掉落表 / 校验报告 / 3D 演示网页。确定性输出。

用法（仓库根目录）：
  python art/track/build.py            # 生成 art/track/ 下全部资产 + 演示，并复制游戏资源到 src/main/resources
  python art/track/build.py --check    # 只核对：重新生成到内存，与仓库里的文件逐字节比较
演示的物理回放来自离线仿真：python tools/ai/test_track_sim.py --dump art/track/preview/replays.json
依赖：Pillow。
"""
import argparse
import base64
import hashlib
import io
import json
import math
import sys
import uuid
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import geometry as G  # noqa: E402
import bigend as BE  # noqa: E402
import texture as T  # noqa: E402
sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "tools/ai"))
import zfight_lib as ZF  # noqa: E402

ROOT = HERE.parents[1]
RES = ROOT / "src/main/resources"
NS = uuid.UUID("8d1b5f3a-2c64-4e0b-9a77-51c2e8f0d4b6")
TEXTURE = "radaraddon:block/track"
LEGAL_ROT = (0.0, 22.5, -22.5, 45.0, -45.0)
UV = G.TEX / 16.0  # 贴图像素 → Java 模型 uv（0..16）
TILES = T.TILES


def bones_of(kind):
    return ("root", "road_tbar", "road_arm", "idler_tbar", "idler_arm", "idler_boom", "road_strut", "idler_strut", "road", "idler", "sprocket", "link")


def uid(*parts):
    return str(uuid.uuid5(NS, "/".join(map(str, parts))))


def r4(v):
    return float(f"{v:.4f}") + 0.0


def face_dims(size, face):
    if face in ("north", "south"):
        return size[0], size[1]
    if face in ("east", "west"):
        return size[2], size[1]
    return size[0], size[2]


def tile_uv(mat, fw, fh):
    """tile：从材质区域中间截取面大小 × 4 的一块（超出区域就拉伸）。"""
    tu, tv, tw, th = TILES[mat]
    w, h = min(fw * G.DENS, tw), min(fh * G.DENS, th)
    w, h = max(w, 0.5), max(h, 0.5)
    return tu + (tw - w) / 2, tv + (th - h) / 2, w, h


def face_uv(cube, face):
    """(u, v, w, h) 贴图像素。"""
    mat = cube["mats"][face]
    tu, tv, tw, th = TILES[mat]
    fw, fh = face_dims(cube["size"], face)
    if cube["uvmode"] == "decal":
        u, v, w, h = tu, tv, tw, th
    elif cube["uvmode"] == "disc" and mat not in ("rubber", "steel"):  # 胎面 / 齿盘端面用 tile
        w, h = tw * fw / cube["diam"], th * fh / cube["diam"]
        u, v = tu + (tw - w) / 2, tv + (th - h) / 2
    else:
        u, v, w, h = tile_uv(mat, fw, fh)
    return r4(u), r4(v), r4(w), r4(h)


# ---------------- GeckoLib geo（Bedrock 1.12.0；x 镜像，同 art/car_tire） ----------------

def to_geo(mdl, kind):
    bones = []
    for b in mdl.bones:
        e = {"name": b["name"], "pivot": [r4(-b["pivot"][0]), r4(b["pivot"][1]), r4(b["pivot"][2])]}
        if b["parent"]:
            e["parent"] = b["parent"]
        cubes = []
        for c in mdl.cubes:
            if c["bone"] != b["name"]:
                continue
            cube = {"origin": [r4(-(c["min"][0] + c["size"][0])), r4(c["min"][1]), r4(c["min"][2])],
                    "size": [r4(s) for s in c["size"]], "uv": {}}
            if any(c["rot"]):
                cube["pivot"] = [r4(-c["pivot"][0]), r4(c["pivot"][1]), r4(c["pivot"][2])]
                cube["rotation"] = [r4(-c["rot"][0]), r4(-c["rot"][1]), r4(c["rot"][2])]
            for f in G.FACES:
                u, v, w, h = face_uv(c, f)
                cube["uv"][f] = {"uv": [u, v], "uv_size": [w, h]}
            cubes.append(cube)
        if cubes:
            e["cubes"] = cubes
        bones.append(e)
    return {"format_version": "1.12.0", "minecraft:geometry": [{
        "description": {"identifier": f"geometry.track_{kind}", "texture_width": G.TEX, "texture_height": G.TEX,
                        "visible_bounds_width": 5, "visible_bounds_height": 3, "visible_bounds_offset": [0, 0.5, 0]},
        "bones": bones}]}


# ---------------- 演示动画（游戏里不播放，骨骼由代码驱动；供 Blockbench / GeckoLib 预览） ----------------

def baked_animations(kind, geckolib_signs):
    k = G.KINDS[kind]
    sx = -1.0 if geckolib_signs else 1.0
    sc = G.static_comp(kind)
    top = k["travel"]

    def bake(length, fn, step=0.1):
        bones = {}
        for i in range(int(round(length / step)) + 1):
            t = round(i * step, 3)
            p = fn(t)
            key = f"{t:.2f}"
            for name in bones_of(kind)[1:]:
                rx, py, pz = G.bone_xform(name, p)
                bones.setdefault(name, {}).setdefault("rotation", {})[key] = [r4(sx * math.degrees(rx)), 0.0, 0.0]
                bones[name].setdefault("position", {})[key] = [0.0, r4(py), r4(pz)]
                if name.endswith(("_arm", "_boom")):
                    bones[name].setdefault("scale", {})[key] = [1.0, 1.0, r4(G.bone_scale(name, p))]
        return bones

    # 中间格：1 m/s 前进 2 s；减震上下
    return {"roll": (2.0, bake(2.0, lambda t: G.pose(kind, sc, 1.0 * t))),
            "bounce": (2.0, bake(2.0, lambda t: G.pose(kind, sc + (top - sc) * 0.5 * (1 - math.cos(math.pi * t)), 0.0)))}


def to_animation_json(kind_anims):
    anims = {"animation.track.idle": {"loop": True, "animation_length": 1.0, "bones": {}}}
    for kind, items in kind_anims.items():
        for name, (length, bones) in items.items():
            anims[f"animation.track_{kind}.{name}"] = {"loop": True, "animation_length": length, "bones": bones}
    return {"format_version": "1.8.0", "animations": anims, "geckolib_format_version": 2}


# ---------------- Blockbench 工程（活动件；静态部分是方块模型） ----------------

def to_bbmodel(mdl, kind, png_b64):
    elements, groups = [], {}
    for b in mdl.bones:
        groups[b["name"]] = {"name": b["name"], "origin": [r4(v) for v in b["pivot"]], "rotation": [0, 0, 0],
                             "color": 0, "uuid": uid(kind, "bone", b["name"]), "export": True, "isOpen": True,
                             "locked": False, "visibility": True, "autouv": 0, "children": []}
    for i, c in enumerate(mdl.cubes):
        frm = [r4(v) for v in c["min"]]
        to = [r4(c["min"][j] + c["size"][j]) for j in range(3)]
        faces = {}
        for f in G.FACES:
            u, v, w, h = face_uv(c, f)
            faces[f] = {"uv": [u, v, r4(u + w), r4(v + h)], "texture": 0}
        e = {"name": f"{c['part']}_{i}", "box_uv": False, "rescale": False, "locked": False, "render_order": "default",
             "allow_mirror_modeling": True, "from": frm, "to": to, "autouv": 0, "color": i % 8,
             "origin": [r4(v) for v in c["pivot"]], "faces": faces, "type": "cube", "uuid": uid(kind, "cube", i)}
        if any(c["rot"]):
            e["rotation"] = [r4(v) for v in c["rot"]]
        elements.append(e)
        groups[c["bone"]]["children"].append(e["uuid"])
    for b in mdl.bones:
        if b["parent"]:
            groups[b["parent"]]["children"].append(groups[b["name"]])
    outliner = [groups[b["name"]] for b in mdl.bones if not b["parent"]]
    animations = []
    for name, (length, bones) in baked_animations(kind, geckolib_signs=False).items():
        animators = {}
        for bone, chans in bones.items():
            kfs = []
            for chan, frames in chans.items():
                for t, val in sorted(frames.items(), key=lambda kv: float(kv[0])):
                    kfs.append({"channel": chan, "data_points": [{"x": str(val[0]), "y": str(val[1]), "z": str(val[2])}],
                                "uuid": uid(kind, name, bone, chan, t), "time": float(t), "color": -1,
                                "interpolation": "linear"})
            animators[groups[bone]["uuid"]] = {"name": bone, "type": "bone", "keyframes": kfs}
        animations.append({"uuid": uid(kind, "anim", name), "name": f"animation.track_{kind}.{name}",
                           "loop": "loop", "override": False, "length": length, "snapping": 20, "selected": False,
                           "anim_time_update": "", "blend_weight": "", "start_delay": "", "loop_delay": "",
                           "animators": animators})
    return {
        "meta": {"format_version": "4.5", "model_format": "animated_entity_model", "box_uv": False},
        "name": f"track_{kind}", "model_identifier": f"track_{kind}",
        "visible_box": [5, 3, 0], "variable_placeholders": "", "variable_placeholder_buttons": [],
        "timeline_setups": [], "unhandled_root_fields": {},
        "resolution": {"width": G.TEX, "height": G.TEX},
        "elements": elements, "outliner": outliner,
        "textures": [{"path": "", "name": "track.png", "folder": "block", "namespace": "radaraddon", "id": "0",
                      "width": G.TEX, "height": G.TEX, "uv_width": G.TEX, "uv_height": G.TEX, "particle": False,
                      "layers_enabled": False, "sync_to_project": "", "render_mode": "default", "render_sides": "auto",
                      "frame_time": 1, "frame_order_type": "loop", "frame_order": "", "frame_interpolate": False,
                      "visible": True, "internal": True, "saved": True, "uuid": uid(kind, "texture"),
                      "relative_path": "../assets/radaraddon/textures/block/track.png",
                      "source": "data:image/png;base64," + png_b64}],
        "animations": animations,
    }


# ---------------- Java 方块模型（静态安装板 / 侧裙 / 挡泥板，区块渲染） ----------------

def static_face_uv(e, face, mirror):
    """贴图像素 (u0, v0, u1, v1)：侧裙外侧面按侧裙板（车头前沿 z −9 起）贴、安装板内侧面按方块坐标贴，其余从材质中间截取。"""
    mat = e["faces"][face]
    lo, hi = e["from"], e["to"]
    tu, tv, tw, th = TILES[mat]
    if mat == "skirt" and face == "east":
        zf, zt, yf, yt = lo[2], hi[2], lo[1], hi[1]
        ua = lambda z: tu + ((-z if mirror else z) + 9.0) * G.DENS
        va = lambda y: tv + (G.FENDER_Y - y) * G.DENS
        return ua(zt), va(yt), ua(zf), va(yf)
    if mat == "plate_in" and face == "west":
        ua = lambda z: tu + (z + 8.0) * G.DENS
        va = lambda y: tv + (16.0 - y) * G.DENS
        return ua(lo[2]), va(hi[1]), ua(hi[2]), va(lo[1])
    size = [hi[i] - lo[i] for i in range(3)]
    fw, fh = face_dims(size, face)
    u, v, w, h = tile_uv(mat, fw, fh)
    return u, v, u + w, v + h


def statics_java(kind, variant, mirror, q=None):
    els = []
    for e in G.statics(kind, variant, mirror):
        frm = [e["from"][j] + (8.0 if j != 1 else 0.0) for j in range(3)]
        to = [e["to"][j] + (8.0 if j != 1 else 0.0) for j in range(3)]
        faces = {f: {"uv": [r4(v / UV) for v in static_face_uv(e, f, mirror)], "texture": "#track"} for f in e["faces"]}
        org = [e["origin"][0] + 8.0, e["origin"][1], e["origin"][2] + 8.0]
        if q is not None:
            frm, to, org = [q(frm[j], j) for j in range(3)], [q(to[j], j) for j in range(3)], [q(org[j], j) for j in range(3)]
        el = {"from": [r4(v) for v in frm], "to": [r4(v) for v in to], "faces": faces}
        if e["rot"]:
            el["rotation"] = {"angle": r4(e["rot"]), "axis": "x", "origin": [r4(v) for v in org]}
        els.append(el)
    return els


def model_name(kind, variant, mirror):
    """bare（拆了侧裙）只剩安装板，左右同一份，不出镜像。"""
    return f"{G.KINDS[kind]['block']}_{variant}" + ("_m" if mirror and variant != "bare" else "")


def model_variants():
    """[(变体, 镜像)]：四种格 × 左右 + bare。"""
    return [(v, m) for v in G.BLOCK_VARIANTS for m in (False, True) if not (v == "bare" and m)]


def block_model(kind, variant, mirror):
    return {
        "credit": "radaraddon track mount / skirt (original), generated by art/track/build.py",
        "parent": "block/block",
        "textures": {"track": TEXTURE, "particle": TEXTURE},
        "elements": statics_java(kind, variant, mirror),
    }


# ---------------- Java 物品模型（中间格：安装板 + 侧裙 + 挡泥板 + 负重轮 + 下段 4 块履带板；只用合法旋转） ----------------

def _vv_item_cube(c):
    """VV-1 物品图标：弹簧骨骼静止时转 −90° 朝上（建模沿 +z）——长方块绕骨骼枢轴转 90° 仍是长方块，直接换算成朝上的那块。"""
    if c["bone"] != "vv_spring":
        return c
    py, pz = G.VV_SEAT_Y + G.VV_SEAT_HALF[1], 8.0
    (x0, y0, z0), (sx, sy, sz) = c["min"], c["size"]
    lo = [x0, py + (z0 - pz), pz - (y0 + sy - py)]
    return dict(c, min=lo, size=[sx, sz, sy], pivot=[c["pivot"][0], lo[1] + sz / 2, lo[2] + sy / 2])


def to_item_model(mdl, kind, interleave=False, christie=False, vvss=False):
    """interleave：IL-1 重型交错负重轮履带的物品图标（负重轮换成交错的两只单片轮 + 短梁）；christie：CH-1 克里斯蒂大胶胎负重轮；
    vvss：VV-1 谢尔曼 VVSS 一整组（两个辐条轮在 z ±8、挂在方块下面 VV_DROP，中间支架 / 弹簧座 / 竖弹簧 / 托带轮；两臂斜着，物品模型转不了那个角，不画）。"""
    sc = G.KINDS[kind]["item_scale"]
    cubes = []
    il = set(G.IL_BONES) - {"il_arm"}
    for c in mdl.cubes:
        if (interleave or christie or vvss) and c["bone"] == "road":
            continue
        if c["bone"] == "ch_road" and not christie or (c["bone"] == "vv_road" or c["bone"] in G.VV_BONES) and not vvss:
            continue
        if not (c["item"] or (interleave and c["bone"] in il) or (vvss and c["bone"] in G.VV_BONES)):
            continue
        # VV-3 两臂建模水平、姿态才转到斜着指向轮心，图标里不画；支架斜边 / 托带轮支臂 / 托板斜段（任意角）物品模型转不了，只画正着的块
        if vvss and c["bone"] in ("vv_arm_f", "vv_arm_r"):
            continue
        if vvss and c["bone"] in G.VV_BONES and c["rot"][0] and not any(abs(c["rot"][0] - a) < 1e-6 for a in LEGAL_ROT):
            continue
        # 履带板只有一块骨骼（整排由排尾格重复画）；物品图标在下段摆 4 块（z −6, −2, 2, 6）
        dzs = (-6.0, -2.0, 2.0, 6.0) if c["bone"] == "link" else (0.0,)
        if vvss and c["bone"] == "vv_road":
            dzs = (-8.0 - G.VV_WHEEL_DZ, 8.0 + G.VV_WHEEL_DZ)   # VV-3 组内两轮各往外挪
            c = dict(c, min=[c["min"][0], c["min"][1] - G.VV_DROP, c["min"][2]], pivot=[c["pivot"][0], c["pivot"][1] - G.VV_DROP, c["pivot"][2]])
        elif vvss and c["bone"] in G.VV_BONES:
            dzs, c = (-8.0,), _vv_item_cube(c)
        for dz in dzs:
            lo = [c["min"][0] + 8, c["min"][1], c["min"][2] + 8 + dz]
            hi = [lo[j] + c["size"][j] for j in range(3)]
            cubes.append((dict(c, pivot=[c["pivot"][0], c["pivot"][1], c["pivot"][2] + dz]), lo, hi))
    ys = [v for _, lo, hi in cubes for v in (lo[1], hi[1])] + [0.0, 16.0]
    mid = (8.0, (min(ys) + max(ys)) / 2, 8.0)
    q = lambda v, j: r4(8.0 + (v - mid[j]) * sc)
    elements = [] if vvss else statics_java(kind, "mid", False, q)   # VV-1 不画安装板
    for c, lo, hi in cubes:
        faces = {}
        for f in G.FACES:
            u, v, w, h = face_uv(c, f)
            faces[f] = {"uv": [r4(u / UV), r4(v / UV), r4((u + w) / UV), r4((v + h) / UV)], "texture": "#track"}
        e = {"from": [q(lo[j], j) for j in range(3)], "to": [q(hi[j], j) for j in range(3)], "faces": faces}
        if any(c["rot"]):
            e["rotation"] = {"angle": r4(c["rot"][0]), "axis": "x",
                             "origin": [q(c["pivot"][0] + 8, 0), q(c["pivot"][1], 1), q(c["pivot"][2] + 8, 2)]}
        elements.append(e)
    return {
        "credit": "radaraddon track (original), generated by art/track/build.py",
        "textures": {"track": TEXTURE, "particle": TEXTURE},
        "elements": elements,
        "display": {
            "gui": {"rotation": [25, 225, 0], "translation": [0, 0, 0], "scale": [0.62, 0.62, 0.62]},
            "ground": {"translation": [0, 3, 0], "scale": [0.3, 0.3, 0.3]},
            "fixed": {"scale": [0.6, 0.6, 0.6]},
            "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
            "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4, 0.4, 0.4]},
            "firstperson_lefthand": {"rotation": [0, 225, 0], "scale": [0.4, 0.4, 0.4]},
        },
    }


def variant_for(side, front, back, skirt=True):
    """方块状态 → (变体, 镜像)：车头格 / 车尾格看 front / back；左侧模型绕 Y 转 180°，所以用 z 镜像的那一份；skirt=false → bare。"""
    v = G.variant_of(G.cell_type(front, back), skirt)
    return v, side == "left"


def blockstate(kind, single=None):
    """single：所有状态都用这一个方块模型（VV-1 VVSS 的空模型）。"""
    rot = {"north": 0, "east": 90, "south": 180, "west": 270}
    out = {}
    for f in ("north", "east", "south", "west"):
        for side in ("left", "right"):
            for front in (False, True):
                for back in (False, True):
                    for skirt in (False, True):
                        v, mirror = variant_for(side, front, back, skirt)
                        y = (rot[f] + (180 if side == "left" else 0)) % 360
                        e = {"model": "radaraddon:block/" + (single or model_name(kind, v, mirror))}
                        if y:
                            e["y"] = y
                        out[f"back={str(back).lower()},facing={f},front={str(front).lower()},side={side},skirt={str(skirt).lower()}"] = e
    return {"variants": out}


def big_blockstate():
    """BE-1 大端轮方块状态：朝向 × 侧，全指向空方块模型（不画静态件）。"""
    rot = {"north": 0, "east": 90, "south": 180, "west": 270}
    out = {}
    for f, y in rot.items():
        for side in ("left", "right"):
            e = {"model": "radaraddon:block/track_big_end"}
            if y:
                e["y"] = y
            out[f"facing={f},side={side}"] = e
    return {"variants": out}


def big_item_model(mdl, code):
    """BE-1 大端轮物品图标：那只轮子（齿 / 辐条按物品模型不许的角，不画）+ 不转的轮毂座；居中缩放。"""
    wheel = "big_sprocket" if code == G.BIG_SPROCKET else "big_idler"
    cubes = [c for c in mdl.cubes if (c["bone"] == wheel and c["item"]) or c["bone"] == "big_hub"]
    sc = 0.55
    mid = (8.0, G.BIG_Y, 8.0)
    q = lambda v, j: r4(8.0 + (v - mid[j]) * sc)
    elements = []
    for c in cubes:
        lo = [c["min"][0] + 8, c["min"][1], c["min"][2] + 8]
        hi = [lo[j] + c["size"][j] for j in range(3)]
        faces = {}
        for f in G.FACES:
            u, v, w, h = face_uv(c, f)
            faces[f] = {"uv": [r4(u / UV), r4(v / UV), r4((u + w) / UV), r4((v + h) / UV)], "texture": "#track"}
        e = {"from": [q(lo[j], j) for j in range(3)], "to": [q(hi[j], j) for j in range(3)], "faces": faces}
        if any(c["rot"]):
            e["rotation"] = {"angle": r4(c["rot"][0]), "axis": "x",
                             "origin": [q(c["pivot"][0] + 8, 0), q(c["pivot"][1], 1), q(c["pivot"][2] + 8, 2)]}
        elements.append(e)
    return {
        "credit": "radaraddon big track end wheel (original), generated by art/track/build.py",
        "textures": {"track": TEXTURE, "particle": TEXTURE},
        "elements": elements,
        "display": {
            "gui": {"rotation": [25, 225, 0], "translation": [0, 0, 0], "scale": [0.62, 0.62, 0.62]},
            "ground": {"translation": [0, 3, 0], "scale": [0.3, 0.3, 0.3]},
            "fixed": {"scale": [0.6, 0.6, 0.6]},
            "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
            "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4, 0.4, 0.4]},
        },
    }


def loot(block):
    return {"type": "minecraft:block", "pools": [{"rolls": 1, "bonus_rolls": 0.0,
            "entries": [{"type": "minecraft:item", "name": f"radaraddon:{block}"}],
            "conditions": [{"condition": "minecraft:survives_explosion"}]}]}


def layered_loot(block, top):
    """IB-1 叠层方块：掉 layers 个（同海泡菜：每层一个 set_count，按方块状态 layers 判）。"""
    fns = [{"function": "minecraft:set_count", "count": float(k), "add": False,
            "conditions": [{"condition": "minecraft:block_state_property", "block": f"radaraddon:{block}", "properties": {"layers": str(k)}}]}
           for k in range(2, top + 1)]
    return {"type": "minecraft:block", "pools": [{"rolls": 1, "bonus_rolls": 0.0,
            "entries": [{"type": "minecraft:item", "name": f"radaraddon:{block}", "functions": fns}],
            "conditions": [{"condition": "minecraft:survives_explosion"}]}]}


# ---------------- 校验 ----------------

def validate(models, img, items, blocks):
    errs = []
    if img.size != (G.TEX, G.TEX):
        errs.append("texture size")
    alpha = img.getchannel("A")
    for name, (u, v, w, h) in TILES.items():
        if name not in T.DECALS and alpha.crop((u, v, u + w, v + h)).getextrema()[0] < 255:
            errs.append(f"texture region {name} not opaque")
    stats = {}
    for kind, mdl in models.items():
        names = [b["name"] for b in mdl.bones]
        for b in bones_of(kind) + G.BOGIE_BONES + G.IL_BONES + G.CH_BONES:   # TR-6 F 平衡肘 / IL-1 交错骨骼（不进演示动画，游戏里按样式摆）
            if b not in names:
                errs.append(f"{kind}: missing bone {b}")
        for b in mdl.bones:
            if b["parent"] and b["parent"] not in names:
                errs.append(f"{kind}: bad parent {b['name']}")
        for i, c in enumerate(mdl.cubes):
            if any(s <= 0 for s in c["size"]):
                errs.append(f"{kind}#{i}: non-positive size")
            if c["rot"][1] or c["rot"][2]:
                errs.append(f"{kind}#{i}: rotation off the X axis")
            if c["item"] and c["rot"][0] not in LEGAL_ROT:
                errs.append(f"{kind}#{i}: item cube with illegal rotation {c['rot']}")
            for f in G.FACES:
                u, v, w, h = face_uv(c, f)
                if u < 0 or v < 0 or u + w > G.TEX + 1e-6 or v + h > G.TEX + 1e-6:
                    errs.append(f"{kind}#{i}: uv out of texture")
        stats[kind] = {"cubes": len(mdl.cubes), "bones": len(mdl.bones), "item_cubes": sum(c["item"] for c in mdl.cubes)}
    for name, m in list(items.items()) + list(blocks.items()):
        for e in m["elements"]:
            if any(v < -16 or v > 32 for v in e["from"] + e["to"]):
                errs.append(f"{name}: element outside -16..32")
            rot = e.get("rotation")
            if rot and (rot["axis"] != "x" or rot["angle"] not in LEGAL_ROT):
                errs.append(f"{name}: illegal element rotation")
            for f, fc in e["faces"].items():
                if any(x < 0 or x > 16 + 1e-6 for x in fc["uv"]):
                    errs.append(f"{name}: face uv outside 0..16")
    return errs, stats


# ---------------- 演示网页 ----------------

def preview_payload(models, png_b64, replays, mark_b64=""):
    data = {"texture": "data:image/png;base64," + png_b64, "mark": "data:image/png;base64," + mark_b64, "kinds": {}, "replays": replays,
            "consts": {"HUB_Y": G.HUB_Y, "LINK_PITCH": G.LINK_PITCH, "P0": G.P0, "REST_Z": G.REST_Z, "TEX": G.TEX,
                       "FENDER_Y": G.FENDER_Y, "LINK_MIN": G.LINK_MIN, "END_DY": list(G.END_DY), "END_DZ": list(G.END_DZ), "DROP_MAX": G.DROP_MAX,
                       "CLIMB_GAIN": G.CLIMB_GAIN, "CLIMB_MAX": G.CLIMB_MAX, "FLAT_HALF": G.FLAT_HALF, "BOOM_Z": G.BOOM_Z,
                       "LOOP_TAU": G.LOOP_TAU, "SHOE_HALF": G.SHOE_HALF, "PUSH_TOL": G.PUSH_TOL,
                       "BOGIE_PIN_DZ": G.BOGIE_PIN_DZ, "BOGIE_SPRING_AT": G.BOGIE_SPRING_AT,
                       "TBAR_R": G.TBAR_R, "PLATE_TOP": G.PLATE_TOP, "PLATE_HALF": G.PLATE_HALF, "DEAD_TILT": G.DEAD_TILT,
                       "DEAD_SLIDE": G.DEAD_SLIDE, "ARM_MID_X": G.ARM_MID_X, "BOOM_MID_X": G.BOOM_MID_X,
                       "IL_DZ": G.IL_DZ, "IL_BEAM_END": G.IL_BEAM_END, "IL_BEAM_OVER": G.IL_BEAM_OVER,
                       "VV_DROP": G.VV_DROP, "VV_PIN_Y": G.VV_PIN_Y, "VV_PIN_DZ": G.VV_PIN_DZ, "VV_SEAT_Y": G.VV_SEAT_Y,
                       "VV_SEAT_HALF": G.VV_SEAT_HALF[1], "VV_SEAT_GAIN": G.VV_SEAT_GAIN, "VV_SEAT_GAP": G.VV_SEAT_GAP,
                       "VV_SEAT_LOW": G.VV_SEAT_LOW, "VV_CAP_Y": G.VV_CAP_Y, "VV_ROLLER_Y": G.VV_ROLLER_Y, "VV_ROLLER_R": G.VV_ROLLER_R, "VV_ROLLER_TOUCH": G.VV_ROLLER_TOUCH, "VVB_DROP": G.VVB_DROP, "VVB_WHEEL_R": G.VVB_WHEEL_R, "VVB_WHEEL_DY": G.VVB_WHEEL_DY, "VVB_HUB": G.VVB_HUB, "VVB_PIN_Y": G.VVB_PIN_Y, "VVB_PIN_DZ": G.VVB_PIN_DZ, "VVB_ROLLER_Y": G.VVB_ROLLER_Y, "VVB_ROLLER_R": G.VVB_ROLLER_R, "VVB_ROLLER_Z": G.VVB_ROLLER_Z, "IB_R": G.IB_R, "IB_DY": G.IB_DY, "IB_DROP": G.IB_DROP, "IB_MAX": G.IB_MAX, "IB_MIN_GAP": G.ib_min_gap(), "IB_ARM_DZ": G.IB_ARM_DZ, "IB_PIV_Y": G.IB_PIV_Y, "IB_ARM_LEN": G.ib_arm_len(), "IB_PEG_GAP": G.IB_PEG_GAP, "IB_PEG_R": G.IB_PEG_R, "IB_DAMP": G.IB_DAMP, "IB_MASS": G.IB_MASS, "IB_MASS_LAYER": G.IB_MASS_LAYER,
                       "VV_WHEEL_R": G.VV_WHEEL_R, "VV_WHEEL_DY": G.VV_WHEEL_DY, "VV_WHEEL_DZ": G.VV_WHEEL_DZ, "VV_ROLLER_DZ": G.VV_ROLLER_DZ}}
    for kind, mdl in models.items():
        cubes = []
        for c in mdl.cubes:
            cubes.append({"bone": c["bone"], "min": [r4(v) for v in c["min"]], "size": [r4(v) for v in c["size"]],
                          "rot": [r4(v) for v in c["rot"]], "pivot": [r4(v) for v in c["pivot"]],
                          "uv": {f: list(face_uv(c, f)) for f in G.FACES}})
        statics = {}
        for v, mirror in model_variants():
            statics[model_name(kind, v, mirror)] = [
                {"min": e["from"], "size": [e["to"][j] - e["from"][j] for j in range(3)], "rot": e["rot"], "origin": e["origin"],
                 "uv": {f: [r4(x) for x in static_face_uv(e, f, mirror)] for f in e["faces"]}}
                for e in G.statics(kind, v, mirror)]
        k = G.KINDS[kind]
        data["kinds"][kind] = {"params": dict(k, x_c=G.x_c(kind), static=G.static_comp(kind), road_r=G.road_r(kind),
                                              r=G.r_px(kind), y_b0=G.y_b0(kind), rho_s=G.sprocket_rho(kind),
                                              y_i=G.idler_y(kind), y_s=G.sprocket_y(kind), contact_r=G.contact_r(kind),
                                              susp_max=G.susp_max(kind), fender_dy=G.fender_dy_max(kind), bogie_droop=G.bogie_droop(kind),
                                              wheel_ri=G.end_wheel_r(kind, True), wheel_rs=G.end_wheel_r(kind, False), il_min_gap=G.il_min_gap(kind),
                                              presets=[list(p) for p in G.PRESETS[kind]],
                                              speed_per_rpm=2 * math.pi * G.drive_radius(kind) / 60),
                               "bones": mdl.bones, "cubes": cubes, "statics": statics}
    # BE-1 大端轮方块的活动件（预览在排的两头画）
    bm = BE.build()
    data["bigend"] = {"bones": bm.bones, "cubes": [{"bone": c["bone"], "min": [r4(v) for v in c["min"]], "size": [r4(v) for v in c["size"]],
                                                   "rot": [r4(v) for v in c["rot"]], "pivot": [r4(v) for v in c["pivot"]],
                                                   "uv": {f: list(face_uv(c, f)) for f in G.FACES}} for c in bm.cubes]}
    data["consts"].update({"BIG_Y": G.BIG_Y, "BIG_DZ": G.BIG_DZ, "BIG_RHO": G.big_rho(), "BIG_RIM": BE.rim_r(), "BIG_MOUNT_DY": BE.MOUNT_DY})
    return data


def outputs():
    models = {k: G.build(k) for k in G.KINDS}
    img = T.paint()
    buf = io.BytesIO()
    img.save(buf, format="PNG", optimize=False)
    png = buf.getvalue()
    png_b64 = base64.b64encode(png).decode()
    files = {}

    def put_json(rel, obj):
        files[rel] = (json.dumps(obj, ensure_ascii=False, indent=1) + "\n").encode("utf-8")

    files["assets/radaraddon/textures/block/track.png"] = png
    mark = io.BytesIO()
    T.paint_mark().save(mark, format="PNG", optimize=False)
    files["assets/radaraddon/textures/block/track_mark.png"] = mark.getvalue()
    anims, items, blocks = {}, {}, {}
    for kind, mdl in models.items():
        name = G.KINDS[kind]["block"]
        for v, mirror in model_variants():
            bm = block_model(kind, v, mirror)
            ZF.fix_data(bm)
            mn = model_name(kind, v, mirror)
            blocks[mn] = bm
            put_json(f"assets/radaraddon/models/block/{mn}.json", bm)
        put_json(f"assets/radaraddon/geo/{name}.geo.json", to_geo(mdl, kind))
        put_json(f"blockbench/{name}.bbmodel", to_bbmodel(mdl, kind, png_b64))
        item = to_item_model(mdl, kind)
        ZF.fix_data(item)  # ZF-1：物品图标是静态方块模型，重叠共面的面错开 0.05 px
        items[name] = item
        put_json(f"assets/radaraddon/models/item/{name}.json", item)
        put_json(f"assets/radaraddon/blockstates/{name}.json", blockstate(kind))
        put_json(f"data/radaraddon/loot_tables/blocks/{name}.json", loot(name))
        anims[kind] = baked_animations(kind, geckolib_signs=True)
        # CH-1 克里斯蒂悬挂履带：方块模型 / 方块状态同本型，物品图标画大胶胎负重轮
        cb = G.CH_BLOCKS[kind]
        item = to_item_model(mdl, kind, christie=True)
        ZF.fix_data(item)
        items[cb] = item
        put_json(f"assets/radaraddon/models/item/{cb}.json", item)
        put_json(f"assets/radaraddon/blockstates/{cb}.json", blockstate(kind))
        put_json(f"data/radaraddon/loot_tables/blocks/{cb}.json", loot(cb))
        if kind == G.VV_KIND:
            # VV-1 谢尔曼 VVSS 重型履带：不画静态方块模型（没有安装板 / 侧裙，空模型只给破坏粒子贴图），物品图标画一整组 VVSS
            item = to_item_model(mdl, kind, vvss=True)
            ZF.fix_data(item)
            items[G.VV_BLOCK] = item
            put_json(f"assets/radaraddon/models/item/{G.VV_BLOCK}.json", item)
            bm = {"credit": "radaraddon VVSS track (no static parts), generated by art/track/build.py", "parent": "block/block",
                  "textures": {"track": TEXTURE, "particle": TEXTURE}, "elements": []}
            blocks[G.VV_BLOCK] = bm
            put_json(f"assets/radaraddon/models/block/{G.VV_BLOCK}.json", bm)
            put_json(f"assets/radaraddon/blockstates/{G.VV_BLOCK}.json", blockstate(kind, G.VV_BLOCK))
            put_json(f"data/radaraddon/loot_tables/blocks/{G.VV_BLOCK}.json", loot(G.VV_BLOCK))
            # VB-1 大号谢尔曼 VVSS：同上（物品图标同小号那一整组：大号就是小号放大，图标看不出大小）
            items[G.VVB_BLOCK] = item
            put_json(f"assets/radaraddon/models/item/{G.VVB_BLOCK}.json", item)
            blocks[G.VVB_BLOCK] = bm
            put_json(f"assets/radaraddon/models/block/{G.VVB_BLOCK}.json", bm)
            put_json(f"assets/radaraddon/blockstates/{G.VVB_BLOCK}.json", blockstate(kind, G.VVB_BLOCK))
            put_json(f"data/radaraddon/loot_tables/blocks/{G.VVB_BLOCK}.json", loot(G.VVB_BLOCK))
        if kind == G.IL_KIND:
            # IL-1 重型交错负重轮履带：方块模型 / 方块状态同重型（静态件一样），物品图标画交错轮
            item = to_item_model(mdl, kind, interleave=True)
            ZF.fix_data(item)
            items[G.IL_BLOCK] = item
            put_json(f"assets/radaraddon/models/item/{G.IL_BLOCK}.json", item)
            put_json(f"assets/radaraddon/blockstates/{G.IL_BLOCK}.json", blockstate(kind))
            put_json(f"data/radaraddon/loot_tables/blocks/{G.IL_BLOCK}.json", loot(G.IL_BLOCK))
            # IB-1 大号交错负重轮：不画安装板（用户「大号的轮都不要内侧的板子」：空方块模型，同 VVSS），物品图标同交错；
            # 方块状态多一个 layers（变体键不写它 = 每层都用同一份），挖掉掉 layers 个
            items[G.IB_BLOCK] = item
            put_json(f"assets/radaraddon/models/item/{G.IB_BLOCK}.json", item)
            ibm = {"credit": "radaraddon big interleaved track (no static parts), generated by art/track/build.py", "parent": "block/block",
                   "textures": {"track": TEXTURE, "particle": TEXTURE}, "elements": []}
            blocks[G.IB_BLOCK] = ibm
            put_json(f"assets/radaraddon/models/block/{G.IB_BLOCK}.json", ibm)
            put_json(f"assets/radaraddon/blockstates/{G.IB_BLOCK}.json", blockstate(kind, G.IB_BLOCK))
            put_json(f"data/radaraddon/loot_tables/blocks/{G.IB_BLOCK}.json", layered_loot(G.IB_BLOCK, G.IB_MAX))
    # BE-1 大诱导轮 / 大主动轮：一份 geo（两种方块共用），不画静态件（空方块模型），物品图标画那只轮子 + 轮毂座
    bmdl = BE.build()
    put_json("assets/radaraddon/geo/track_big_end.geo.json", to_geo(bmdl, "big_end"))
    bbm = {"credit": "radaraddon big track end wheel (no static parts), generated by art/track/build.py", "parent": "block/block",
           "textures": {"track": TEXTURE, "particle": TEXTURE}, "elements": []}
    blocks["track_big_end"] = bbm
    put_json("assets/radaraddon/models/block/track_big_end.json", bbm)
    for code, bname in G.BIG_BLOCKS.items():
        item = big_item_model(bmdl, code)
        ZF.fix_data(item)
        items[bname] = item
        put_json(f"assets/radaraddon/models/item/{bname}.json", item)
        put_json(f"assets/radaraddon/blockstates/{bname}.json", big_blockstate())
        put_json(f"data/radaraddon/loot_tables/blocks/{bname}.json", loot(bname))
    put_json("assets/radaraddon/animations/track.animation.json", to_animation_json(anims))
    errs, stats = validate(models, img, items, blocks)
    replay_path = HERE / "preview/replays.json"
    replays = json.loads(replay_path.read_text(encoding="utf-8")) if replay_path.is_file() else {}
    template = (HERE / "preview/template.html").read_text(encoding="utf-8")
    payload = json.dumps(preview_payload(models, png_b64, replays, base64.b64encode(mark.getvalue()).decode()), separators=(",", ":"))
    files["preview/index.html"] = template.replace("/*__DATA__*/null", payload).encode("utf-8")
    report = {"errors": errs, "models": stats, "texture": {"size": list(img.size), "sha256": hashlib.sha256(png).hexdigest(),
              "transparent_regions": sorted(T.DECALS)},
              "checks": ["正体积", f"UV 在 {G.TEX}×{G.TEX} 内", "六面都有 UV", "只绕 X 转；物品模型用到的块只用 0/±22.5/±45",
                         "Java 坐标 −16..32", "骨骼齐全且父子有效", "贴图全不透明"],
              "replays": sorted(replays)}
    put_json("validation.json", report)
    return files, errs


GAME_PREFIXES = ("assets/radaraddon/geo/track_", "assets/radaraddon/animations/track.", "assets/radaraddon/textures/block/track.",
                 "assets/radaraddon/textures/block/track_mark.",
                 "assets/radaraddon/models/item/track_", "assets/radaraddon/models/block/track_",
                 "assets/radaraddon/blockstates/track_", "data/radaraddon/loot_tables/blocks/track_")


def game_files(files):
    return {rel: data for rel, data in files.items() if rel.startswith(GAME_PREFIXES)}


# GT-1 巨型履带的方块状态 / 物品模型 / 战利品表 / 方块模型同前缀但不归本脚本（giant.py 与手写）：不算「不再生成」，不然 build.py 会把它们删掉
FOREIGN_PREFIX = "track_giant_"


def stale_game_files(files):
    """仓库里有、这次不再生成的履带资源（比如改名前的旧模型）；巨型履带的（{FOREIGN_PREFIX}）不归本脚本，跳过。"""
    out = []
    for base in (HERE, RES):
        for pre in GAME_PREFIXES:
            folder = base / Path(pre).parent
            for p in folder.glob(Path(pre).name + "*"):
                rel = str(p.relative_to(base)).replace("\\", "/")
                if rel not in files and not p.name.startswith(FOREIGN_PREFIX):
                    out.append(p)
    return out


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--check", action="store_true")
    args = ap.parse_args()
    files, errs = outputs()
    targets = {HERE / rel: data for rel, data in files.items()}
    targets.update({RES / rel: data for rel, data in game_files(files).items()})
    extra = stale_game_files(files)
    if args.check:
        stale = [str(p.relative_to(ROOT)) for p, d in targets.items() if not p.is_file() or p.read_bytes() != d]
        stale += [str(p.relative_to(ROOT)) + " (不再生成)" for p in extra]
        for s in stale:
            print("STALE", s)
        for e in errs:
            print("ERROR", e)
        print("OK" if not stale and not errs else f"FAILED stale={len(stale)} errors={len(errs)}")
        sys.exit(1 if stale or errs else 0)
    for p in extra:
        p.unlink()
    for p, d in targets.items():
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_bytes(d)
    for e in errs:
        print("ERROR", e)
    print(f"wrote {len(targets)} files, removed {len(extra)}; errors={len(errs)}")
    sys.exit(1 if errs else 0)


if __name__ == "__main__":
    main()
