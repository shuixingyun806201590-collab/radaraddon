"""起落架资源生成：一份几何（geometry.py）→ GeckoLib geo / 动画 / Blockbench 工程 / Java 物品模型 / 贴图 / 方块状态 /
掉落表 / 校验报告 / 3D 演示网页。确定性输出（同输入同字节）。

用法（仓库根目录）：
  python art/landing_gear/build.py            # 生成 art/landing_gear/ 下全部资产 + 演示，并复制游戏资源到 src/main/resources
  python art/landing_gear/build.py --check    # 只核对：重新生成到内存，与仓库里的文件逐字节比较
演示的物理回放来自离线仿真：python tools/ai/test_landing_gear_sim.py --dump art/landing_gear/preview/replays.json
依赖：Pillow。
"""
import argparse
import base64
import hashlib
import io
import json
import math
import re
import sys
import uuid
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import geometry as G  # noqa: E402
sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "tools/ai"))
import zfight_lib as ZF  # noqa: E402
from texture import paint  # noqa: E402

ROOT = HERE.parents[1]
RES = ROOT / "src/main/resources"
ART_ASSETS = HERE / "assets/radaraddon"
NS = uuid.UUID("6b1c3c52-2a4b-4c1e-9a7f-0d6a4f0e1a11")
TEX = 64
BLOCKS = {"nose": "landing_gear_nose", "main": "landing_gear_main", "tail": "landing_gear_tail", "flat": "landing_gear_flat",
          "tandem": "landing_gear_tandem", "pod": "landing_gear_pod",
          "nose_big": "landing_gear_nose_big", "main_big": "landing_gear_main_big", "tail_big": "landing_gear_tail_big"}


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


def face_uv(cube, face):
    """(u, v, w, h)，贴图像素。"""
    mat = cube["mats"][face]
    tx, ty = (G.TILES[mat] % 4) * 16, (G.TILES[mat] // 4) * 16
    fw, fh = face_dims(cube["size"], face)
    if cube["uvmode"] == "disc" and face in ("east", "west"):
        diam = max(cube["size"][1], cube["size"][2])
        w, h = 16 * fw / diam, 16 * fh / diam
    else:
        w, h = min(fw, 16.0), min(fh, 16.0)
    w, h = max(w, 0.5), max(h, 0.5)
    return r4(tx + (16 - w) / 2), r4(ty + (16 - h) / 2), r4(w), r4(h)


# ---------------- GeckoLib geo（Bedrock 1.12.0；x 镜像） ----------------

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
        "description": {"identifier": f"geometry.landing_gear_{kind}", "texture_width": TEX, "texture_height": TEX,
                        "visible_bounds_width": 4, "visible_bounds_height": 4, "visible_bounds_offset": [0, 0, 0]},
        "bones": bones}]}


# ---------------- 演示用关键帧（Blockbench / GeckoLib 动画文件；运行时由代码驱动） ----------------

def cycle_state(kind, t):
    """收起→放下全程演示（与游戏同一时序 G.seq_step）：放下静置 0.5 s → 收起 → 停 1 s → 放下 → 停。"""
    k = G.KINDS[kind]
    if not k["retract"]:
        return 1.0, 0.0
    gs = G.gear_seconds(kind)
    up_until = 0.5 + gs + G.DOOR_SECONDS + 1.0
    st = G.SeqState(kind)
    dt, tt = 0.01, 0.0
    while tt < t - 1e-9:
        G.seq_step(st, min(dt, t - tt), not (0.5 <= tt < up_until), gs)
        tt += dt
    return st.gear, st.door


def cycle_length(kind):
    if not G.KINDS[kind]["retract"]:
        return 2.0
    gs = G.gear_seconds(kind)
    return 0.5 + (gs + G.DOOR_SECONDS) + 1.0 + (G.DOOR_SECONDS + gs) + 0.5


