#!/usr/bin/env python3
"""GV-3 L9 蓝图校验：仓库里的 t72.nbt 过全部离线检查，与生成器逐字节一致，与 Java 常量一致；变异必须被抓到。

检查项见 tools/ai/ground_blueprint.py check()：两侧履带对称连续朝前、侧别与端格标志、核心朝前、转台 / 炮座 / 耳轴、
CBC 炮身连接与装药规则（初速 / 应力 / 散布 / 卡膛）、Create 组装泛洪只吃炮塔 + 炮、组装前后重心在两履带之间且偏低、质量、
尺寸（BlueprintIO 内置蓝图上限）、低矮炮塔、楔形前装甲、炮塔 360° × 俯仰 −6…+14° 炮身不碰车体（俯角表）、出膛点与首 tick
弹道段在车体外、炮口高度与伸出。

Run: python tools/ai/test_ground_blueprint.py [--verbose]
"""
from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import ground_blueprint as gb  # noqa: E402

JAVA_SPEC = gb.REPO / "src/main/java/com/yourname/radaraddon/ai/ground/gun/GroundGunSpec.java"


def run_checks(blocks, meta=None):
    res, prof = gb.check(blocks, meta)
    return {n: (ok, info) for ok, n, info in res}, prof


def mutate(name):
    b = gb.build_model()
    if name == "drop-right-track-cell":
        b = [x for x in b if not (x.name == gb.TRACK_ID and x.r == 2 and x.f == 0)]
        return b, ["tracks-symmetric-contiguous"]
    if name == "core-faces-back":
        for x in b:
            if x.name == gb.CORE_ID:
                x.props["facing"] = "north"
        return b, ["core-forward"]
    if name == "flat-glacis":
        for x in b:
            if x.key() == (0, 0, 2):
                x.name, x.props = gb.HULL_ID, {}
        return b, ["depression-profile", "glacis-wedge"]
    if name == "cannon-not-connected":
        for x in b:
            if x.name == gb.BARREL_ID and x.f == 4:
                x.nbt = {"Connections": [], "Welds": []}
        return b, ["gun-connections"]
    if name == "track-sides-swapped":
        for x in b:
            if x.name == gb.TRACK_ID:
                x.props["side"] = "left" if x.r > 0 else "right"
        return b, ["tracks-side-outward"]
    if name == "heavy-block-one-side":
        for x in b:
            if x.key() == (-1, 0, -3):
                x.name = "minecraft:iron_block"
        gb.VS_MASS["minecraft:iron_block"] = 7840.0
        return b, ["com-lateral[组装后]"]
    if name == "short-gun":
        b = [x for x in b if not (x.name == gb.BARREL_ID and x.f == 6)]
        for x in b:
            if x.name == gb.BARREL_ID and x.f == 5:
                x.nbt = {"Connections": ["north"], "Welds": []}
        return b, ["gun-cbc-rules", "gun-layout"]
    if name == "hull-block-in-turret":
        b.append(gb.Block(1, 1, 2, gb.HULL_ID))   # 车体甲板上一块，紧贴炮塔前颊
        return b, ["depression-profile"]
    if name == "mount-blocked-above":
        b.append(gb.Block(0, 2, 1, gb.HATCH_ID, {"facing": "south", "half": "bottom", "open": "false"}, group="turret"))
        return b, ["mount-assembles-trunnion"]
    raise ValueError(name)


MUTATIONS = ["drop-right-track-cell", "core-faces-back", "flat-glacis", "cannon-not-connected", "track-sides-swapped",
             "heavy-block-one-side", "short-gun", "hull-block-in-turret", "mount-blocked-above"]


def java_table():
    s = JAVA_SPEC.read_text(encoding="utf-8")
    m = re.search(r"T72_DEPRESSION = \{([^}]*)\}", s)
    vals = [float(x) for x in re.findall(r"-?\d+(?:\.\d+)?", m.group(1))] if m else []
    t72 = re.search(r"new GroundGunSpec\(24\.0, [\d.]+, (-?[\d.]+), (-?[\d.]+), .*?, (\d+), 0\.0, (\d+),\s*([\d.]+),", s, re.S)
    return vals, t72


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--verbose", action="store_true")
    a = ap.parse_args()
    rows = []
    data = (gb.REPO / gb.NBT_REL).read_bytes()
    plain, blocks = gb.decode(data)
    gb.regroup(blocks)
    res, prof = run_checks(blocks, plain.get("gv"))
    for n, (ok, info) in res.items():
        rows.append((ok, "nbt:" + n, info))
    # 生成器可复现：重新生成的字节与仓库文件相同
    fresh = gb.build_model()
    fres, fprof = run_checks(fresh)
    rows.append((gb.encode(fresh, gb.meta_for(fresh, fprof)) == data, "nbt:reproducible", "gen 输出 = 仓库 t72.nbt"))
    # Java 常量 = 蓝图
    vals, t72 = java_table()
    meta = plain.get("gv", {})
    rows.append((vals == meta.get("depression"), "java:depression-table", f"GroundGunSpec.T72_DEPRESSION {len(vals)} 项 = 蓝图"))
    ok_spec = bool(t72) and float(t72.group(1)) == meta.get("elevMin") and float(t72.group(2)) == meta.get("elevMax") \
        and int(t72.group(3)) == meta.get("profileStep") and float(t72.group(5)) == meta.get("muzzleBpt")
    rows.append((ok_spec, "java:t72-spec", "俯仰限位 / 表步长 / 初速与蓝图一致"))
    rows.append((meta.get("tel") == [2, 0, 4] and meta.get("forward") == "south", "nbt:meta-frame", "转台在结构 (2,0,4)，车头南"))
    # GV-1 闭环台的车体表（GV-INT）= 蓝图 hull 组（组装后 VS 质量），与 .nbt 同源
    hull_java = gb.REPO / gb.HULL_JAVA_REL
    rows.append((hull_java.is_file() and hull_java.read_text(encoding="utf-8") == gb.hull_java(blocks), "java:t72-hull-table",
                 f"{gb.HULL_JAVA_REL} = 蓝图 hull 组（{meta.get('massHullKg', 0) / 1000:.1f} t）"))
    # 预览图存在
    for n in ("t72_preview.png", "t72_iso.png", "t72_side.png", "t72_front.png", "t72_top.png"):
        rows.append(((gb.REPO / gb.ART_REL / n).is_file(), f"art:{n}", ""))
    fails = [r for r in rows if not r[0]]
    for ok, n, info in rows:
        if a.verbose or not ok:
            print(("PASS " if ok else "FAIL ") + n + ("  " + info if info else ""))
    print(("ALL PASSED" if not fails else f"FAILED {len(fails)}") + f" ({len(rows)} checks)")
    killed = 0
    saved = dict(gb.VS_MASS)
    for name in MUTATIONS:
        mb, must = mutate(name)
        mres, _ = run_checks(mb)
        broke = [m for m in must if m in mres and not mres[m][0]]
        gb.VS_MASS.clear()
        gb.VS_MASS.update(saved)
        print(f"MUTATION {name}: " + ("killed by " + ", ".join(broke) if broke else "SURVIVED"))
        killed += 1 if broke else 0
    print(f"MUTATIONS killed {killed}/{len(MUTATIONS)}")
    return 0 if not fails and killed == len(MUTATIONS) else 1


if __name__ == "__main__":
    sys.exit(main())
