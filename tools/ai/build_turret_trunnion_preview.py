"""PL-023 turret trunnion preview, v2 (user 11-18 on v1: "要更现代 比如说艾布拉姆斯或者t90m"): the trunnion alone; on a
turret ring with a CBC steel gun lying on it (screw breech, chamber over the trunnion, three barrels); and the gun turned
about the chamber's centre to +25 and -10 degrees, to see that the gun clears the cheeks and the cradle bed. For checking the art only (tools/ai/model_study_page.py:
a three.js page, not a Minecraft render).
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
    ("alone", (-2.6, 2.2, -2.9), (0.5, 0.85, 0.5), "耳轴（朝北＝炮口方向）前左看：装甲侧板带 45° 前斜面，扁八角轴承盖在炮轴高度，炮架底座前端也是斜面"),
    ("alone", (3.4, 2.4, 3.4), (0.5, 0.85, 0.5), "后右看：右侧板外的液压高低机油缸（涂漆缸体＋镀铬活塞杆），从底座支架斜着顶进轴承盖下沿"),
    ("ring", (-3.8, 4.2, -5.6), (0.5, 1.6, -0.6), "放在座圈上并装 CBC 钢制炮：药室直接压在耳轴上，两块侧板夹住炮身，炮尾空着好装填"),
    ("up", (8.1, 1.9, -0.4), (0.5, 1.6, -0.4), "侧视仰 +25°（绕药室中心转）：炮尾下沉，不碰炮架底座"),
    ("down", (8.1, 1.9, -0.4), (0.5, 1.6, -0.4), "侧视俯 -10°：炮身前下角离底座斜面最近处仍有空隙"),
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
        "alone": [{"model": t, "at": [0, 0, 0]}],
        "ring": [{"model": "radaraddon:block/turret_ring", "at": [0, 0, 0]}, {"model": t, "at": [0, 1, 0]}] + gun([0, 2, 0], 0),
        "up": [{"model": t, "at": [0, 0, 0]}] + gun([0, 1, 0], 25),
        "down": [{"model": t, "at": [0, 0, 0]}] + gun([0, 1, 0], -10),
    }
    roots = [a.art, str(ROOT / "src/main/resources/assets"), a.cbc, a.create, str(stand)]
    out = Path(a.out)
    out.mkdir(parents=True, exist_ok=True)
    for name, spec in scenes.items():
        print("written", M.build(str(out / f"{name}.html"), roots, spec, a.three))

if __name__ == "__main__":
    main()