def baked_animations(kind, geckolib_signs):
    """{名字: {骨骼: {rotation/position: {time: [x,y,z]}}}}。geckolib_signs=True 时 x/y 转角取反（GeckoLib 文件约定）。"""
    out = {}
    mdl = G.build(kind)
    names = [b["name"] for b in mdl.bones]
    pivots = {b["name"]: b["pivot"] for b in mdl.bones}
    sx = -1.0 if geckolib_signs else 1.0

    def bake(length, fn, step=0.1):
        bones = {}
        n = int(round(length / step))
        for i in range(n + 1):
            t = round(i * step, 3)
            p = fn(t)
            for name in names:
                rx, ry, rz, py = G.bone_rot(name, p)
                if name in ("door_l", "door_r"):
                    rz = math.copysign(1.0, pivots[name][0]) * p["door"]
                if rx or ry or rz:
                    bones.setdefault(name, {}).setdefault("rotation", {})[f"{t:.2f}"] = [
                        r4(sx * math.degrees(rx)), r4(sx * math.degrees(ry)), r4(math.degrees(rz))]
                if py:
                    bones.setdefault(name, {}).setdefault("position", {})[f"{t:.2f}"] = [0.0, r4(py), 0.0]
        # 补齐首尾帧，避免插值飞掉
        for name, ch in bones.items():
            for key in ch:
                frames = ch[key]
                frames.setdefault("0.00", [0.0, 0.0, 0.0])
        return bones

    k = G.KINDS[kind]
    out["gear_cycle"] = (cycle_length(kind), bake(cycle_length(kind), lambda t: G.pose(kind, *cycle_state(kind, t), 0.0, 0.0, 0.0)))
    sag = k["sag"] * k["travel"]
    out["oleo_compress"] = (2.0, bake(2.0, lambda t: G.pose(kind, 1, 0, sag * (1 + 1.6 * math.sin(math.pi * t / 2.0) ** 2), 0, 0)))
    out["wheel_roll"] = (2.0, bake(2.0, lambda t: G.pose(kind, 1, 0, sag, 0, math.pi * t)))
    if kind in G.STEER_KINDS:
        deg = 50 if kind in G.LB_KINDS else 25
        out["steer_sweep"] = (4.0, bake(4.0, lambda t: G.pose(kind, 1, 0, sag, math.radians(deg) * math.sin(math.pi * t / 2), 0)))
    return out


def to_animation_json(kind_anims):
    anims = {"animation.landing_gear.idle": {"loop": True, "animation_length": 1.0, "bones": {}}}
    for kind, items in kind_anims.items():
        for name, (length, bones) in items.items():
            anims[f"animation.landing_gear_{kind}.{name}"] = {"loop": True, "animation_length": length, "bones": bones}
    return {"format_version": "1.8.0", "animations": anims, "geckolib_format_version": 2}


# ---------------- Blockbench 工程（GeckoLib 动画方块格式；MC 空间） ----------------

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
        e = {"name": f"{c['bone']}_{i}", "box_uv": False, "rescale": False, "locked": False, "render_order": "default",
             "allow_mirror_modeling": True, "from": frm, "to": to, "autouv": 0, "color": G.TILES[c["mats"]["north"]] % 8,
             "origin": [r4(v) for v in c["pivot"]], "faces": faces, "type": "cube", "uuid": uid(kind, "cube", i)}
        if any(c["rot"]):
            e["rotation"] = [r4(v) for v in c["rot"]]
        elements.append(e)
        groups[c["bone"]]["children"].append(e["uuid"])
    # 组织层级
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
        animations.append({"uuid": uid(kind, "anim", name), "name": f"animation.landing_gear_{kind}.{name}",
                           "loop": "loop", "override": False, "length": length, "snapping": 20, "selected": False,
                           "anim_time_update": "", "blend_weight": "", "start_delay": "", "loop_delay": "",
                           "animators": animators})
    return {
        "meta": {"format_version": "4.5", "model_format": "animated_entity_model", "box_uv": False},
        "name": f"landing_gear_{kind}", "model_identifier": f"landing_gear_{kind}",
        "visible_box": [4, 4, 0], "variable_placeholders": "", "variable_placeholder_buttons": [],
        "timeline_setups": [], "unhandled_root_fields": {},
        "resolution": {"width": TEX, "height": TEX},
        "elements": elements, "outliner": outliner,
        "textures": [{"path": "", "name": "landing_gear.png", "folder": "block", "namespace": "radaraddon", "id": "0",
                      "width": TEX, "height": TEX, "uv_width": TEX, "uv_height": TEX, "particle": False,
                      "layers_enabled": False, "sync_to_project": "", "render_mode": "default", "render_sides": "auto",
                      "frame_time": 1, "frame_order_type": "loop", "frame_order": "", "frame_interpolate": False,
                      "visible": True, "internal": True, "saved": True, "uuid": uid(kind, "texture"),
                      "relative_path": "../assets/radaraddon/textures/block/landing_gear.png",
                      "source": "data:image/png;base64," + png_b64}],
        "animations": animations,
    }


