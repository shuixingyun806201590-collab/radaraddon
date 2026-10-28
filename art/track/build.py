"""TR-1 履带资源生成：一份几何（geometry.py）→ GeckoLib geo / 动画 / Blockbench 工程 / 安装板方块模型 / 物品模型 /
贴图 / 方块状态 / 掉落表 / 校验报告 / 3D 演示网页。确定性输出（同输入同字节）。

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
sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "tools/ai"))
import zfight_lib as ZF  # noqa: E402
from texture import paint  # noqa: E402

ROOT = HERE.parents[1]
RES = ROOT / "src/main/resources"
NS = uuid.UUID("8d1b5f3a-2c64-4e0b-9a77-51c2e8f0d4b6")
TEXTURES = {"casing": "create:block/andesite_casing", "opening": "create:block/gearbox", "track": "radaraddon:block/track"}
LEGAL_ROT = (0.0, 22.5, -22.5, 45.0, -45.0)
BONES = ("root", "susp", "road", "endw") + tuple(f"link_b{i}" for i in range(G.LINKS)) + tuple(f"link_t{i}" for i in range(G.LINKS))
UV_DIV = G.TEX / 16.0  # 贴图像素 → Java 模型 uv（0..16）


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
    """(u, v, w, h) 贴图像素。disc 块除端面外的面：整张圆图铺满轮径（块过轮心，取圆图上它盖住的那一条）；
    其余：面多大取多大（1:1），超过材质区域才拉伸；居中取。"""
    tu, tv, tw, th = G.TILES[cube["mats"][face]]
    fw, fh = face_dims(cube["size"], face)
    if cube.get("uvmode") == "disc" and cube["mats"][face] not in cube["tread"]:
        w, h = tw * fw / cube["diam"], th * fh / cube["diam"]
    else:
        w, h = min(fw, tw), min(fh, th)
    w, h = max(w, 0.5), max(h, 0.5)
    return r4(tu + (tw - w) / 2), r4(tv + (th - h) / 2), r4(w), r4(h)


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
                        "visible_bounds_width": 4, "visible_bounds_height": 3, "visible_bounds_offset": [0, 0.5, 0]},
        "bones": bones}]}


# ---------------- 演示动画（游戏里不播放，骨骼由代码驱动；供 Blockbench / GeckoLib 预览） ----------------

def baked_animations(kind, geckolib_signs):
    """{名字: (长度, {骨骼: {rotation/position: {time: [x,y,z]}}})}。geckolib_signs=True 时 x 转角取反（GeckoLib 文件约定）。"""
    k = G.KINDS[kind]
    sx = -1.0 if geckolib_signs else 1.0
    sc = G.static_comp(kind)
    top = 0.75 * k["travel"]

    def bake(length, fn, step=0.1):
        bones = {}
        n = int(round(length / step))
        for i in range(n + 1):
            t = round(i * step, 3)
            p = fn(t)
            key = f"{t:.2f}"
            for name in BONES:
                rx, py, pz = G.bone_xform(name, p)
                if name in ("road", "endw"):
                    bones.setdefault(name, {}).setdefault("rotation", {})[key] = [r4(sx * math.degrees(rx)), 0.0, 0.0]
                if name == "susp":
                    bones.setdefault(name, {}).setdefault("position", {})[key] = [0.0, r4(py), 0.0]
                if name.startswith("link_"):
                    bones.setdefault(name, {}).setdefault("position", {})[key] = [0.0, 0.0, r4(pz)]
        return bones

    out = {}
    # 1 m/s 前进：2 s 走 2 m（履带板每 0.25 m 一个周期，首尾相接）
    out["roll"] = (2.0, bake(2.0, lambda t: G.pose(kind, sc, 1.0 * t)))
    out["bounce"] = (2.0, bake(2.0, lambda t: G.pose(kind, sc + (top - sc) * 0.5 * (1 - math.cos(math.pi * t)), 0.0)))
    return out


def to_animation_json(kind_anims):
    anims = {"animation.track.idle": {"loop": True, "animation_length": 1.0, "bones": {}}}
    for kind, items in kind_anims.items():
        for name, (length, bones) in items.items():
            anims[f"animation.track_{kind}.{name}"] = {"loop": True, "animation_length": length, "bones": bones}
    return {"format_version": "1.8.0", "animations": anims, "geckolib_format_version": 2}


# ---------------- Blockbench 工程（GeckoLib 动画方块格式；MC 空间；只含活动件，安装板是方块模型） ----------------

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
        "visible_box": [4, 3, 0], "variable_placeholders": "", "variable_placeholder_buttons": [],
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


# ---------------- Java 方块模型（静态安装板，区块渲染） ----------------

def auto_uv(face, frm, to):
    """原版方块模型没写 uv 时按元素位置算的那套（方块坐标 0..16）；写死成显式 uv，缩放后的物品模型也贴得一样。"""
    if face == "down":
        return [frm[0], 16 - to[2], to[0], 16 - frm[2]]
    if face == "up":
        return [frm[0], frm[2], to[0], to[2]]
    if face == "north":
        return [16 - to[0], 16 - to[1], 16 - frm[0], 16 - frm[1]]
    if face == "south":
        return [frm[0], 16 - to[1], to[0], 16 - frm[1]]
    if face == "west":
        return [frm[2], 16 - to[1], to[2], 16 - frm[1]]
    return [16 - to[2], 16 - to[1], 16 - frm[2], 16 - frm[1]]


def plate_java(kind, q=None):
    """安装板元素（方块坐标；q(v, 轴) 再映射，物品模型用来缩放居中）。"""
    els = []
    for e in G.plate(kind):
        frm = [e["from"][j] + (8.0 if j != 1 else 0.0) for j in range(3)]
        to = [e["to"][j] + (8.0 if j != 1 else 0.0) for j in range(3)]
        faces = {}
        for f, (tex, uv) in e["faces"].items():
            faces[f] = {"uv": [r4(v) for v in (uv if uv is not None else auto_uv(f, frm, to))], "texture": "#" + tex}
        if q is not None:
            frm, to = [q(frm[j], j) for j in range(3)], [q(to[j], j) for j in range(3)]
        els.append({"from": [r4(v) for v in frm], "to": [r4(v) for v in to], "faces": faces})
    return els


def block_model(kind):
    return {
        "credit": "radaraddon track mount plate (original), generated by art/track/build.py",
        "parent": "block/block",
        "textures": {"casing": TEXTURES["casing"], "opening": TEXTURES["opening"], "particle": TEXTURES["casing"]},
        "elements": plate_java(kind),
    }


# ---------------- Java 物品模型（安装板 + 中间格静载姿态：负重轮 + 上下履带板；只用合法旋转；缩放、包围盒居中） ----------------

def to_item_model(mdl, kind):
    sc = G.KINDS[kind]["item_scale"]
    cubes = []
    for c in mdl.cubes:
        if c["bone"] == "endw":
            continue
        lo = [c["min"][0] + 8, c["min"][1], c["min"][2] + 8]
        hi = [lo[j] + c["size"][j] for j in range(3)]
        cubes.append((c, lo, hi))
    xs = [v for _, lo, hi in cubes for v in (lo[0], hi[0])] + [0.0, 16.0]
    ys = [v for _, lo, hi in cubes for v in (lo[1], hi[1])] + [0.0, 16.0]
    zs = [v for _, lo, hi in cubes for v in (lo[2], hi[2])] + [0.0, 16.0]
    mid = ((min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2, (min(zs) + max(zs)) / 2)
    q = lambda v, j: r4(8.0 + (v - mid[j]) * sc)
    elements = plate_java(kind, q)
    for c, lo, hi in cubes:
        faces = {}
        for f in G.FACES:
            u, v, w, h = face_uv(c, f)
            faces[f] = {"uv": [r4(u / UV_DIV), r4(v / UV_DIV), r4((u + w) / UV_DIV), r4((v + h) / UV_DIV)], "texture": "#track"}
        e = {"from": [q(lo[j], j) for j in range(3)], "to": [q(hi[j], j) for j in range(3)], "faces": faces}
        if any(c["rot"]):
            e["rotation"] = {"angle": r4(c["rot"][0]), "axis": "x",
                             "origin": [q(c["pivot"][0] + 8, 0), q(c["pivot"][1], 1), q(c["pivot"][2] + 8, 2)]}
        elements.append(e)
    return {
        "credit": "radaraddon track (original), generated by art/track/build.py",
        "textures": dict(TEXTURES, particle=TEXTURES["casing"]),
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


def blockstate(kind):
    """facing（车头）× side（履带在哪一侧）× front × back → 同一个安装板模型（前后连接只影响 GeckoLib 活动件）；
    左侧 = 右侧绕 Y 转 180°（安装板前后对称）。"""
    rot = {"north": 0, "east": 90, "south": 180, "west": 270}
    model = f"radaraddon:block/{G.KINDS[kind]['block']}_plate"
    v = {}
    for f in ("north", "east", "south", "west"):
        for side in ("left", "right"):
            for front in ("false", "true"):
                for back in ("false", "true"):
                    y = (rot[f] + (180 if side == "left" else 0)) % 360
                    e = {"model": model}
                    if y:
                        e["y"] = y
                    v[f"back={back},facing={f},front={front},side={side}"] = e
    return {"variants": v}


def loot(block):
    return {"type": "minecraft:block", "pools": [{"rolls": 1, "bonus_rolls": 0.0,
            "entries": [{"type": "minecraft:item", "name": f"radaraddon:{block}"}],
            "conditions": [{"condition": "minecraft:survives_explosion"}]}]}


# ---------------- 校验 ----------------

def validate(models, img, items, blocks):
    errs = []
    if img.size != (G.TEX, G.TEX):
        errs.append("texture size")
    if img.getchannel("A").getextrema()[0] < 255:
        errs.append("texture not fully opaque")
    stats = {}
    for kind, mdl in models.items():
        names = [b["name"] for b in mdl.bones]
        for b in BONES:
            if b not in names:
                errs.append(f"{kind}: missing bone {b}")
        for b in mdl.bones:
            if b["parent"] and b["parent"] not in names:
                errs.append(f"{kind}: bad parent {b['name']}")
        for i, c in enumerate(mdl.cubes):
            if any(s <= 0 for s in c["size"]):
                errs.append(f"{kind}#{i}: non-positive size")
            if c["rot"][1] or c["rot"][2] or c["rot"][0] not in LEGAL_ROT:
                errs.append(f"{kind}#{i}: illegal rotation {c['rot']}")
            for f in G.FACES:
                u, v, w, h = face_uv(c, f)
                if u < 0 or v < 0 or u + w > G.TEX + 1e-6 or v + h > G.TEX + 1e-6:
                    errs.append(f"{kind}#{i}: uv out of texture")
        stats[kind] = {"cubes": len(mdl.cubes), "bones": len(mdl.bones)}
    for name, m in list(items.items()) + list(blocks.items()):
        for e in m["elements"]:
            if any(v < -16 or v > 32 for v in e["from"] + e["to"]):
                errs.append(f"{name}: element outside -16..32")
            rot = e.get("rotation")
            if rot and (rot["axis"] != "x" or rot["angle"] not in LEGAL_ROT):
                errs.append(f"{name}: illegal element rotation")
    return errs, stats


# ---------------- 演示网页 ----------------

def preview_payload(models, png_b64, replays):
    data = {"texture": "data:image/png;base64," + png_b64, "kinds": {}, "replays": replays,
            "consts": {"HUB_Y": G.HUB_Y, "LINK_PITCH": G.LINK_PITCH, "LINK_LEN": G.LINK_LEN, "LINKS": G.LINKS}}
    for kind, mdl in models.items():
        cubes = []
        for c in mdl.cubes:
            uvs = {f: list(face_uv(c, f)) for f in G.FACES}
            cubes.append({"bone": c["bone"], "min": [r4(v) for v in c["min"]], "size": [r4(v) for v in c["size"]],
                          "rot": [r4(v) for v in c["rot"]], "pivot": [r4(v) for v in c["pivot"]], "uv": uvs})
        k = G.KINDS[kind]
        plate = [{"min": e["from"], "size": [e["to"][j] - e["from"][j] for j in range(3)],
                  "faces": {f: t for f, (t, _) in e["faces"].items()}} for e in G.plate(kind)]
        data["kinds"][kind] = {"params": dict(k, x_c=G.x_c(kind), static=G.static_comp(kind), road_r=G.road_r(kind),
                                              end_r=G.end_r(kind), end_y=G.end_y(kind), r=G.r_px(kind),
                                              speed_per_rpm=2 * math.pi * k["drive_radius"] / 60),
                               "bones": mdl.bones, "cubes": cubes, "plate": plate}
    return data


def outputs():
    models = {k: G.build(k) for k in G.KINDS}
    img = paint()
    buf = io.BytesIO()
    img.save(buf, format="PNG", optimize=False)
    png = buf.getvalue()
    png_b64 = base64.b64encode(png).decode()
    files = {}

    def put_json(rel, obj):
        files[rel] = (json.dumps(obj, ensure_ascii=False, indent=1) + "\n").encode("utf-8")

    files["assets/radaraddon/textures/block/track.png"] = png
    anims, items, blocks = {}, {}, {}
    for kind, mdl in models.items():
        name = G.KINDS[kind]["block"]
        block = block_model(kind)
        ZF.fix_data(block)
        blocks[f"{name}_plate"] = block
        put_json(f"assets/radaraddon/models/block/{name}_plate.json", block)
        put_json(f"assets/radaraddon/geo/{name}.geo.json", to_geo(mdl, kind))
        put_json(f"blockbench/{name}.bbmodel", to_bbmodel(mdl, kind, png_b64))
        item = to_item_model(mdl, kind)
        ZF.fix_data(item)  # ZF-1：物品图标是静态方块模型，重叠共面的面错开 0.05 px
        items[name] = item
        put_json(f"assets/radaraddon/models/item/{name}.json", item)
        put_json(f"assets/radaraddon/blockstates/{name}.json", blockstate(kind))
        put_json(f"data/radaraddon/loot_tables/blocks/{name}.json", loot(name))
        anims[kind] = baked_animations(kind, geckolib_signs=True)
    put_json("assets/radaraddon/animations/track.animation.json", to_animation_json(anims))
    errs, stats = validate(models, img, items, blocks)
    replay_path = HERE / "preview/replays.json"
    replays = json.loads(replay_path.read_text(encoding="utf-8")) if replay_path.is_file() else {}
    template = (HERE / "preview/template.html").read_text(encoding="utf-8")
    payload = json.dumps(preview_payload(models, png_b64, replays), separators=(",", ":"))
    files["preview/index.html"] = template.replace("/*__DATA__*/null", payload).encode("utf-8")
    report = {"errors": errs, "models": stats, "texture": {"size": list(img.size), "opaque": "texture not fully opaque" not in errs,
              "sha256": hashlib.sha256(png).hexdigest()},
              "checks": ["正体积", f"UV 在 {G.TEX}×{G.TEX} 内", "六面都有 UV", "立方体旋转合法（单轴 X，0/±22.5/±45）",
                         "Java 坐标 −16..32", "骨骼齐全且父子有效", "贴图全不透明"],
              "replays": sorted(replays)}
    put_json("validation.json", report)
    return files, errs


GAME_PREFIXES = ("assets/radaraddon/geo/track_", "assets/radaraddon/animations/track.", "assets/radaraddon/textures/block/track.",
                 "assets/radaraddon/models/item/track_", "assets/radaraddon/models/block/track_",
                 "assets/radaraddon/blockstates/track_", "data/radaraddon/loot_tables/blocks/track_")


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
