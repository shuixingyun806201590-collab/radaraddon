"""PL-023 turret trunnion preview, v3 (user 11-18 on v2: "要超脱于cbc火炮底座的样式 你看我给你说的那俩的内构张什么样子"):
the fixed mount with its cradle alone; on a turret ring with a CBC steel gun lying on it (screw breech, chamber over the
trunnion, three barrels); and the gun with its cradle turned about the chamber's centre to +25 and -10 degrees (the
cradle model turned as the block entity renderer would turn it), to see that nothing that moves cuts the fixed parts.
For checking the art only (tools/ai/model_study_page.py: a three.js page, not a Minecraft render).
Run: python tools/ai/gen_turret_trunnion_art.py --paint tan|green --out ART
     python tools/ai/build_turret_trunnion_preview.py --art ART --three DIR (three.min.js + OrbitControls.js r128)
         --cbc <CBC 5.8.2 jar's assets/> --create <Create 0.5.1.j jar's assets/> --out PAGES_DIR
then screenshot each scene page (PAGES_DIR/<scene>.html) through its setView(px, py, pz, tx, ty, tz) (a node Playwright
script; shots in VIEWS).
"""
from pathlib import Path
import argparse
import json
import math
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
import model_study_page as M  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
# (scene, camera (px, py, pz), target (tx, ty, tz), caption) for the shots; one page per scene, so nothing else shows behind
VIEWS = [
    ("alone", (-2.6, 2.2, -2.9), (0.5, 0.85, 0.5), "前左看：固定部分刷车体漆，是两根耳轴轴承座立柱、左侧高低机齿轮箱和手轮、右侧稳定器液压站；钢灰色的是随炮俯仰的摇架，前颈套住炮管"),
    ("alone", (3.4, 2.4, 3.4), (0.5, 0.85, 0.5), "后右看：摇架下的两根驻退复进油缸（镀铬杆朝炮尾），右侧带减重孔的炮尾防护板，左侧摇架下沿的齿弧咬着齿轮箱的小齿轮"),
    ("ring", (-3.8, 4.2, -5.6), (0.5, 1.6, -0.6), "装 CBC 钢制炮：摇架两侧板夹住药室，前颈套住炮管，耳轴落在两侧轴承座里，炮尾空着好装填"),
    ("up", (8.1, 1.9, -0.4), (0.5, 1.6, -0.4), "仰 +25°：摇架、齿弧、驻退机、防护板跟炮一起转（游戏里由方块实体渲染器按仰角画），齿弧仍咬着小齿轮"),
    ("down", (8.1, 1.9, -0.4), (0.5, 1.6, -0.4), "俯 -10°：摇架最低处仍在固定件之上，任何仰角都碰不到"),
]


def stand_ins(root):
    """minecraft:block/{block,cube,cube_column} for the page (no vanilla assets here): the turret ring and CBC's chamber
    use them as parents."""
    d = Path(root) / "minecraft/models/block"
    d.mkdir(parents=True, exist_ok=True)
    (d / "block.json").write_text("{}")
    faces = {f: {"texture": "#" + f} for f in ("down", "up", "north", "south", "west", "east")}
    (d / "cube.json").write_text(json.dumps({"parent": "minecraft:block/block", "elements": [{"from": [0, 0, 0], "to": [16, 16, 16], "faces": faces}]}))
    (d / "cube_column.json").write_text(json.dumps({"parent": "minecraft:block/cube", "textures": {
        "particle": "#side", "down": "#end", "up": "#end", "north": "#side", "east": "#side", "south": "#side", "west": "#side"}}))


def gun(anchor, pitch_deg):
    """CBC steel gun lying on a trunnion facing north, turned about the chamber's centre (anchor = its block)."""
    s, c = math.sin(math.radians(pitch_deg)), math.cos(math.radians(pitch_deg))
    f = (0.0, s, -c)                                   # muzzle direction
    centre = [anchor[0] + 0.5, anchor[1] + 0.5, anchor[2] + 0.5]
    fwd = [[1, 0, 0], list(f), [0, c, s]]              # model y -> muzzle
    back = [[1, 0, 0], [0, -s, c], [0, -c, -s]]        # model y -> breech (the end's knob)
    out = []
    for k, model, q in ((-1, "steel_screw_breech", back), (0, "steel_cannon_chamber", fwd),
                        (1, "steel_cannon_barrel", fwd), (2, "steel_cannon_barrel", fwd), (3, "steel_cannon_barrel", fwd)):
        p = [centre[i] + k * f[i] - 0.5 for i in range(3)]
        out.append({"model": "createbigcannons:block/" + model, "at": p, "q": q})
    return out


def cradle(trunnion, pitch_deg):
    """The cradle model (drawn in the trunnion's frame) turned about the gun's axis - the centre of the block above the
    trunnion - by the elevation: the page turns a model about its block's centre, so it is shifted to turn about the axis."""
    s, c = math.sin(math.radians(pitch_deg)), math.cos(math.radians(pitch_deg))
    q = [[1, 0, 0], [0, c, s], [0, -s, c]]            # images of model x, y, z (a turn about +x: the muzzle goes up)
    at = [trunnion[0] - q[1][0], trunnion[1] + 1 - q[1][1], trunnion[2] - q[1][2]]
    return {"model": "radaraddon:block/turret_trunnion_cradle", "at": at, "q": q}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--art", required=True)
    ap.add_argument("--three", required=True)
    ap.add_argument("--cbc", required=True)
    ap.add_argument("--create", required=True)
    ap.add_argument("--out", required=True)
    a = ap.parse_args()
    stand = Path(a.art) / "stand"
    stand_ins(stand)
    t = "radaraddon:block/turret_trunnion"
    scenes = {
        "alone": [{"model": t, "at": [0, 0, 0]}, cradle([0, 0, 0], 0)],
        "ring": [{"model": "radaraddon:block/turret_ring", "at": [0, 0, 0]}, {"model": t, "at": [0, 1, 0]}, cradle([0, 1, 0], 0)]
                + gun([0, 2, 0], 0),
        "up": [{"model": t, "at": [0, 0, 0]}, cradle([0, 0, 0], 25)] + gun([0, 1, 0], 25),
        "down": [{"model": t, "at": [0, 0, 0]}, cradle([0, 0, 0], -10)] + gun([0, 1, 0], -10),
    }
    roots = [a.art, str(ROOT / "src/main/resources/assets"), a.cbc, a.create, str(stand)]
    out = Path(a.out)
    out.mkdir(parents=True, exist_ok=True)
    for name, spec in scenes.items():
        print("written", M.build(str(out / f"{name}.html"), roots, spec, a.three))

if __name__ == "__main__":
    main()
