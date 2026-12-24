#!/usr/bin/env python3
"""GV-3 L9 蓝图校验：仓库里的 t72.nbt 过全部离线检查，与生成器逐字节一致，与 Java 常量一致；变异必须被抓到。

检查项见 tools/ai/ground_blueprint.py check()：两侧履带对称连续朝前、侧别与端格标志、核心朝前、转台 / 炮座 / 耳轴、
CBC 炮身连接与装药规则（初速 / 应力 / 散布 / 卡膛）、Create 组装泛洪只吃炮塔 + 炮、组装前后重心在两履带之间且偏低、质量、
尺寸（BlueprintIO 内置蓝图上限）、低矮炮塔、楔形前装甲、炮塔 360° × 俯仰 −6…+14° 炮身不碰车体（俯角表）、出膛点与首 tick
弹道段在车体外、炮口高度与伸出。

GV-8（炮塔装不上）：VS 建船逐格搬方块时 CBC onRemoveCannon 清掉还在世界里的邻块 Connections（替身复现：7 对全断、CBC 从耳轴组炮
invalidCannon、炮管留在车体上）；GroundTankBuild 建船后按蓝图在船坞重写 BE 数据（源码顺序静态校验 + 替身按源码顺序重放）；
GroundTurretWhy 把 OrdinanceTelBlockEntity.assemble() 的四条静默返回分清（javac 跑单元表）。源码变异必须被抓到。

GV-12（TAOV 蓝图保存块在炮塔组装着时存档 → 蓝图只剩炮座 + companion）：参考炮塔（ground_ai/t72_turret_ref.nbt）拆下再补回逐格一致、
胶盒 / 方块实体 / block_data size / 列表 count / y_bound 正确、补第二次不动；Java 移植只放空格、在 bringUp 之前、读同一份参考。

Run: python tools/ai/test_ground_blueprint.py [--verbose]
"""
from __future__ import annotations

import argparse
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import ground_blueprint as gb  # noqa: E402
import ifv_blueprint as ifv  # noqa: E402

JAVA_SPEC = gb.REPO / "src/main/java/com/yourname/radaraddon/ai/ground/gun/GroundGunSpec.java"
BODY = gb.REPO / "src/main/java/com/yourname/radaraddon/ai/ground/body"
BUILD_JAVA = BODY / "GroundTankBuild.java"
WHY_JAVA = BODY / "GroundTurretWhy.java"
SPAWNER_JAVA = BODY / "GroundTankSpawner.java"
TAOV_SPAWN_JAVA = BODY / "GroundTaovSpawn.java"
TURRET_JAVA = BODY / "GroundTaovTurret.java"
TAOV_T72 = gb.REPO / "src/main/resources/data/radaraddon/ai_schematics/default-T72.nbt"
GRAFT_JAVA = BODY / "GroundTurretGraft.java"
TURRET_REF = gb.REPO / "src/main/resources/data/radaraddon/ground_ai/t72_turret_ref.nbt"