# ---------------- Java 物品模型（放下、静载姿态；只用合法旋转） ----------------

def to_item_model(mdl, kind):
    k = G.KINDS[kind]
    p = G.pose(kind, 1.0, 0.0, k["sag"] * k["travel"], 0.0, 0.0)
    bones = {b["name"]: b for b in mdl.bones}
    elements = []
    for c in mdl.cubes:
        if c["bone"] in ("link_upper", "link_lower", "actuator", "actuator_rod", "shock", "shock_rod"):
            continue  # 任意角度的小件不进物品图标
        # 只做平移（静载下活塞上移），旋转只保留立方体自带的 ±45°
        dy = 0.0
        b = bones[c["bone"]]
        while b is not None:
            if b["name"] == "piston":
                dy += p["piston"]
            if b["name"] == "lower":
                dy += p["lower"]
            b = bones.get(b["parent"]) if b["parent"] else None
        # 重型（带长短舱）整体缩到一半、大轮缩到 3/4，才放得进 Java 方块模型的 −16..32
        sc = 0.5 if k["heavy"] else 0.75 if k["big"] else 1.0
        q = lambda v: r4(8 + (v - 8) * sc)
        frm = [q(c["min"][0] + 8), q(c["min"][1] + dy), q(c["min"][2] + 8)]
        to = [q(c["min"][0] + c["size"][0] + 8), q(c["min"][1] + c["size"][1] + dy), q(c["min"][2] + c["size"][2] + 8)]
        faces = {}
        for f in G.FACES:
            u, v, w, h = face_uv(c, f)
            faces[f] = {"uv": [r4(u / 4), r4(v / 4), r4((u + w) / 4), r4((v + h) / 4)], "texture": "#0"}
        e = {"from": frm, "to": to, "faces": faces}
        if any(c["rot"]):
            e["rotation"] = {"angle": r4(c["rot"][0]), "axis": "x",
                             "origin": [q(c["pivot"][0] + 8), q(c["pivot"][1] + dy), q(c["pivot"][2] + 8)]}
        elements.append(e)
    return {
        "credit": "radaraddon landing gear (original), generated by art/landing_gear/build.py",
        "textures": {"0": "radaraddon:block/landing_gear", "particle": "radaraddon:block/landing_gear"},
        "elements": elements,
        "display": {
            "gui": {"rotation": [25, 225, 0], "translation": [0, 3.5, 0], "scale": [0.42, 0.42, 0.42]},
            "ground": {"translation": [0, 4, 0], "scale": [0.3, 0.3, 0.3]},
            "fixed": {"translation": [0, 3, 0], "scale": [0.45, 0.45, 0.45]},
            "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 3, 2], "scale": [0.3, 0.3, 0.3]},
            "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 3, 0], "scale": [0.35, 0.35, 0.35]},
            "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 3, 0], "scale": [0.35, 0.35, 0.35]},
        },
    }


def blockstate(kind):
    """渲染全靠方块实体；方块状态只给粒子模型。半砖平收起落架（VW-3）多一个 half（上半 / 下半装法）。"""
    v = {}
    halves = ("bottom", "top") if G.KINDS[kind]["slab"] else (None,)
    for f in ("north", "east", "south", "west"):
        for h in halves:
            v[f"facing={f}" + (f",half={h}" if h else "")] = {"model": "radaraddon:block/landing_gear_particle"}
    return {"variants": v}


def loot(block):
    return {"type": "minecraft:block", "pools": [{"rolls": 1, "bonus_rolls": 0.0,
            "entries": [{"type": "minecraft:item", "name": f"radaraddon:{block}"}],
            "conditions": [{"condition": "minecraft:survives_explosion"}]}]}


# ---------------- 校验 ----------------

