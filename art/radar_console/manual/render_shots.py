"""PL-008 operator manual: render the two templates from the REAL mesh dump and project every part's number.

Input: the mesh dump kept by `A3_KEEP_MESH=1 python tools/ai/test_console_a3.py --preview DIR` (DIR/_mesh.txt; it carries
`anchor <scene> <part id> x y z` lines = part centres). Output (next to this file): one JPEG per shot + shots.json
{shot: {template, image, w, h, anchors: {id: [x%, y%, visible]}}}. Visibility = anchor depth vs the rendered depth buffer.
Usage: python3 render_shots.py <dump> [only-shot ...]
"""
import json
import math
import sys
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "a3"))
import render_a3 as ra  # noqa: E402

W, H = 1400, 860
# (shot, template, scene prefix, eye, target)
SHOTS = [
    ("search_overview", "search_operator", "", (-1.6, 2.2, -4.3), (-1.8, 1.0, 0.0)),
    ("search_desk", "search_operator", "", (-2.0, 2.75, -3.5), (-2.0, 0.8, -0.5)),
    ("search_slant", "search_operator", "", (-2.0, 2.35, -2.75), (-2.0, 1.5, 0.35)),
    ("fc_overview", "fire_control", "fc_", (3.2, 2.2, -4.3), (3.0, 1.0, 0.0)),
    ("fc_desk", "fire_control", "fc_", (3.0, 2.75, -3.5), (3.0, 0.8, -0.5)),
    ("fc_slant", "fire_control", "fc_", (3.0, 2.35, -2.75), (3.0, 1.5, 0.35)),
]


def project(cam, P, focal, ss):
    eye, r, u, f = cam
    d = P - eye
    z = float(d @ f)
    if z <= 1e-3:
        return None
    x = W * ss / 2 + float(d @ r) / z * focal
    y = H * ss / 2 - float(d @ u) / z * focal
    return x, y, z


def main():
    dump = Path(sys.argv[1])
    only = set(sys.argv[2:])
    scenes, blocks, _ = ra.load(dump)
    out_json = HERE / "shots.json"
    data = json.loads(out_json.read_text(encoding="utf-8")) if out_json.exists() else {}
    for name, tpl, pre, eye, tgt in SHOTS:
        if only and name not in only:
            continue
        base = ra.block_quads(blocks[pre + "front"]) + ra.ground(-0.0005, -7, 8, -4, 4)
        cam = ra.look_at(np.array(eye), np.array(tgt))
        zs = []
        im = ra.render(scenes[pre + "front"] + base, cam, W, H, zout=zs)
        zbuf, focal, ss = zs[0]
        anchors = {}
        for pid, P in ra.ANCHORS.get(pre + "front", {}).items():
            p = project(cam, P, focal, ss)
            if p is None:
                continue
            x, y, z = p
            inside = 0 <= x < W * ss and 0 <= y < H * ss
            vis = False
            if inside:
                # visible if nothing nearer than the anchor (+ a little slack: the anchor floats over its part)
                win = zbuf[max(0, int(y) - 2):int(y) + 3, max(0, int(x) - 2):int(x) + 3]
                vis = bool(np.isinf(win).any() or win.max() >= z - 0.2)
            if inside and 0.03 * W * ss < x < 0.97 * W * ss and 0.04 * H * ss < y < 0.96 * H * ss:
                anchors[pid] = [round(x / (W * ss) * 100, 2), round(y / (H * ss) * 100, 2), vis]
        img = f"{name}.jpg"
        im.convert("RGB").save(HERE / img, quality=88)
        data[name] = {"template": tpl, "image": img, "w": W, "h": H, "anchors": anchors}
        print(f"{name}: {sum(1 for a in anchors.values() if a[2])}/{len(anchors)} visible callouts")
    out_json.write_text(json.dumps(data, ensure_ascii=False, indent=1), encoding="utf-8")


if __name__ == "__main__":
    main()