def build_path_rows(blocks, build_src, spawner_src):
    """GV-9：蓝图与建造路径一致。蓝图里没有 ordinance_tel 时，旧路径（建船 → 在 bp.tel 找 OrdinanceTelBlockEntity 组装）必然
    tel-missing（用户 10-30 22:55 实机：at telYard CannonMountBlockEntity）；所以 t72 必须走 TAOV 路径：TAOV 生成船体 → 在船里找
    CBC 炮座（ICannonAccess、不是 tel）→ taov$assemble → 炮在才算成。"""
    has_tel = any(b.name == gb.TEL_ID for b in blocks)
    at_tel = next((b for b in blocks if b.key() == gb.TEL), None)
    legacy_fails = not has_tel and at_tel is not None and at_tel.name == gb.MOUNT_ID
    rows = [(legacy_fails, "build:legacy-tel-missing-repro",
             f"蓝图 bp.tel 处是 {at_tel.name if at_tel else '无'}、ordinance_tel {'有' if has_tel else '无'} → 旧路径必然 tel-missing")]
    # GV-16: the spawner picks the TAOV key per blueprint (GroundTaovSpawn.keyFor) and takes the TAOV path when TAOV knows it
    taov_src = TAOV_SPAWN_JAVA.read_text(encoding="utf-8")
    keys = all(k in taov_src for k in ('case "t72" -> T72;', 'case "ifv" -> IFV;', 'case "ifv_wheeled" -> IFV_WHEELED;',
                                       'IFV = "default:IFV", IFV_WHEELED = "default:IFVW"'))
    routed = keys and all(k in spawner_src for k in ("String key = GroundTaovSpawn.keyFor(blueprint);",
                                                     "b.taovKey = key != null && GroundTaovSpawn.available(key) ? key : null;",
                                                     "b.taov = b.taovKey != null;"))
    m = re.search(r"private void taovTick\(\) \{(.*?)\n\t\}\n", build_src, re.S)
    body = m.group(1) if m else ""
    fm = re.search(r"static BlockPos findMount\(ServerLevel yard, Object ship\) \{(.*?)\n\t\}\n", build_src, re.S)
    finds = bool(fm) and "instanceof ICannonAccess && !(be instanceof OrdinanceTelBlockEntity)" in fm.group(1)
    flow = all(k in body for k in ("GroundTaovSpawn.spawn(", "turn();", "findMount(", "GroundTaovTurret.bringUp(yard, ship, telYard, shipId)"))
    dispatch = "if (taov) { taovTick();" in " ".join(build_src.split())
    rows.append((has_tel or (routed and finds and flow and dispatch), "build:t72-takes-taov-path",
                 "无 tel 的蓝图：GroundTankSpawner 把 t72 交给 TAOV 路径；taovTick 生成 → 转向 → 找 CBC 炮座 → GroundTaovTurret 组装"))
    # GV-16: the IFVs spawn from their own TAOV schematic, at their centre-of-mass height, and finish on the heavy RCWS (no CBC mount)
    rcws = re.search(r"if \(step == 2 && bp\.rcws\(\)\) \{(.*?)\n\t\t\}\n", body, re.S)
    rb = rcws.group(1) if rcws else ""
    lift = re.search(r"static double taovLift\(GroundBlueprint bp\) \{(.*?)\n\t\}\n", build_src, re.S)
    rows.append((routed and "taovKey == null ? GroundTaovSpawn.T72 : taovKey" in body and "taovLift(bp)" in body
                 and "GroundRcwsGun.find(level, shipId)" in rb and "finish(true" in rb and "findMount(" not in rb
                 and bool(lift) and "bp.comHeight + TAOV_DROP" in lift.group(1) and body.index("step == 2 && bp.rcws()") < body.index("findMount(yard(), ship)"),
                 "build:ifv-takes-taov-path",
                 "GV-16：ifv / ifv_wheeled 用自己的 TAOV 蓝图（keyFor），刷点 = 质心高 + 落差，第 2 步找重型武器站就完成（不找 CBC 炮座）"))
    rows.append(('telYard = "n1000".equals(bp.name) ? GiantTurret.primary(yard(), ship) : findMount(yard(), ship)' in body
                 and 'GiantTurret.assemble(yard, ship, telYard, shipId)' in body,
                 "build:n1000-linked", "N1000 selects its linked mount, other tanks retain the original lookup"))
    # GV-16: a TAOV build ends by clearing the reused ship id's debit and noting the bar span (else a hit is a fraction of 100 t)
    fin = re.search(r"private void finish\(boolean success, String why\) \{(.*?)\n\t\}\n", build_src, re.S)
    fb = fin.group(1) if fin else ""
    rows.append(("AiCombatMass.clear(shipId);" in fb and "AiCombatMass.noteHpSpan(shipId, m * (1.0 - GroundTacCrew.MASS_DEADLINE))" in fb
                 and fb.index("AiCombatMass.clear(shipId);") < fb.index("AiCombatMass.noteHpSpan("), "build:taov-hp-span",
                 "GV-16：TAOV 建成清掉本船号旧扣账、按满血质量报血条总量（11-03 日志：一发扣 30 t）"))
    return rows


def turret_rows(turret_src):
    """GV-9 GroundTaovTurret.bringUp 的顺序（TAOV 源码 0.7.21 读出来的行为）：炮座 taov$assemble（吞异常）→ 炮在才往下 → 炮座左手边
    （ControlCraft leftDirection）那个 cannon_companion 同一调用里 assemble → 两个装配体都离开 VS 质量之后再把 ai_manager 的 initialMass
    设成现在的质量（TAOV 低于 0.75 × initialMass 判"没质量"、6 s 后回收）。"""
    m = re.search(r"public static String bringUp\(.*?\) \{(.*?)\n\t\}\n", turret_src, re.S)
    body = m.group(1) if m else ""
    keys = ["double before = inertiaMass(ship);", "acc.taov$assemble();", "GroundTurretProbe.mountGun(acc) == null",
            "companion(yard, ship, mount)", "double after = inertiaMass(ship);", "rebaseline(yard, ship, after)"]
    at = [body.find(k) for k in keys]
    order = all(i >= 0 for i in at) and at == sorted(at)
    cm = re.search(r"static String companion\(.*?\) \{(.*?)\n\t\}\n", turret_src, re.S)
    cb = cm.group(1) if cm else ""
    side = 'getMethod("leftDirection")' in cb and "p.relative(d).equals(mount)" in cb and 'getMethod("assemble")' in cb
    rm = re.search(r"static String rebaseline\(.*?\) \{(.*?)\n\t\}\n", turret_src, re.S)
    rb = rm.group(1) if rm else ""
    field = 'getDeclaredField("initialMass")' in rb and "f.setDouble(be, mass)" in rb and "!(mass > 1.0)" in rb
    im = re.search(r"static double inertiaMass\(.*?\) \{(.*?)\n\t\}\n", turret_src, re.S)
    live = bool(im) and "instanceof ServerShip s" in im.group(1) and "s.getInertiaData().getMass()" in im.group(1) \
        and "VsPhysics.mass(" not in body
    return [(live, "taov:mass-read-like-taov",
             "质量按 TAOV ai_manager 的读法（ServerShip.getInertiaData().getMass()）；不用 VsPhysics.mass（VS 2.3 恒回 100000，10-31 实机把满血质量设成 100 t → 2 s 后 no mass）"),
            (order, "taov:bringup-order", "炮座 assemble → 炮在 → companion → 量质量 → 重设 TAOV 满血质量"),
            (side, "taov:companion-follows-left-mount", "companion = leftDirection() 指向炮座的那个（TAOV tickServerController 同一格）"),
            (field, "taov:rebaseline-initial-mass", "ai_manager.initialMass ← 组装后的 VS 质量")]


