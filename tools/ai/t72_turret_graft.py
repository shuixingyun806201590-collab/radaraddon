#!/usr/bin/env python3
"""GV-12 炮塔移植（离线）：TAOV ai_schematic 在炮塔组装状态下保存的坦克蓝图只剩炮座 + companion（炮身在 CBC 装配体、炮塔壳在 companion 的
bearing 装配体里，不在船上）。从参考蓝图（随包 data/radaraddon/ground_ai/t72_turret_ref.nbt）取出炮塔 —— 炮身 = 炮座 + 2 起沿炮座朝向的一排
CBC 炮块，炮塔壳 = 从 companion 锚点（炮座 + companion FACING）沿强力胶泛洪 —— 按炮座平移补进目标蓝图：只放空格，方块实体数据按目标炮座的
存档坐标改写，补上碰到炮塔的胶盒。与游戏侧 GroundTurretGraft 同一判定（造车时自动补；这个工具用来把玩家改过的蓝图修好再打进 jar）。

用法：python tools/ai/t72_turret_graft.py <玩家蓝图.nbt> [-o 输出.nbt] [--ref 参考.nbt]
"""
from __future__ import annotations

import argparse
import copy
import struct
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from jar_ai_blueprint import read_nbt, write_nbt  # noqa: E402

REPO = Path(__file__).resolve().parents[2]
REF = REPO / "src/main/resources/data/radaraddon/ground_ai/t72_turret_ref.nbt"
MOUNT_ID, COMPANION_ID = "createbigcannons:cannon_mount", "taov_core:cannon_companion"
T_INT, T_LONG, T_DOUBLE, T_STRING, T_COMPOUND = 3, 4, 6, 8, 10
STEP = {"north": (0, 0, -1), "south": (0, 0, 1), "west": (-1, 0, 0), "east": (1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0)}


def unpack(v: int):
    def sg(x, b):
        x &= (1 << b) - 1
        return x - (1 << b) if x >> (b - 1) else x
    return sg(v >> 38, 26), sg(v, 12), sg(v >> 12, 26)


def pack(p) -> int:
    x, y, z = p
    v = ((x & 0x3FFFFFF) << 38) | ((z & 0x3FFFFFF) << 12) | (y & 0xFFF)
    return v - (1 << 64) if v >> 63 else v


GLUE_KEYS = ("minX", "minY", "minZ", "maxX", "maxY", "maxZ")


def dbl(v) -> float:
    """NBT DOUBLE payload (read_nbt keeps it as the raw 8 bytes) → float."""
    return struct.unpack(">d", v)[0] if isinstance(v, (bytes, bytearray)) else float(v)


def glue_entry(box) -> tuple:
    return (T_COMPOUND, {k: (T_DOUBLE, struct.pack(">d", float(v))) for k, v in zip(GLUE_KEYS, box)})


def add(a, b):
    return tuple(a[i] + b[i] for i in range(3))


def sub(a, b):
    return tuple(a[i] - b[i] for i in range(3))


class Schem:
    """The raw (typed) schematicsContent of one blueprint."""

    def __init__(self, root: dict):
        self.root = root
        self.c = root["schematicsContent"][1]
        self.pal = self.c["offset_palette"][1]
        self.data = self.c["block_data"][1]
        self.be = self.c["saved_be_tags"][1]
        self.glue_tag = self.c["super_glue"][1]
        self.cells = {}   # pos -> (block_data key, palette compound)
        for k, (t, v) in self.data.items():
            if t != T_COMPOUND:
                continue
            p = unpack(v["pos"][1])
            self.cells[p] = (k, self.pal[str(v["paletteId"][1])][1])

    def name(self, p):
        return self.cells[p][1]["Name"][1]

    def props(self, p):
        pr = self.cells[p][1].get("Properties")
        return {} if pr is None else {k: v[1] for k, v in pr[1].items()}

    def find(self, block_id):
        return [p for p in self.cells if self.name(p) == block_id]

    def glue(self):
        out = []
        for i in range(self.glue_tag["count"][1]):
            e = self.glue_tag["element_%d" % i][1]
            out.append(tuple(dbl(e[k][1]) for k in GLUE_KEYS))
        return out

    def be_tag(self, p):
        k = self.cells[p][0]
        extra = self.data[k][1].get("extraDataId", (T_INT, -1))[1]
        e = self.be.get("element_%d" % extra)
        return None if extra < 0 or e is None else e[1]


