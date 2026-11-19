"""TC-1 履带碾树：识别 / 判定 / 倒下动力学 / 碾压接线 / 线程与存档边界检查（不需要 Minecraft）。

- 编译生产纯 Java 类（vehicle/tree 的 TreeScan / TreeFell / TreeFallSim …，vehicle/wheel 的 TrackCrushPlan 及其依赖）+
  tools/ai/tree-tests 的探针：TreeProbe（S 识别、D 判定、R 倒向 / 支点、F 倒下 / 落地、P 碾压接线、M 性能）、
  TreeRegressionProbe（只用 TC-1 前就有的 API：撞树不拆半截树干、整棵交倒树；`--against <旧仓库根>` 在旧代码上跑给你看它失败）。
- 静态检查：纯 Java 类不引 MC / Forge；每个新文件只有一个顶层类型；判定（TrackCrushPlan / TreeScan）不写方块；
  服务端执行只在主线程服务里（TreeFellService.start）；实体存档 / 生成数据成对；只新增一个注册 ID。

Run: python tools/ai/test_track_tree.py [--jdk DIR] [--against OLD_REPO_ROOT]
"""
import argparse
import importlib.util
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
TESTS = ROOT / "tools/ai/tree-tests"


def _load(name, path):
    spec = importlib.util.spec_from_file_location(name, path)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def _strip(t):
    return re.sub(r"//[^\n]*|/\*.*?\*/|\"(?:\\.|[^\"\n])*\"", "", t, flags=re.S)


def static_checks(crush):
    out = []
    tree = SRC / "vehicle/tree"
    for n in crush.TREE_PURE:
        t = (tree / f"{n}.java").read_text(encoding="utf-8")
        out.append(("import net.minecraft" not in t and "net.minecraftforge" not in t and "org.valkyrienskies" not in t,
                    f"{n}：纯 Java（不引 MC / Forge / VS）"))
    for p in sorted(list(tree.glob("*.java")) + list((tree / "client").glob("*.java"))):
        body = _strip(p.read_text(encoding="utf-8"))
        top = len(re.findall(r"^(?:public\s+)?(?:abstract\s+)?(?:final\s+)?(?:class|record|interface|enum)\s", body, re.M))
        nested = len(re.findall(r"\b(?:class|record|interface|enum)\s+\w+", body)) - top
        anon = re.search(r"new\s+\w+(<[^>]*>)?\s*\([^;{]*\)\s*\{", body)
        out.append((top == 1 and nested == 0 and not anon, f"{p.name}：只有一个顶层类型、无嵌套 / 匿名类"))
    plan = _strip((SRC / "vehicle/wheel/TrackCrushPlan.java").read_text(encoding="utf-8"))
    scan = _strip((tree / "TreeScan.java").read_text(encoding="utf-8"))
    out.append(("TreeScan.scan(" in plan and "TreeFell.decide(" in plan and not re.search(r"setBlock|destroyBlock|getBlockState", plan + scan),
                "判定（TrackCrushPlan / TreeScan）只读世界接口、不写方块"))
    svc = (SRC / "vehicle/wheel/TrackCrushService.java").read_text(encoding="utf-8")
    fs = (tree / "TreeFellService.java").read_text(encoding="utf-8")
    out.append(("TreeFellService.cellAllowance(tick)" in svc and "budget[1] -= s.size();" in plan and "CELLS_PER_TICK = 300" in fs, "审查 L2：判定按剩余格数认树、认了扣整棵，预算 300 格（≈ 6 ms）"))
    out.append(("TreeFellService.allowance(tick)" in svc and "TreeFellService.start(level, f.shape()" in svc and "CampaignScars.noteBreak(level, p, st)" in svc,
                "主线程 TrackCrushService：判定带全服推树预算、照 plan.fells 推树、拆前记战役疤"))
    out.append(("FLAGS_SURFACE" in fs and "FLAGS_INNER" in fs and "Block.UPDATE_KNOWN_SHAPE" in fs and "level.addFreshEntity(e)" in fs
                and "ServerStoppedEvent" in fs and "WATERLOGGED" in fs,
                "TreeFellService：外表面照常通知邻居、内部只同步客户端；同一 tick 生成实体；含水树叶留水；停服清静态计数"))
    st = re.search(r"public static FallingTreeEntity start\(.*?\n\t}\n", fs, re.S).group(0)
    loops = re.findall(r"for \(int i : order\) \{(.*?)\n\t\t}", st, re.S)
    out.append((len(loops) == 2 and "setBlock(" in loops[0] and "FLAGS_INNER)" in loops[0] and "FLAGS_SURFACE" not in loops[0]
                and "updateNeighborsAt(" in loops[1] and "updateNeighbourShapes(" in loops[1] and "setBlock(" not in loops[1]
                and "emptyAllLivingFromHive(" in loops[0],
                "审查 M1 / L1：先整棵只同步客户端拿掉（树里的可可果 / 胎生苗收不到更新、不会被原版先掉一次），再对外表面通知邻居；蜂巢先放蜜蜂"))
    out.append(("FAIL_COOLDOWN_TICKS" in fs and "failed.put(" in fs and 'return "cooling"' in fs and "failed.clear()" in fs
                and '!r.equals("too_slow") && !r.equals("not_enough_energy")' in fs and "(giant ? 0x5bd1e995L : 0L)" in fs,
                "审查 M2：与车速车重无关的推不倒（形状 / 保护 / 太粗）冷却 40 tick，按档次分开；太慢 / 能量不够不冷却（换重车马上能推，真机 SHOW 车道 B）；停服清"))
    ind = (SRC / "vs2/VsWheelInducer.java").read_text(encoding="utf-8")
    out.append(("TreeFell" not in ind and "TreeScan" not in ind and "FallingTree" not in ind, "物理线程（VsWheelInducer）不碰树（仍只入队）"))
    ent = (tree / "FallingTreeEntity.java").read_text(encoding="utf-8")
    keys = ["Palette", "Cells", "Part", "Origin", "PivotX", "DirX", "Push", "Age", "LandTick", "LandAngle"]
    out.append((all(f'"{k}"' in ent for k in keys) and "settle();" in ent and re.search(r"noteSettled\(this[^;]*\);\s*discard\(\);", ent)
                and '"Loot' not in ent and "loot = null;" in ent,
                "FallingTreeEntity：存档键齐（" + " ".join(keys) + "）；掉落与 discard 同一 tick；分摊算的战利品只在内存、读档清空重算（存档里不会快照 + 掉落物两份）"))
    wr = re.search(r"void writeSpawnData\(.*?\n\t}\n", ent, re.S).group(0)
    rd = re.search(r"void readSpawnData\(.*?\n\t}\n", ent, re.S).group(0)
    out.append((wr.count("buf.write") == rd.count("buf.read"), f"生成数据读写成对（写 {wr.count('buf.write')} / 读 {rd.count('buf.read')}）"))
    reg = (tree / "TreeFallRegistry.java").read_text(encoding="utf-8")
    mod = (SRC / "RadarAddonMod.java").read_text(encoding="utf-8")
    out.append((reg.count('ENTITIES.register("') == 1 and '"falling_tree"' in reg and "TreeFallRegistry.register(bus)" in mod,
                "只新增一个实体 ID radaraddon:falling_tree，主类注册"))
    smp = (SRC / "vehicle/wheel/TrackHullSampler.java").read_text(encoding="utf-8")
    out.append(("TreeTouch.of(lv, cells)" in smp and "keep[k] = fellGiant(sl, lv, pose, touch.trunks().get(k), tick)" in smp
                and "if (t >= 0 && keep[t]) continue;" in smp and "TreeFellService.fellAt(" in smp and "getTickCount()" in smp,
                "巨型履带：碰到的格按树去重（TreeTouch，离线 G1），每棵交倒树一次（预算按服务端 tick 号），倒了 / 预算满的那棵不拆，倒不了的照 GT-1 原样拆"))
    return out