def graft_rows(graft_src, build_src):
    """GV-12：离线移植（t72_turret_graft.py）往返 + 游戏侧 GroundTurretGraft 的源码约束。"""
    import t72_turret_graft as tg
    from jar_ai_blueprint import read_nbt, write_nbt
    rows = []
    if not TURRET_REF.is_file():
        return [(False, "graft:ref-present", str(TURRET_REF))]
    name, ref = read_nbt(TURRET_REF.read_bytes())
    rs = tg.Schem(ref)
    t = tg.turret(rs)
    ok = t is not None and len(t[2]) >= 6 and len(t[3]) >= 10 and len(t[4]) >= 1
    rows.append((ok, "graft:ref-has-turret", f"参考：炮 {len(t[2]) if t else 0} 节、炮塔壳 {len(t[3]) if t else 0} 块、胶盒 {len(t[4]) if t else 0}"))
    if not ok:
        return rows
    # the blueprint TAOV writes with the turret assembled: gun, shell and their glue gone; y_bound shrunk to the hull (worst case)
    stripped = read_nbt(write_nbt(name, tg.strip_turret(ref)))[1]
    yb = stripped["schematicsContent"][1]["y_bound"][1]
    hull_top = max(p[1] for p in tg.Schem(stripped).cells)
    yb["second"][1]["value"] = (3, hull_top + 1)
    st = tg.turret(tg.Schem(stripped))
    rows.append((st is not None and not st[2] and not tg.Schem(stripped).glue(), "graft:strip-like-taov-save", "拆下后：有炮座 + companion、无炮、无胶"))
    new, rep = tg.graft(stripped, ref)
    back = read_nbt(write_nbt(name, new))[1]
    bs = tg.Schem(back)
    same = set(bs.cells) == set(rs.cells) and all(bs.name(p) == rs.name(p) and bs.props(p) == rs.props(p) for p in rs.cells)
    rows.append((same, "graft:roundtrip-blocks", rep))
    rows.append((sorted(bs.glue()) == sorted(rs.glue()), "graft:roundtrip-glue", f"胶盒 {len(bs.glue())} = 参考 {len(rs.glue())}"))
    bad = sum(1 for p in t[2] | t[3] if (rs.be_tag(p) is None) != (bs.be_tag(p) is None) or (rs.be_tag(p) is not None and rs.be_tag(p) != bs.be_tag(p)))
    rows.append((bad == 0, "graft:roundtrip-block-entities", f"炮 / 炮塔壳方块实体数据不同 {bad} 处（坐标按目标炮座改写）"))
    c = back["schematicsContent"][1]
    keys = [int(k) for k in c["block_data"][1] if k.isdigit()]
    be_n = sum(1 for k in c["saved_be_tags"][1] if k.startswith("element_"))
    gl_n = sum(1 for k in c["super_glue"][1] if k.startswith("element_"))
    sizes = c["block_data"][1]["size"][1] == max(keys) + 1 and c["saved_be_tags"][1]["count"][1] == be_n and c["super_glue"][1]["count"][1] == gl_n
    rows.append((sizes, "graft:taov-list-sizes", "block_data size = 最大键 + 1；saved_be_tags / super_glue count = 元素数（TAOV 只读 0..size-1）"))
    top = max(p[1] for p in bs.cells)
    ybb = c["y_bound"][1]
    rows.append((ybb["second"][1]["value"][1] >= top + 2, "graft:y-bound-covers-turret",
                 f"y_bound 上界 {ybb['second'][1]['value'][1]} ≥ 炮塔顶 {top} + 2（repairAt 只放 y_bound 内的层）"))
    again = tg.graft(back, ref)[1]
    rows.append(("不用移植" in again, "graft:idempotent", again))
    # the game side: same reference file, only into air, before bringUp, only when no gun and not assembled
    rows.append(('"ground_ai/t72_turret_ref.nbt"' in graft_src, "graft:java-reads-protected-ref", "GroundTurretGraft.REF = 随包参考（不随 sync 变）"))
    rows.append(("if (!yard.getBlockState(p).isAir()) {" in graft_src, "graft:java-only-into-air", "不覆盖玩家改过的方块"))
    i_g, i_b = build_src.find("GroundTurretGraft.graft(yard, telYard)"), build_src.find("GroundTaovTurret.bringUp(yard, ship, telYard, shipId)")
    gate = ('if ("t72".equals(bp.name) && !grafted && !GroundTurretGraft.gunPresent(yard, telYard) '
            '&& !GroundTaovTurret.isAssembled(yard, telYard)) {' in " ".join(build_src.split()))
    rows.append((0 <= i_g < i_b and gate, "graft:java-before-bringup", "造车：炮座 + 2 无炮且未组装 → 移植一次 → 下一拍 bringUp"))
    return rows