def validate(models, img):
    errs = []
    if img.size != (TEX, TEX):
        errs.append("texture size")
    if img.getchannel("A").getextrema() != (255, 255):
        errs.append("texture not fully opaque")
    need = {"nose": {"bay", "door_l", "door_r", "leg", "collar", "piston", "steer", "link_upper", "link_lower", "actuator",
                     "actuator_rod", "wheel_l", "wheel_r"},
            "main": {"bay", "door_l", "door_r", "leg", "piston", "link_upper", "link_lower", "actuator", "actuator_rod",
                     "wheel_l", "wheel_r"},
            "tail": {"bay", "leg", "piston", "steer", "wheel"},
            "flat": {"bay", "door_l", "door_r", "leg", "twist", "piston", "link_upper", "link_lower", "actuator",
                     "actuator_rod", "wheel_l", "wheel_r", "ext", "lower"},
            "tandem": {"bay", "door_l", "door_r", "leg", "ext", "lower", "piston", "bogie", "actuator", "actuator_rod",
                       "wheel_1", "wheel_2"},
            "pod": {"bay", "door_l", "door_r", "lower", "wheel_1", "wheel_2", "wheel_3", "wheel_4", "wheel_5", "wheel_6"},
            "nose_big": {"bay", "door_l", "door_r", "leg", "ext", "lower", "steer", "arm", "yoke", "launch_bar", "wheel_l", "wheel_r",
                         "actuator", "actuator_rod"},
            "main_big": {"bay", "door_l", "door_r", "leg", "ext", "lower", "arm", "wheel", "shock", "shock_rod", "actuator", "actuator_rod"},
            "tail_big": {"bay", "leg", "steer", "arm", "wheel", "shock", "shock_rod"}}
    stats = {}
    for kind, mdl in models.items():
        names = [b["name"] for b in mdl.bones]
        if len(set(names)) != len(names):
            errs.append(f"{kind}: duplicate bone")
        miss = need[kind] - set(names)
        if miss:
            errs.append(f"{kind}: missing bones {sorted(miss)}")
        for b in mdl.bones:
            if b["parent"] and b["parent"] not in names:
                errs.append(f"{kind}: {b['name']} parent {b['parent']}")
        thin = 0
        for c in mdl.cubes:
            if min(c["size"]) < 0.2:
                thin += 1
            for f in G.FACES:
                u, v, w, h = face_uv(c, f)
                if u < 0 or v < 0 or u + w > TEX + 1e-6 or v + h > TEX + 1e-6 or w <= 0 or h <= 0:
                    errs.append(f"{kind}: uv out of range {c['bone']} {f}")
            if c["mats"]["east"] != c["mats"]["west"]:
                errs.append(f"{kind}: east/west material differs on {c['bone']} (mirror-unsafe)")
            if any(abs(r) not in (0.0, 22.5, 45.0) for r in c["rot"]) or sum(1 for r in c["rot"] if r) > 1:
                errs.append(f"{kind}: illegal cube rotation {c['rot']}")
        if thin:
            errs.append(f"{kind}: {thin} cubes thinner than 0.2 px")
        for e in to_item_model(mdl, kind)["elements"]:
            if min(e["from"]) < -16 or max(e["to"]) > 32:
                errs.append(f"{kind}: item element outside java range -16..32")
        # 左右对称：每个立方体都有 x 镜像同材质的伙伴
        keys = {}
        for c in mdl.cubes:
            k = (re.sub(r"wheel_\d", "wheel_N", c["bone"].replace("_l", "_X").replace("_r", "_X")), round(c["min"][1], 3), round(c["min"][2], 3),
                 round(c["size"][1], 3), round(c["size"][2], 3), round(c["size"][0], 3), tuple(c["rot"]),
                 tuple(sorted(c["mats"].items())))
            keys.setdefault(k, []).append(round(c["min"][0] + c["size"][0] / 2, 3))
        asym = 0
        for k, xs in keys.items():
            xs = sorted(xs)
            if xs != sorted(-x for x in xs):
                asym += 1
        if asym and kind != "tandem":  # 串列双轮按设计不对称（支柱在轮子一侧）
            errs.append(f"{kind}: {asym} asymmetric cube groups")
        stats[kind] = {"bones": len(mdl.bones), "cubes": len(mdl.cubes)}
    return errs, stats


# ---------------- 演示网页 ----------------

