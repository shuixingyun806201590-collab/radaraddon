#!/usr/bin/env python3
"""贴图闪烁（z-fighting）检查：同一姿态下，两个块的面共面、朝向相同、有重叠面积，且重叠处露在外面（没被第三个块挡住）
→ 显卡分不清谁在前，远处看就会闪。挡在别的块里面的面、两块贴合处朝向相反的面（夹在两块中间）不算。

用法：python art/landing_gear/zfight.py [--verbose]；库函数 find(obbs) 给 art/emals、art/arrest 的方块模型共用（OBB 同 animcheck）。
"""
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import geometry as G  # noqa: E402
import animcheck as AC  # noqa: E402

sys.path.insert(0, str(HERE.parents[1] / "tools/ai"))
from zfight_lib import find, FACE_NAME  # noqa: E402,F401  核心判定与 tools/ai/zfight_lib.py 共用


def gear_poses(kind):
    """静载放下、收好两种姿态（玩家看得最多的）；可加长的再看加长 1.5 格。"""
    k = G.KINDS[kind]
    stat = k["sag"] * k["travel"]
    poses = [("down", G.pose(kind, 1.0, 1.0 if k["retract"] else 0.0, stat, 0.0, 0.0))]
    if k["retract"]:
        poses.append(("stowed", G.pose(kind, 0.0, 0.0, 0.0, 0.0, 0.0)))
    if G.ext_ok(kind):
        poses.append(("ext1.5", G.pose(kind, 1.0, 1.0 if k["retract"] else 0.0, stat, 0.0, 0.0, ext=1.5)))
    return poses


def run(verbose=False):
    problems = []
    for kind in G.KINDS:
        mdl = G.build(kind)
        for name, p in gear_poses(kind):
            for area, i, fi, j, fj, ctr in find(AC.obbs(mdl, p)):
                msg = (f"{kind} [{name}]: {AC.part(mdl, i)}#{i} {FACE_NAME[fi]} × {AC.part(mdl, j)}#{j} {FACE_NAME[fj]} "
                       f"共面重叠 {area:.2f} px² @ {ctr}")
                problems.append(msg)
    for m in problems if verbose else problems[:40]:
        print("ZFIGHT " + m)
    print("OK" if not problems else f"FAILED {len(problems)}")
    return problems


if __name__ == "__main__":
    sys.exit(1 if run("--verbose" in sys.argv) else 0)