def taov_schematic_rows():
    """GV-9：随包的用户 TAOV 蓝图（default-T72.nbt）满足 TAOV / CBC 组装条件：炮座 + 2 是 CBC 炮块、炮身沿炮座朝向（CBC 不同轴静默不装）；
    companion 的 leftDirection（ControlCraft：FACING / AXIS_ALONG_FIRST / FLIPPED）指向炮座；锚点（炮座朝 companion FACING 一格）有方块且在胶盒里。
    再给出炮塔 + 炮的块数占比（数据：TAOV 质量线 0.75，组装前取的 initialMass 会被它们越过）。"""
    import struct
    from jar_ai_blueprint import read_nbt
    rows = []
    if not TAOV_T72.is_file():
        return [(False, "taov:schematic-present", str(TAOV_T72))]
    _, root = read_nbt(TAOV_T72.read_bytes())
    plain = {k: gb._plain(t, v) for k, (t, v) in root.items()}
    c = plain["schematicsContent"]
    pal = c["offset_palette"]

    def unpack(v):
        def sg(x, b):
            x &= (1 << b) - 1
            return x - (1 << b) if x >> (b - 1) else x
        return sg(v >> 38, 26), sg(v, 12), sg(v >> 12, 26)

    cells = {}
    for b in c["block_data"].values():
        if isinstance(b, dict):
            st = pal[str(b["paletteId"])]
            cells[unpack(b["pos"])] = (st["Name"], st.get("Properties", {}))
    glue = []
    g = c.get("super_glue", {})
    for i in range(g.get("count", 0)):
        e = {k: struct.unpack(">d", v)[0] for k, v in g["element_%d" % i].items()}
        glue.append((e["minX"], e["minY"], e["minZ"], e["maxX"], e["maxY"], e["maxZ"]))

    def glued(a, b2):
        ca, cb2 = [x + 0.5 for x in a], [x + 0.5 for x in b2]
        return any(all(bx[i] <= ca[i] <= bx[i + 3] and bx[i] <= cb2[i] <= bx[i + 3] for i in range(3)) for bx in glue)

    step = {"north": (0, 0, -1), "south": (0, 0, 1), "west": (-1, 0, 0), "east": (1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0)}
    mounts = [p for p, (n, _) in cells.items() if n == gb.MOUNT_ID]
    comps = [(p, pr) for p, (n, pr) in cells.items() if n == gb.COMPANION_ID]
    rows.append((len(mounts) == 1 and len(comps) == 1, "taov:one-mount-one-companion", f"炮座 {len(mounts)}、companion {len(comps)}"))
    # GV-16d (user 11-03 "把坦克的履带的负重轮向下移6px"): factory hydropneumatic lift of every heavy track, inverted gain (no redstone = up)
    import t72_hydro
    ok, info = t72_hydro.check(6, TAOV_T72)
    rows.append((ok, "taov:t72-hydro-6px", info))
    if len(mounts) != 1 or len(comps) != 1:
        return rows
    mount, (cp, cpr) = mounts[0], comps[0]
    facing = cpr.get("facing", "south")
    align = cpr.get("axis_along_first", "false") == "true"
    flipped = cpr.get("flipped", "false") == "true"
    d0 = {"south": "west" if align else "up", "north": "west" if align else "up", "east": "up" if align else "south",
          "west": "up" if align else "north", "up": "west" if align else "north", "down": "west" if align else "north"}[facing]
    opp = {"north": "south", "south": "north", "west": "east", "east": "west", "up": "down", "down": "up"}
    left = opp[d0] if flipped else d0
    rows.append((tuple(cp[i] + step[left][i] for i in range(3)) == mount, "taov:companion-left-is-mount",
                 f"companion {cp} FACING {facing} 对齐第一轴 {align} 翻转 {flipped} → 左 {left} → {mount}"))
    two = (mount[0], mount[1] + 2, mount[2])
    mfacing = cells[mount][1].get("facing", "south")
    ax = [i for i in range(3) if step[mfacing][i] != 0][0]
    gun = sorted(p for p, (n, _) in cells.items() if n in (gb.BREECH_ID, gb.CHAMBER_ID, gb.BARREL_ID) and all(p[i] == two[i] for i in range(3) if i != ax))
    run = [p[ax] for p in gun]
    straight = bool(gun) and two in gun and run == list(range(run[0], run[0] + len(run)))
    rows.append((straight, "taov:gun-at-mount+2-along-facing", f"炮座 {mount} 朝 {mfacing}：+2 {two} 起 {len(gun)} 节炮身沿同轴"))
    anchor = tuple(mount[i] + step[facing][i] for i in range(3))
    an = cells.get(anchor)
    nbr = [tuple(anchor[i] + dd[i] for i in range(3)) for dd in step.values()]
    rows.append((an is not None and any(q in cells and glued(anchor, q) for q in nbr), "taov:companion-anchor-glued",
                 f"锚点 {anchor} = {an[0] if an else '空'}，和邻块有胶"))
    # companion 的 BearingContraption 泛洪（炮已被 CBC 拿走：跳过炮身；不进炮座 / companion 本身）
    seen, todo = {anchor}, [anchor]
    gunset = set(gun)
    while todo:
        q = todo.pop()
        for dd in step.values():
            r = tuple(q[i] + dd[i] for i in range(3))
            if r in seen or r not in cells or r in gunset or r in (mount, cp) or not glued(q, r):
                continue
            seen.add(r)
            todo.append(r)
    share = (len(seen) + len(gun)) / len(cells)
    rows.append((True, "taov:mass-share-data",
                 f"炮塔 {len(seen)} + 炮 {len(gun)} / 全车 {len(cells)} 块 = {share:.0%}（TAOV 质量线 0.75：组装后剩 {1 - share:.0%}）"))
    return rows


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
        b = [x for x in b if not (x.name == gb.BARREL_ID and x.f == 5)]
        for x in b:
            if x.name == gb.BARREL_ID and x.f == 4:
                x.nbt = {"Connections": ["north"], "Welds": []}
        return b, ["gun-cbc-rules", "gun-layout"]
    if name == "hull-block-in-turret":
        b.append(gb.Block(0, 1, 2, gb.HULL_ID))   # 车体甲板上一块，在炮管正下方紧贴炮塔前颊
        return b, ["depression-profile"]
    if name == "gun-one-low":   # 用户 10-30 实机：炮比炮座组炮层低一层（炮座上 1 格就是炮身）
        for x in b:
            if x.key() == (0, 1, 0):
                x.name, x.group, x.nbt, x.props = gb.CHAMBER_ID, "gun", {"Connections": [], "Welds": []}, {"facing": "south"}
        return b, ["mount-assembles-trunnion"]
    if name == "companion-off-mount":   # companion 不贴炮座（斜对角）
        for x in b:
            if x.key() == (-1, 0, 0):
                x.name, x.props = gb.HULL_ID, {}
            elif x.key() == (-1, 0, 1):
                x.name, x.props = gb.COMPANION_ID, {"facing": "up", "axis_along_first": "true", "flipped": "false"}
        return b, ["companion-beside-mount"]
    raise ValueError(name)