def glued(boxes, a, b):
    ca, cb = [x + 0.5 for x in a], [x + 0.5 for x in b]
    return any(all(bx[i] <= ca[i] <= bx[i + 3] and bx[i] <= cb[i] <= bx[i + 3] for i in range(3)) for bx in boxes)


def turret(s: Schem):
    """
    (mount, companion, gun set, shell set, glue boxes touching them) of a blueprint; None when it has no single mount with the companion
    right beside it (the T-72 layout GroundTankBuild / GroundTurretGraft handle).
    """
    mounts, comps = s.find(MOUNT_ID), s.find(COMPANION_ID)
    if len(mounts) != 1 or len(comps) != 1:
        return None
    mount, comp = mounts[0], comps[0]
    if sum(abs(c) for c in sub(comp, mount)) != 1:
        return None   # not a T-72-style turret (companion beside the mount); e.g. default-xgetl: mount and companion 66 blocks apart
    mf = s.props(mount).get("facing", "south")
    ax = [i for i in range(3) if STEP[mf][i] != 0][0]
    two = (mount[0], mount[1] + 2, mount[2])
    gun = {p for p in s.cells if s.name(p).startswith("createbigcannons:") and p != mount and all(p[i] == two[i] for i in range(3) if i != ax)}
    boxes = s.glue()
    anchor = add(mount, STEP[s.props(comp).get("facing", "up")])
    shell = set()
    if anchor in s.cells:
        shell, todo = {anchor}, [anchor]
        while todo:
            q = todo.pop()
            for d in STEP.values():
                r = add(q, d)
                if r in shell or r not in s.cells or r in gun or r in (mount, comp) or not glued(boxes, q, r):
                    continue
                shell.add(r)
                todo.append(r)
    blocks = gun | shell
    touch = [bx for bx in boxes if any(all(bx[i] <= p[i] + 0.5 <= bx[i + 3] for i in range(3)) for p in blocks)]
    return mount, comp, gun, shell, touch