def compile_run(javac, java, folder, sources, main):
    r = subprocess.run([javac, "-nowarn", "-encoding", "UTF-8", "-d", folder, *map(str, sources)], capture_output=True, text=True)
    if r.returncode != 0:
        return None, (r.stdout + r.stderr)[-3000:]
    rr = subprocess.run([java, "-cp", folder, main], capture_output=True, text=True, timeout=600)
    return rr, None


def parse(out, results):
    for line in out.splitlines():
        if line.startswith("T OK "):
            results.append((True, line[5:]))
        elif line.startswith("T FAIL "):
            results.append((False, line[7:]))
        elif line.startswith("M "):
            results.append((True, "（数据）" + line[2:]))


def run(jdk=None, against=None):
    crush = _load("tc_crush", ROOT / "tools/ai/test_track_crush.py")
    sim = _load("tc_sim", ROOT / "tools/ai/test_track_sim.py")
    results = static_checks(crush)
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    java = str(Path(javac).with_name("java" + suffix))
    wheel = list(dict.fromkeys(list(sim.PURE) + crush.CRUSH))
    with tempfile.TemporaryDirectory(prefix="radar-track-tree-") as folder:
        (Path(folder) / "TrackSimProbe.java").write_text(sim.SOURCE, encoding="utf-8")
        sources = [crush.WHEEL / f"{n}.java" for n in wheel] + crush.TREE_SOURCES + [Path(folder) / "TrackSimProbe.java",
                   TESTS / "TreeTestWorld.java", TESTS / "TreeProbe.java", TESTS / "TreeRegressionProbe.java"]
        rr, err = compile_run(javac, java, folder, sources, "com.yourname.radaraddon.vehicle.wheel.TreeProbe")
        if err:
            results.append((False, "TC-1 测试编译失败：\n" + err))
            return results
        parse(rr.stdout, results)
        if rr.returncode != 0 or "DONE" not in rr.stdout:
            results.append((False, "TreeProbe 没跑完：\n" + (rr.stdout + rr.stderr)[-3000:]))
        rg = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.TreeRegressionProbe"], capture_output=True, text=True)
        parse(rg.stdout, results)
    if against:
        old = Path(against) / "src/main/java/com/yourname/radaraddon/vehicle"
        with tempfile.TemporaryDirectory(prefix="radar-track-tree-old-") as folder:
            (Path(folder) / "TrackSimProbe.java").write_text(sim.SOURCE, encoding="utf-8")
            srcs = [old / "wheel" / f"{n}.java" for n in wheel if (old / "wheel" / f"{n}.java").is_file()]
            srcs += [p for p in (old / "tree").glob("*.java")] if (old / "tree").is_dir() else []
            srcs = [p for p in srcs if "import net.minecraft" not in p.read_text(encoding="utf-8")]
            srcs += [Path(folder) / "TrackSimProbe.java", TESTS / "TreeRegressionProbe.java"]
            rr, err = compile_run(javac, java, folder, srcs, "com.yourname.radaraddon.vehicle.wheel.TreeRegressionProbe")
            print("== 旧代码（" + str(against) + "）上的回归探针 ==")
            print(err if err else rr.stdout)
    return results


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jdk")
    ap.add_argument("--against")
    args = ap.parse_args()
    res = run(args.jdk or os.environ.get("JAVA_HOME"), args.against)
    for ok, label in res:
        print(("OK   " if ok else "FAIL ") + label)
    fails = [l for ok, l in res if not ok]
    print(f"track tree: {len(res) - len(fails)}/{len(res)} checks passed")
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()
