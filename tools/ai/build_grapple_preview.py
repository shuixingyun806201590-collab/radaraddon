"""GRP-1 grapple cannon art preview (for the user before the art is final, card section 3.2): the cannon laid along +x
as facing=east turns it in the world (winch breech at pull level 1, three barrels) on a grey stand-in for CBC's mount,
a hook off the muzzle, the breech at pull levels 0..3, and - given CBC's extracted assets - CBC's own cast-iron cannon
beside it for comparison. Element rotation drawn (tools/ai/model_study_page.py). For checking the art only.
Run: python tools/ai/gen_grapple_art.py --preview-only --out <dir>/radaraddon
     python tools/ai/build_grapple_preview.py --art <dir> --three <dir with three.min.js + OrbitControls.js> --out <html>
         [--cbc <extracted CBC jar's assets/> (createbigcannons/ and minecraft/ under it)]
then screenshot through the page's setView(px, py, pz, tx, ty, tz) (a node Playwright script).
"""
from pathlib import Path
import argparse
import json
import sys

from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
import model_study_page as M  # noqa: E402

EAST = [[0, 0, 1], [1, 0, 0], [0, 1, 0]]          # facing=east (x 90, y 90): model y -> +x (muzzle), z -> up, x -> +z


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--art", required=True, help="dir holding radaraddon/models and radaraddon/textures")
    ap.add_argument("--three", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--cbc")
    a = ap.parse_args()
    stand = Path(a.art) / "stand"
    (stand / "models/block").mkdir(parents=True, exist_ok=True)
    (stand / "textures/block").mkdir(parents=True, exist_ok=True)
    Image.new("RGBA", (16, 16), (138, 143, 147, 255)).save(stand / "textures/block/grey.png")
    faces = {d: {"texture": "#g", "uv": [0, 0, 16, 16]} for d in ("north", "south", "east", "west", "up", "down")}
    (stand / "models/block/mount.json").write_text(json.dumps({"textures": {"g": "stand:block/grey"},
                                                               "elements": [{"from": [1, 0, 1], "to": [15, 16, 15], "faces": faces}]}))
    spec = [{"model": "stand:block/mount", "at": [1, 0, 0]}, {"model": "radaraddon:block/grapple_breech_p1", "at": [0, 1, 0], "q": EAST}]
    spec += [{"model": "radaraddon:block/grapple_barrel", "at": [i, 1, 0], "q": EAST} for i in (1, 2, 3)]
    spec += [{"model": "radaraddon:block/grapple_hook", "at": [5.6, 1, 0], "q": EAST}]
    spec += [{"model": f"radaraddon:block/grapple_breech_p{p}", "at": [3.5, 0, -3 + 1.6 * p], "q": EAST} for p in range(4)]
    roots = [a.art]
    if a.cbc:
        roots.append(a.cbc)
        spec += [{"model": "createbigcannons:block/cast_iron_cannon_end", "at": [0, 1, 3.5], "q": EAST},
                 {"model": "createbigcannons:block/cast_iron_cannon_chamber", "at": [1, 1, 3.5], "q": EAST}]
        spec += [{"model": "createbigcannons:block/cast_iron_cannon_barrel", "at": [i, 1, 3.5], "q": EAST} for i in (2, 3)]
    print("written", M.build(a.out, roots, spec, a.three))


if __name__ == "__main__":
    main()