def graft(target_root: dict, ref_root: dict):
    """Returns (new root, report). Raises ValueError when the target cannot take the reference turret."""
    out = copy.deepcopy(target_root)
    tgt, ref = Schem(out), Schem(ref_root)
    rt, tt = turret(ref), turret(tgt)
    if rt is None or not rt[2]:
        raise ValueError("参考蓝图里没有炮座 + companion + 炮")
    if tt is None:
        raise ValueError("目标蓝图没有唯一的炮座 + companion")
    rmount, rcomp, rgun, rshell, rglue = rt
    tmount, tcomp = tt[0], tt[1]
    if tt[2] or add(tmount, (0, 2, 0)) in tgt.cells:
        return out, "目标蓝图炮座 + 2 已有方块（炮在）：不用移植"
    if ref.props(rmount).get("facing") != tgt.props(tmount).get("facing"):
        raise ValueError(f"炮座朝向不同：目标 {tgt.props(tmount).get('facing')}，参考 {ref.props(rmount).get('facing')}")
    if sub(rcomp, rmount) != sub(tcomp, tmount):
        raise ValueError(f"companion 相对炮座的位置不同：目标 {sub(tcomp, tmount)}，参考 {sub(rcomp, rmount)}")
    off = sub(tmount, rmount)
    # target mount's saved coordinates: the frame of the target's saved_be_tags
    mtag = tgt.be_tag(tmount)
    base = None if mtag is None else (mtag["x"][1] - tmount[0], mtag["y"][1] - tmount[1], mtag["z"][1] - tmount[2])
    # TAOV reads block_data keys 0 .. size-1, saved_be_tags / super_glue element_0 .. count-1 (SchematicSerializeUtil, SerializeUtils.ofList)
    keys = [int(k) for k in tgt.data if k.isdigit()]
    next_key = max(keys + [tgt.data["size"][1] - 1], default=-1) + 1
    next_be = tgt.be["count"][1]
    pal_size = tgt.pal["size"][1]
    placed = kept = 0
    for p in sorted(rgun | rshell):
        q = add(p, off)
        if q in tgt.cells:
            kept += 1
            continue
        st = ref.cells[p][1]
        pid = None
        for k, (t, v) in tgt.pal.items():
            if k != "size" and t == T_COMPOUND and v == st:
                pid = int(k)
                break
        if pid is None:
            pid = pal_size
            tgt.pal[str(pid)] = (T_COMPOUND, copy.deepcopy(st))
            pal_size += 1
        entry = {"pos": (T_LONG, pack(q)), "paletteId": (T_INT, pid), "extraDataId": (T_INT, -1)}
        rtag = ref.be_tag(p)
        if rtag is not None and base is not None:
            t2 = copy.deepcopy(rtag)
            t2["x"], t2["y"], t2["z"] = (T_INT, base[0] + q[0]), (T_INT, base[1] + q[1]), (T_INT, base[2] + q[2])
            tgt.be["element_%d" % next_be] = (T_COMPOUND, t2)
            entry["extraDataId"] = (T_INT, next_be)
            next_be += 1
        tgt.data[str(next_key)] = (T_COMPOUND, entry)
        next_key += 1
        tgt.cells[q] = (str(next_key - 1), st)
        placed += 1
    tgt.pal["size"] = (T_INT, pal_size)
    tgt.data["size"] = (T_INT, next_key)
    tgt.be["count"] = (tgt.be["count"][0], next_be)
    n = tgt.glue_tag["count"][1]
    for bx in rglue:
        tgt.glue_tag["element_%d" % n] = glue_entry([bx[i] + off[i % 3] for i in range(6)])
        n += 1
    tgt.glue_tag["count"] = (tgt.glue_tag["count"][0], n)
    # repairAt places only layers yBound.first <= y < yBound.second (AISchematic: ship AABB, max exclusive, grown by 1): cover the turret
    yb = tgt.c["y_bound"][1]
    ys = [p[1] for p in tgt.cells]
    lo, hi = min(yb["first"][1]["value"][1], min(ys) - 1), max(yb["second"][1]["value"][1], max(ys) + 2)
    yb["first"][1]["value"] = (T_INT, lo)
    yb["second"][1]["value"] = (T_INT, hi)
    return out, f"移植 {placed} 块（炮 {len(rgun)}、炮塔壳 {len(rshell)}；{kept} 格目标已有方块，未覆盖），胶盒 {len(rglue)}"


def strip_turret(root: dict):
    """The blueprint as TAOV saves it with the turret assembled (test helper): gun, shell and their glue removed."""
    out = copy.deepcopy(root)
    s = Schem(out)
    mount, comp, gun, shell, touch = turret(s)
    for p in gun | shell:
        del s.data[s.cells[p][0]]
    keep = [bx for bx in s.glue() if bx not in touch]
    for k in [k for k in s.glue_tag if k.startswith("element_")]:
        del s.glue_tag[k]
    for i, bx in enumerate(keep):
        s.glue_tag["element_%d" % i] = glue_entry(bx)
    s.glue_tag["count"] = (T_LONG, len(keep))
    return out


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("target")
    ap.add_argument("-o", "--out")
    ap.add_argument("--ref", default=str(REF))
    a = ap.parse_args(argv)
    name, root = read_nbt(Path(a.target).read_bytes())
    _, ref = read_nbt(Path(a.ref).read_bytes())
    try:
        new, report = graft(root, ref)
    except ValueError as e:
        print("没移植：" + str(e))
        return 1
    Path(a.out or a.target).write_bytes(write_nbt(name, new[1] if isinstance(new, tuple) else new))
    print(report)
    return 0


if __name__ == "__main__":
    sys.exit(main())