def build_restamps(src):
    """GroundTankBuild 源码：place() 里 createShipWithBlocks 之后、进 step 1（转向 / 补胶 / 组装）之前调 restampData()，
    且 restampData 把蓝图数据并进船坞 BE 再 load。"""
    m = re.search(r"private void place\(\) \{(.*?)\n\t\}\n", src, re.S)
    body = m.group(1) if m else ""
    i_ship, i_re, i_step = body.find("createShipWithBlocks"), body.find("restampData();"), body.rfind("step = 1;")
    r = re.search(r"private void restampData\(\) \{(.*?)\n\t\}\n", src, re.S)
    rb = r.group(1) if r else ""
    return 0 <= i_ship < i_re < i_step and "ExistingBlockEntities.get(yard, p)" in rb and "tag.merge(data);" in rb and "be.load(tag);" in rb


def relocate_rows(blocks, src):
    """(ok, name, info)：VS 搬运替身复现 + 按 GroundTankBuild 源码顺序重放。"""
    rows = []
    moved = gb.vs_relocate(blocks)
    ok_c, n_c = gb.cbc_cannon(moved)
    cap = gb.create_capture(moved)
    want = {b.key() for b in blocks if b.group == "turret"}
    rows.append((gb.broken_links(moved) >= 1 and not ok_c, "vs-relocate-repro",
                 f"不重写时：断 {gb.broken_links(moved)}/7 对、CBC 组炮 {'成' if ok_c else 'invalidCannon'}（{n_c} 格）、"
                 f"Create 吃 {len(cap)}/{len(want)} 格（少 {sorted(want - cap)}）"))
    stamp = build_restamps(src)
    rows.append((stamp, "java:restamp-after-ship", "GroundTankBuild.place：createShipWithBlocks → restampData（并蓝图数据、load）→ step 1"))
    final = gb.restamp(moved, blocks) if stamp else moved
    ok_f, n_f = gb.cbc_cannon(final)
    cap_f = gb.create_capture(final)
    rows.append((gb.broken_links(final) == 0 and ok_f and n_f == 8 and cap_f == want, "vs-relocate-restamped",
                 f"按源码顺序：断 {gb.broken_links(final)} 对、CBC 组炮 {'成' if ok_f else '失败'} {n_f} 格、Create 吃 {len(cap_f)}/{len(want)}"))
    return rows


