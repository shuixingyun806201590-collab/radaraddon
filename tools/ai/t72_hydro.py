#!/usr/bin/env python3
"""GV-16d：随包 T-72 TAOV 蓝图（ai_schematics/default-T72.nbt）的重型履带液气悬挂出厂升程（负重轮相对履带格往下 N px，车体抬高 N/16 m）。

履带格每 tick 按"顶面红石 × 行程比例 TrackHydroGain"重算升高目标（`TrackHydro.target`）：比例为正时没信号就回 0，
所以出厂常态升高要用**反向**比例 g < 0（没信号 = 升着 |g| × 最大升程）。重型最大 8 px（`TrackPose.hydroMax`），
比例一档 0.25 → 可选 2 / 4 / 6 / 8 px。写 TrackHydroGain = −px/8、TrackHydroTarget = TrackHydroNow = px/16（刷出来就在位）。

用法（仓库根目录）：
  python tools/ai/t72_hydro.py set --px 6    改写 default-T72.nbt（gzip mtime=0，可复现）
  python tools/ai/t72_hydro.py check --px 6  只检查（test_ground_blueprint 用同一函数）
"""
from __future__ import annotations

import argparse
import struct
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import jar_ai_blueprint as jb  # noqa: E402

REPO = Path(__file__).resolve().parents[2]
T72 = REPO / "src/main/resources/data/radaraddon/ai_schematics/default-T72.nbt"
TRACK_ID = "radaraddon:track_heavy"
HEAVY_MAX_PX = 8
GAIN_STEP = 0.25


def _d(v):
    return (6, struct.pack(">d", float(v)))


def _val(t):
    if t is None:
        return None
    k, v = t
    return struct.unpack(">d", v)[0] if k == 6 and isinstance(v, bytes) else v


def wanted(px):
    gain = -px / HEAVY_MAX_PX
    if px < 0 or px > HEAVY_MAX_PX or abs(gain / GAIN_STEP - round(gain / GAIN_STEP)) > 1e-9:
        raise ValueError(f"重型履带升程只能是 0..{HEAVY_MAX_PX} px、按 {GAIN_STEP * HEAVY_MAX_PX:g} px 一档：{px}")
    return gain, px / 16.0


def _tracks(root):
    c = root["schematicsContent"][1]
    pal, bd, be = c["offset_palette"][1], c["block_data"][1], c["saved_be_tags"][1]
    out = []
    for _, (t, v) in bd.items():
        if t != 10 or pal[str(v["paletteId"][1])][1]["Name"][1] != TRACK_ID:
            continue
        out.append(be.get("element_%d" % v["extraDataId"][1], (10, None))[1])
    return out


def check(px, path=T72):
    """(ok, info)：每块重型履带的方块实体都是 gain = −px/8、target = now = px/16。"""
    gain, h = wanted(px)
    _, root = jb.read_nbt(path.read_bytes())
    tags = _tracks(root)
    bad = [i for i, t in enumerate(tags) if t is None
           or abs((_val(t.get("TrackHydroGain")) or 0.0) - gain) > 1e-9
           or abs((_val(t.get("TrackHydroTarget")) or 0.0) - h) > 1e-9
           or abs((_val(t.get("TrackHydroNow")) or 0.0) - h) > 1e-9]
    return (len(tags) > 0 and not bad,
            f"{len(tags)} 块重型履带出厂液气升程 {px} px（行程比例 {gain:+.2f} 反向：没红石 = 升着；目标 / 当前 {h:.4f} m）"
            + (f"；不符 {len(bad)} 块" if bad else ""))


def set_px(px, path=T72):
    gain, h = wanted(px)
    name, root = jb.read_nbt(path.read_bytes())
    tags = _tracks(root)
    if not tags or any(t is None for t in tags):
        raise RuntimeError("default-T72.nbt 里有重型履带没有方块实体数据")
    for t in tags:
        t["TrackHydroGain"] = _d(gain)
        t["TrackHydroTarget"] = _d(h)
        t["TrackHydroNow"] = _d(h)
    path.write_bytes(jb.write_nbt(name, root))
    return len(tags)


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("cmd", choices=["set", "check"])
    ap.add_argument("--px", type=int, default=6)
    a = ap.parse_args(argv)
    if a.cmd == "set":
        n = set_px(a.px)
        print(f"wrote {T72.relative_to(REPO)}: {n} track_heavy blocks, hydro {a.px} px")
    ok, info = check(a.px)
    print(("PASS " if ok else "FAIL ") + info)
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
