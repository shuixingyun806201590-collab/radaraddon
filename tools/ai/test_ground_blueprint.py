#!/usr/bin/env python3
"""GV-3 L9 蓝图校验：仓库里的 t72.nbt 过全部离线检查，与生成器逐字节一致，与 Java 常量一致；变异必须被抓到。

检查项见 tools/ai/ground_blueprint.py check()：两侧履带对称连续朝前、侧别与端格标志、核心朝前、转台 / 炮座 / 耳轴、
CBC 炮身连接与装药规则（初速 / 应力 / 散布 / 卡膛）、Create 组装泛洪只吃炮塔 + 炮、组装前后重心在两履带之间且偏低、质量、
尺寸（BlueprintIO 内置蓝图上限）、低矮炮塔、楔形前装甲、炮塔 360° × 俯仰 −6…+14° 炮身不碰车体（俯角表）、出膛点与首 tick
弹道段在车体外、炮口高度与伸出。

GV-8（炮塔装不上）：VS 建船逐格搬方块时 CBC onRemoveCannon 清掉还在世界里的邻块 Connections（替身复现：7 对全断、CBC 从耳轴组炮
invalidCannon、炮管留在车体上）；GroundTankBuild 建船后按蓝图在船坞重写 BE 数据（源码顺序静态校验 + 替身按源码顺序重放）；
GroundTurretWhy 把 OrdinanceTelBlockEntity.assemble() 的四条静默返回分清（javac 跑单元表）。源码变异必须被抓到。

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

JAVA_SPEC = gb.REPO / "src/main/java/com/yourname/radaraddon/ai/ground/gun/GroundGunSpec.java"
BODY = gb.REPO / "src/main/java/com/yourname/radaraddon/ai/ground/body"
BUILD_JAVA = BODY / "GroundTankBuild.java"
WHY_JAVA = BODY / "GroundTurretWhy.java"
SPAWNER_JAVA = BODY / "GroundTankSpawner.java"


def build_path_rows(blocks, build_src, spawner_src):
    """GV-9：蓝图与建造路径一致。蓝图里没有 ordinance_tel 时，旧路径（建船 → 在 bp.tel 找 OrdinanceTelBlockEntity 组装）必然
    tel-missing（用户 10-30 22:55 实机：at telYard CannonMountBlockEntity）；所以 t72 必须走 TAOV 路径：TAOV 生成船体 → 在船里找
    CBC 炮座（ICannonAccess、不是 tel）→ taov$assemble → 炮在才算成。"""
    has_tel = any(b.name == gb.TEL_ID for b in blocks)
    at_tel = next((b for b in blocks if b.key() == gb.TEL), None)
    legacy_fails = not has_tel and at_tel is not None and at_tel.name == gb.MOUNT_ID
    rows = [(legacy_fails, "build:legacy-tel-missing-repro",
             f"蓝图 bp.tel 处是 {at_tel.name if at_tel else '无'}、ordinance_tel {'有' if has_tel else '无'} → 旧路径必然 tel-missing")]
    routed = 'b.taov = "t72".equals(blueprint) && GroundTaovSpawn.available(GroundTaovSpawn.T72);' in spawner_src
    m = re.search(r"private void taovTick\(\) \{(.*?)\n\t\}\n", build_src, re.S)
    body = m.group(1) if m else ""
    fm = re.search(r"static BlockPos findMount\(ServerLevel yard, Object ship\) \{(.*?)\n\t\}\n", build_src, re.S)
    finds = bool(fm) and "instanceof ICannonAccess && !(be instanceof OrdinanceTelBlockEntity)" in fm.group(1)
    flow = all(k in body for k in ("GroundTaovSpawn.spawn(", "turn();", "findMount(", "acc.taov$assemble();", "GroundTurretProbe.mountGun(acc) != null"))
    dispatch = "if (taov) {\n\t\t\t\ttaovTick();" in build_src
    rows.append((has_tel or (routed and finds and flow and dispatch), "build:t72-takes-taov-path",
                 "无 tel 的蓝图：GroundTankSpawner 把 t72 交给 TAOV 路径；taovTick 生成 → 转向 → 找 CBC 炮座 → 组装 → 炮在"))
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
    ("t72-stays-on-tel-path", SPAWNER_JAVA, 'b.taov = "t72".equals(blueprint) && GroundTaovSpawn.available(GroundTaovSpawn.T72);', "b.taov = false;",
     ["build:t72-takes-taov-path"]),
    ("taov-path-looks-for-tel", BUILD_JAVA, "instanceof ICannonAccess && !(be instanceof OrdinanceTelBlockEntity)", "instanceof OrdinanceTelBlockEntity",
     ["build:t72-takes-taov-path"]),
    ("why-ignores-exception", WHY_JAVA, "if (createException != null && !createException.isEmpty()) return CREATE_EXCEPTION;", "", ["java:turret-why"]),
]


MUTATIONS = ["drop-right-track-cell", "core-faces-back", "flat-glacis", "cannon-not-connected", "track-sides-swapped",
             "heavy-block-one-side", "short-gun", "hull-block-in-turret", "gun-one-low", "companion-off-mount"]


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
                              mut if path == SPAWNER_JAVA else SPAWNER_JAVA.read_text(encoding="utf-8"))
        broke = [n for ok, n, _ in mrows if n in must and not ok]
        print(f"MUTATION {name}: " + ("killed by " + ", ".join(broke) if broke else "SURVIVED"))
        killed += 1 if broke else 0
    total = len(MUTATIONS) + len(SRC_MUTATIONS)
    print(f"MUTATIONS killed {killed}/{total}")
    return 0 if not fails and killed == total else 1


if __name__ == "__main__":
    sys.exit(main())