WHY_CASES = [
    # telFound, live, bearing, running, movedAlive, exception, anchorAir, guard, dryOk -> code
    ((False, True, True, False, False, "", False, False, True), "tel-missing"),
    ((True, False, True, False, False, "", False, False, True), "not-live-level"),
    ((True, True, False, False, False, "", False, False, True), "not-bearing"),
    ((True, True, True, True, False, "", False, False, True), "assembled-then-lost"),
    ((True, True, True, False, False, "create.gui.assembly.exception.chunkNotLoaded[1, 2, 3] @1, 2, 3", False, True, False), "create-exception"),
    ((True, True, True, False, False, "", True, True, False), "anchor-empty"),
    ((True, True, True, False, False, "", False, True, False), "campaign-guard"),
    ((True, True, True, False, False, "", False, False, False), "create-empty"),
    ((True, True, True, False, False, "", False, False, True), "nest-prep"),
]


def why_rows(why_src):
    """GroundTurretWhy 单元表：javac 编纯类 + 临时 main，逐例比对返回码。"""
    javac = shutil.which("javac")
    if not javac:
        return [(False, "java:turret-why", "no javac")]
    java = str(Path(javac).with_name("java"))
    cases = "\n".join(
        "        r(" + ", ".join(("true" if v else "false") if isinstance(v, bool) else '"' + v + '"' for v in args) + f', "{code}");'
        for args, code in WHY_CASES)
    main = ("import com.yourname.radaraddon.ai.ground.body.GroundTurretWhy;\n"
            "public class WhyBench {\n    static int bad;\n"
            "    static void r(boolean a, boolean b, boolean c, boolean d, boolean e, String x, boolean f, boolean g, boolean h, String want) {\n"
            "        String got = GroundTurretWhy.classify(a, b, c, d, e, x, f, g, h);\n"
            "        if (!got.equals(want) || GroundTurretWhy.text(got).isEmpty()) { bad++; System.out.println(\"MISS \" + want + \" got \" + got); }\n    }\n"
            "    public static void main(String[] s) {\n" + cases + "\n        System.out.println(\"BAD \" + bad);\n    }\n}\n")
    with tempfile.TemporaryDirectory(prefix="radar-why-") as d:
        pkg = Path(d) / "com/yourname/radaraddon/ai/ground/body"
        pkg.mkdir(parents=True)
        (pkg / "GroundTurretWhy.java").write_text(why_src, encoding="utf-8")
        (Path(d) / "WhyBench.java").write_text(main, encoding="utf-8")
        c = subprocess.run([javac, "--release", "17", "-encoding", "UTF-8", "-d", d, str(pkg / "GroundTurretWhy.java"), str(Path(d) / "WhyBench.java")],
                           capture_output=True, text=True)
        if c.returncode != 0:
            return [(False, "java:turret-why", "javac: " + c.stderr[-200:])]
        r = subprocess.run([java, "-cp", d, "WhyBench"], capture_output=True, text=True)
        ok = r.returncode == 0 and r.stdout.strip().endswith("BAD 0")
        return [(ok, "java:turret-why", f"四条静默返回 + 护栏 / 锚点 / 嵌套准备共 {len(WHY_CASES)} 例" + ("" if ok else ": " + r.stdout.strip()[-200:]))]