def preview_payload(models, png_b64, replays):
    data = {"texture": "data:image/png;base64," + png_b64, "kinds": {}, "replays": replays,
            "consts": {"T_Y": G.T_Y, "ACT_Y": G.ACT_Y, "ACT_Z": G.ACT_Z, "LEVER": G.LEVER, "MAX_VIS_COMP": G.MAX_VIS_COMP,
                       "LINK_ABOVE_RING": G.LINK_ABOVE_RING, "LINK_ABOVE_HUB": G.LINK_ABOVE_HUB}}
    for kind, mdl in models.items():
        cubes = []
        for c in mdl.cubes:
            uvs = {f: list(face_uv(c, f)) for f in G.FACES}
            cubes.append({"bone": c["bone"], "min": [r4(v) for v in c["min"]], "size": [r4(v) for v in c["size"]],
                          "rot": [r4(v) for v in c["rot"]], "pivot": [r4(v) for v in c["pivot"]], "uv": uvs})
        data["kinds"][kind] = {"params": dict(G.KINDS[kind], ext_ok=G.ext_ok(kind)), "bones": mdl.bones, "cubes": cubes,
                               "actMin": r4(G.actuator_range(kind)[0]), "actMountZ": G.act_mount_z(kind),
                               "shockMin": G.shock_range(kind)[0], "cycle": cycle_length(kind),
                               "upUntil": r4(0.5 + G.gear_seconds(kind) + G.DOOR_SECONDS + 1.0)}
    return data


def outputs():
    models = {k: G.build(k) for k in G.KINDS}
    img = paint()
    buf = io.BytesIO()
    img.save(buf, format="PNG", optimize=False)
    png = buf.getvalue()
    png_b64 = base64.b64encode(png).decode()
    errs, stats = validate(models, img)
    files = {}  # 相对 art/landing_gear 的路径 → bytes

    def put_json(rel, obj):
        files[rel] = (json.dumps(obj, ensure_ascii=False, indent=1) + "\n").encode("utf-8")

    files["assets/radaraddon/textures/block/landing_gear.png"] = png
    anims = {}
    for kind, mdl in models.items():
        put_json(f"assets/radaraddon/geo/landing_gear_{kind}.geo.json", to_geo(mdl, kind))
        put_json(f"blockbench/landing_gear_{kind}.bbmodel", to_bbmodel(mdl, kind, png_b64))
        item = to_item_model(mdl, kind)
        ZF.fix_data(item)  # ZF-1：物品图标是静态方块模型，重叠共面的面错开 0.05 px
        put_json(f"assets/radaraddon/models/item/{BLOCKS[kind]}.json", item)
        put_json(f"assets/radaraddon/blockstates/{BLOCKS[kind]}.json", blockstate(kind))
        put_json(f"data/radaraddon/loot_tables/blocks/{BLOCKS[kind]}.json", loot(BLOCKS[kind]))
        anims[kind] = baked_animations(kind, geckolib_signs=True)
    put_json("assets/radaraddon/animations/landing_gear.animation.json", to_animation_json(anims))
    put_json("assets/radaraddon/models/block/landing_gear_particle.json",
             {"parent": "block/block", "textures": {"particle": "radaraddon:block/landing_gear"}})
    replay_path = HERE / "preview/replays.json"
    replays = json.loads(replay_path.read_text(encoding="utf-8")) if replay_path.is_file() else {}
    template = (HERE / "preview/template.html").read_text(encoding="utf-8")
    payload = json.dumps(preview_payload(models, png_b64, replays), separators=(",", ":"))
    files["preview/index.html"] = template.replace("/*__DATA__*/null", payload).encode("utf-8")
    report = {"errors": errs, "models": stats, "texture": {"size": list(img.size), "opaque": "texture not fully opaque" not in errs,
              "sha256": hashlib.sha256(png).hexdigest()},
              "checks": ["正体积", "UV 在 64×64 内", "六面都有 UV", "东西两面同材质（镜像安全）", "立方体旋转合法（单轴 0/±22.5/±45）",
                         "Java 坐标 −16..32", "左右对称", "骨骼齐全且父子有效", "贴图全不透明"],
              "replays": sorted(replays)}
    put_json("validation.json", report)
    return files, errs


GAME_PREFIXES = ("assets/radaraddon/geo/", "assets/radaraddon/animations/", "assets/radaraddon/textures/block/landing_gear",
                 "assets/radaraddon/models/item/landing_gear", "assets/radaraddon/models/block/landing_gear",
                 "assets/radaraddon/blockstates/landing_gear", "data/radaraddon/loot_tables/blocks/landing_gear")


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