# GV-8 源码变异：(名称, 文件, 原文, 改成, 必须挂的检查)
SRC_MUTATIONS = [
    ("no-restamp", BUILD_JAVA, "\t\trestampData();\n", "", ["vs-relocate-restamped", "java:restamp-after-ship"]),
    ("restamp-no-merge", BUILD_JAVA, "\t\t\ttag.merge(data);\n\t\t\ttag.putInt(\"x\", p.getX());", "\t\t\ttag.putInt(\"x\", p.getX());",
     ["vs-relocate-restamped"]),
    ("why-guard-before-anchor", WHY_JAVA, "\t\tif (anchorAir) return ANCHOR_EMPTY;\n\t\tif (guard) return CAMPAIGN_GUARD;\n",
     "\t\tif (guard) return CAMPAIGN_GUARD;\n\t\tif (anchorAir) return ANCHOR_EMPTY;\n", ["java:turret-why"]),
    ("t72-stays-on-tel-path", SPAWNER_JAVA, "b.taov = b.taovKey != null;", "b.taov = false;",
     ["build:t72-takes-taov-path", "build:ifv-takes-taov-path"]),
    ("ifv-finds-cbc-mount", BUILD_JAVA, "\t\tif (step == 2 && bp.rcws()) {", "\t\tif (step == 2 && bp.rcws() && false) {", ["build:ifv-takes-taov-path"]),
    ("ifv-spawns-as-t72", BUILD_JAVA, "taovKey == null ? GroundTaovSpawn.T72 : taovKey", "GroundTaovSpawn.T72", ["build:ifv-takes-taov-path"]),
    ("taov-build-keeps-old-debit", BUILD_JAVA, "\t\t\tAiCombatMass.clear(shipId);\n", "", ["build:taov-hp-span"]),
    ("taov-path-looks-for-tel", BUILD_JAVA, "instanceof ICannonAccess && !(be instanceof OrdinanceTelBlockEntity)", "instanceof OrdinanceTelBlockEntity",
     ["build:t72-takes-taov-path"]),
    ("why-ignores-exception", WHY_JAVA, "if (createException != null && !createException.isEmpty()) return CREATE_EXCEPTION;", "", ["java:turret-why"]),
    ("taov-path-skips-bringup", BUILD_JAVA, "GroundTaovTurret.bringUp(yard, ship, telYard, shipId);", "null;",
     ["build:t72-takes-taov-path"]),
    ("bringup-no-rebaseline", TURRET_JAVA, "String managers = rebaseline(yard, ship, after);", "String managers = \"skipped\";", ["taov:bringup-order"]),
    ("bringup-mass-before-companion", TURRET_JAVA, "\t\tString companion = companion(yard, ship, mount);\n\t\tdouble after = inertiaMass(ship);\n",
     "\t\tdouble after = inertiaMass(ship);\n\t\tString companion = companion(yard, ship, mount);\n", ["taov:bringup-order"]),
    ("bringup-reads-vsphysics-mass", TURRET_JAVA, "\t\tdouble after = inertiaMass(ship);\n", "\t\tdouble after = VsPhysics.mass(ship);\n",
     ["taov:mass-read-like-taov", "taov:bringup-order"]),
    ("rebaseline-takes-any-mass", TURRET_JAVA, "!(mass > 1.0) || !Double.isFinite(mass)", "false", ["taov:rebaseline-initial-mass"]),
    ("companion-wrong-side", TURRET_JAVA, "p.relative(d).equals(mount)", "p.relative(d.getOpposite()).equals(mount)",
     ["taov:companion-follows-left-mount"]),
    ("graft-overwrites", GRAFT_JAVA, "if (!yard.getBlockState(p).isAir()) {", "if (false) {", ["graft:java-only-into-air"]),
    ("graft-reads-synced-blueprint", GRAFT_JAVA, '"ground_ai/t72_turret_ref.nbt"', '"ai_schematics/default-T72.nbt"', ["graft:java-reads-protected-ref"]),
    ("graft-even-when-gun-there", BUILD_JAVA, "!grafted && !GroundTurretGraft.gunPresent(yard, telYard)", "!grafted",
     ["graft:java-before-bringup"]),
]


MUTATIONS = ["drop-right-track-cell", "core-faces-back", "flat-glacis", "cannon-not-connected", "track-sides-swapped",
             "heavy-block-one-side", "short-gun", "hull-block-in-turret", "gun-one-low", "companion-off-mount"]


def ifv_rows(build_src):
    """GV-15: the IFV blueprint (heavy RCWS on the roof) passes its layout checks, is reproducible, and the build path treats it as rcws."""
    rows = []
    path = gb.REPO / ifv.NBT_REL
    if not path.is_file():
        return [(False, "ifv:file", str(ifv.NBT_REL))]
    data = path.read_bytes()
    plain, blocks = gb.decode(data)
    rows += ifv.check(blocks, plain.get("gv"))
    fresh = ifv.build_model()
    rows.append((gb.encode(fresh, ifv.meta_for(fresh)) == data, "ifv:reproducible", "gen 输出 = 仓库 ifv.nbt"))
    t72 = gb.decode((gb.REPO / gb.NBT_REL).read_bytes())[0].get("gv", {})
    rows.append((plain["gv"].get("massAllKg", 1e9) < t72.get("massAllKg", 0), "ifv:lighter-than-t72", "比 T-72 轻（GV-1 驾驶表沿用 T72 偏保守）"))
    blueprint_java = (gb.REPO / "src/main/java/com/yourname/radaraddon/ai/ground/body/GroundBlueprint.java").read_text(encoding="utf-8")
    registry_java = (gb.REPO / "src/main/java/com/yourname/radaraddon/ai/ground/gun/GroundGunRegistry.java").read_text(encoding="utf-8")
    rows.append(('gv.getString("kind")' in blueprint_java and '"rcws".equals(kind)' in blueprint_java, "ifv:java-kind", "GroundBlueprint 读 gv.kind"))
    rows.append(("if (bp.rcws())" in build_src and "o.offset(bp.mount)" in build_src, "ifv:java-build",
                 "GroundTankBuild：rcws 蓝图不粘胶不组炮，telYard = 武器站"))
    rows.append(("fbp.rcws()) continue;" in registry_java, "ifv:java-registry", "火控注册表不给步战车挂 CBC 火控"))
    # 轮式 6×6（中号轮胎一边 3 个，用户 11-03）：只拼方块 + 预览，AI 开轮胎要 GV-10
    wpath = gb.REPO / ifv.W_NBT_REL
    if not wpath.is_file():
        return rows + [(False, "ifvw:file", str(ifv.W_NBT_REL))]
    wdata = wpath.read_bytes()
    wplain, wblocks = gb.decode(wdata)
    rows += ifv.check_wheeled(wblocks, wplain.get("gv"))
    wfresh = ifv.build_wheeled()
    rows.append((gb.encode(wfresh, ifv.wheeled_meta(wfresh)) == wdata, "ifvw:reproducible", "gen 输出 = 仓库 ifv_wheeled.nbt"))
    hj = gb.REPO / ifv.HULL_JAVA_REL
    rows.append((hj.is_file() and hj.read_text(encoding="utf-8") == ifv.hull_java_wheeled(wblocks), "ifvw:hull-java",
                 "GV-10 台架车体表 IfvWHull.java = 蓝图（gen 生成）"))
    wm = wplain["gv"].get("massAllKg", 1e9)
    rows.append((wm <= 160000.0, "ifvw:mass", f"{wm / 1000:.0f} t（VS 默认每块 1 t 估；空心载员舱，≤ 160 t）"))
    rows.append(("copycats:copycat_slope" in {b.name for b in wblocks} and all(v[2] == 0 for v in ifv.cs.polys("copycats:copycat_slope", {"facing": "north"})[0][0] if v[1] == 1),
                 "ifvw:copycat-geometry", "伪装方块形状按 CCShapes：朝北的斜坡在北边满高"))
    # GV-16: both IFVs are TAOV pool ships like the T-72 (ai_schematic + ai_manager, schematic in the jar, registered)
    rows += ifv.check_taov()
    return rows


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
    rows.append((meta.get("tel") == [2, 0, 4] and meta.get("mount") == [2, 0, 4] and meta.get("forward") == "south", "nbt:meta-frame",
                 "转台中心 = 炮座在结构 (2,0,4)，车头南"))
    # GV-1 闭环台的车体表（GV-INT）= 蓝图 hull 组（组装后 VS 质量），与 .nbt 同源
    hull_java = gb.REPO / gb.HULL_JAVA_REL
    rows.append((hull_java.is_file() and hull_java.read_text(encoding="utf-8") == gb.hull_java(blocks), "java:t72-hull-table",
                 f"{gb.HULL_JAVA_REL} = 蓝图 hull 组（{meta.get('massHullKg', 0) / 1000:.1f} t）"))
    # 预览图存在
    for n in ("t72_preview.png", "t72_iso.png", "t72_side.png", "t72_front.png", "t72_top.png"):
        rows.append(((gb.REPO / gb.ART_REL / n).is_file(), f"art:{n}", ""))
    # GV-8：VS 搬运替身 + 源码顺序 + 失败分类
    build_src, why_src = BUILD_JAVA.read_text(encoding="utf-8"), WHY_JAVA.read_text(encoding="utf-8")
    rows += relocate_rows(blocks, build_src)
    rows += why_rows(why_src)
    spawner_src = SPAWNER_JAVA.read_text(encoding="utf-8")
    rows += build_path_rows(blocks, build_src, spawner_src)
    turret_src = TURRET_JAVA.read_text(encoding="utf-8")
    rows += turret_rows(turret_src)
    rows += taov_schematic_rows()
    graft_src = GRAFT_JAVA.read_text(encoding="utf-8")
    rows += graft_rows(graft_src, build_src)
    rows += ifv_rows(build_src)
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
    for name, path, old, new, must in SRC_MUTATIONS:
        src = path.read_text(encoding="utf-8")
        if src.count(old) != 1:
            print(f"MUTATION {name}: anchor not found once ({src.count(old)}) -> counts as SURVIVED")
            continue
        mut = src.replace(old, new)
        mrows = relocate_rows(blocks, mut if path == BUILD_JAVA else build_src) + why_rows(mut if path == WHY_JAVA else why_src) \
            + build_path_rows(blocks, mut if path == BUILD_JAVA else build_src,
                              mut if path == SPAWNER_JAVA else SPAWNER_JAVA.read_text(encoding="utf-8")) \
            + turret_rows(mut if path == TURRET_JAVA else turret_src) \
            + graft_rows(mut if path == GRAFT_JAVA else graft_src, mut if path == BUILD_JAVA else build_src)
        broke = [n for ok, n, _ in mrows if n in must and not ok]
        print(f"MUTATION {name}: " + ("killed by " + ", ".join(broke) if broke else "SURVIVED"))
        killed += 1 if broke else 0
    total = len(MUTATIONS) + len(SRC_MUTATIONS)
    print(f"MUTATIONS killed {killed}/{total}")
    return 0 if not fails and killed == total else 1


if __name__ == "__main__":
    sys.exit(main())
