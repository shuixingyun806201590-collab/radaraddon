"""WP-1 P4：WheelGround 物理线程提速"结果逐位相同"对拍（离线，纯类，无 Minecraft / 无 VS）。

对照物 = tools/ai/fixtures/wheel_ground_base/WheelGroundBase.java：integrate-20261014@bd547ad0 的 WheelGround 原样（只改类名；sha256 在下面锁死）。
台架 tools/ai/wheel_ground_exact/WheelGroundExactProbe.java 用同一输入同时喂生产 WheelGround 与基线，逐个字段用 doubleToRawLongBits 比：
- contact（圆轮 4 种重载 / 履带外形 + 侧剖面 contactWide / 压到底顶死 jam / 上限 caps / 侧倾俯仰 / NaN 位姿）：WheelContact 全部 8 个字段；
- closest（4 个返回值）：整条 / 任意窗口 / reach 窗口，查询点恰在采样点 / 折点 / 格中 / 两端延长段外，dyadic 坐标造的等距平局，NaN 断开，折点，非单调回退；
- heightAt、sample()/withShoe() 产出的地面字段、二分判据 shoeClear（含刚好在 ulp 边界上的 jam / tol 构造）。
再把生产源码改成几个故意写错的版本（判据写成 g < -tol - jam、平局后到先得、过度剪枝 ……），要求台架逐个抓到差异（抓不到 = 台架没牙，失败）。

Run: python tools/ai/test_wheel_ground_exact.py [--jdk <JDK directory>] [--cases N] [--jobs J] [--seed S] [--no-mutants]
"""
import argparse
import hashlib
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor

FROZEN_SHA256 = "df4135ea2beec796924a1574f1c53ef38106fa2917d88c21d310a3d06ab29028"  # 10-31 跟进 7919b304 的 closest 窗口夹法；11-16 跟进 GT-1 R4 heightAt 只在条带外延伸 + 接地处没算出当没接地（基线同改）
PKG = "com.yourname.radaraddon.vehicle.wheel"

# (名字, 生产源码里要替换的原文（必须恰出现一次）, 故意写错的替换)
MUTANTS = [
    ("判据写成 g < -tol - jam（卡上举的例子）", "if (!(g + jam >= -tol)) return false;", "if (g < -tol - jam) return false;"),
    ("判据 NaN 放行（g + jam < -tol）", "if (!(g + jam >= -tol)) return false;", "if (g + jam < -tol) return false;"),
    ("判据忘了 jam", "if (!(g + jam >= -tol)) return false;", "if (!(g >= -tol)) return false;"),
    ("判据忘了 tol", "if (!(g + jam >= -tol)) return false;", "if (!(g + jam >= 0.0)) return false;"),
    ("平局：右半后到先得", "segment(s, y, ax, ay, bx, by, best, false);", "segment(s, y, ax, ay, bx, by, best, true);"),
    ("平局：左半先到先得（反序下等于取扫描序最大的）", "segment(s, y, ax, ay, bx, by, best, true);", "segment(s, y, ax, ay, bx, by, best, false);"),
    ("停扫过度剪枝（水平间隙算成 2 倍）", "double lx = gap - (1e-9", "double lx = 2.0 * gap - (1e-9"),
    ("停扫的纵向间隙下界取错（用最低点算最高点之上）", "double gy = y > yHi ? y - yHi : y < yLo ? yLo - y : 0.0;", "double gy = y > yHi ? y - yLo : y < yLo ? yLo - y : 0.0;"),
    ("跳线段：纵向间隙取错", "double gy = y > yh ? y - yh : y < yl ? yl - y : 0.0;", "double gy = y > yh ? y - yl : y < yl ? yl - y : 0.0;"),
    ("跳线段：水平间隙漏了左侧", "bx < s ? s - bx : 0.0;", "bx < s ? s - ax : 0.0;"),
    ("必清捷径：忘了 jam", "cy - yHi - rr + jam > -tol", "cy - yHi - rr > -tol"),
    ("必清捷径：不看 s / cy 是否有限（NaN 位姿）", "if (!inside && Double.isFinite(s) && Double.isFinite(cy) && cy - yHi", "if (!inside && cy - yHi"),
    # GT-1 R4 起删掉"必清捷径：不看圆心是否在地下"（!inside → 去掉）：heightAt 不再在没地面那段水平延伸后，圆心在地下 ⇒ 正下方有线段、最近距离
    # ≤ heightAt − cy ≤ yHi − cy，捷径条件成立时原式也必清，!inside 在数学上冗余——等价变异，任何输入都抓不到（R4 前靠延伸段的假"地下"抓到 33 处）
    ("必清捷径：不留浮点余量", "-tol + (1e-9 + 1e-12 * (Math.abs(cy)", "-tol + (0.0 * (Math.abs(cy)"),
    ("左半漏掉窗口里最早的一条线段", "if (k - 1 < from) break;", "if (k - 1 < from + 1) break;"),
    ("heightAt 末采样点算错", "return Double.isFinite(heights[n - 1]) ? heights[n - 1] : Double.NEGATIVE_INFINITY;",
     "return Double.isFinite(heights[n - 1]) ? heights[Math.max(0, n - 2)] : Double.NEGATIVE_INFINITY;"),
]


def find_tools(jdk_arg):
    jdk = jdk_arg or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        sys.exit("No javac found; supply --jdk pointing to JDK 17 or newer")
    return javac, str(Path(javac).with_name("java" + suffix))


def compile_probe(javac, repo, out, ground_override=None):
    src = repo / "src/main/java"
    wheel = src / "com/yourname/radaraddon/vehicle/wheel"
    files = [repo / "tools/ai/wheel_ground_exact/WheelGroundExactProbe.java", repo / "tools/ai/fixtures/wheel_ground_base/WheelGroundBase.java",
             ground_override or (wheel / "WheelGround.java"), wheel / "TrackPose.java"]
    subprocess.run([javac, "-encoding", "UTF-8", "-nowarn", "-proc:none", "-sourcepath", str(src), "-d", str(out), *map(str, files)], check=True,
                   stdout=subprocess.PIPE, stderr=subprocess.STDOUT)


def run_probe(java, out, seed, cases):
    p = subprocess.run([java, "-cp", str(out), PKG + ".WheelGroundExactProbe", str(seed), str(cases)], stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                       text=True, encoding="utf-8")
    stats, bad = {}, []
    for line in p.stdout.splitlines():
        if line.startswith("STATS "):
            stats = {k: int(v) for k, v in (kv.split("=") for kv in line[6:].split())}
        elif line.startswith("BAD "):
            bad.append(line[4:])
    ok = "DONE" in p.stdout and p.returncode == 0 and stats
    return ok, stats, bad, p.stdout


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jdk")
    ap.add_argument("--cases", type=int, default=120000, help="contact() 调用总数（≥ 10^5）")
    ap.add_argument("--jobs", type=int, default=min(4, os.cpu_count() or 1))
    ap.add_argument("--seed", type=int, default=20261031)
    ap.add_argument("--no-mutants", action="store_true")
    ap.add_argument("--mutants-only", action="store_true", help="跳过主对拍，只验证故意写错的版本会被抓到（开发用）")
    args = ap.parse_args()
    javac, java = find_tools(args.jdk)
    repo = Path(__file__).resolve().parents[2]
    fails = []

    frozen = repo / "tools/ai/fixtures/wheel_ground_base/WheelGroundBase.java"
    sha = hashlib.sha256(frozen.read_bytes()).hexdigest()
    print(("OK   " if sha == FROZEN_SHA256 else "FAIL ") + f"frozen baseline WheelGroundBase.java sha256 {sha[:16]}…")
    if sha != FROZEN_SHA256:
        fails.append("frozen baseline was edited")

    with tempfile.TemporaryDirectory(prefix="radar-wg-exact-") as folder:
        out = Path(folder) / "real"
        out.mkdir()
        compile_probe(javac, repo, out)
        per = max(1, args.cases // args.jobs)
        with ThreadPoolExecutor(max_workers=args.jobs) as ex:
            results = list(ex.map(lambda k: run_probe(java, out, args.seed + 7919 * k, per), range(0 if args.mutants_only else args.jobs)))
        total = {}
        for ok, stats, bad, text in results:
            if not ok:
                print(text[-3000:])
                sys.exit("FAILED: harness did not finish")
            for k, v in stats.items():
                if k != "ms":
                    total[k] = total.get(k, 0) + v
            for b in bad:
                print("BAD", b)
        print("STATS " + " ".join(f"{k}={v}" for k, v in sorted(total.items())))
        gates = [] if args.mutants_only else [
            (total["mismatch"] == 0, f"bit-identical: {total['mismatch']} mismatching fields over {total['contact']} contact() + {total['closest']} closest() + {total['heightAt']} heightAt() + {total['predicate']} shoeClear predicates + {total['sampleCmp']} ground builds"),
            (total["contact"] >= 100000, f"≥ 10^5 contact() cases ({total['contact']})"),
            (total["closest"] >= 100000, f"≥ 10^5 closest() queries ({total['closest']})"),
            (total["contactHit"] >= 0.3 * total["contact"], f"contact() hits {total['contactHit']} ({100.0 * total['contactHit'] / max(1, total['contact']):.0f}%) — not all misses"),
            (total["contactJam"] >= 1000, f"deep-jam (capGap < 0, jam path) contacts ≥ 1000 ({total['contactJam']})"),
            (total["contactCap"] >= 1000, f"capped-shoe contacts ≥ 1000 ({total['contactCap']})"),
            (total["tieSensitive"] >= 2000, f"equidistant-tie queries whose winner differs between first-wins and last-wins ≥ 2000 ({total['tieSensitive']})"),
            (total["predicateBoundary"] >= 5000, f"shoeClear ulp-boundary predicate cases ≥ 5000 ({total['predicateBoundary']})"),
            (total["groundsUnordered"] * 10 <= total["grounds"], f"non-monotone grounds (fallback path) {total['groundsUnordered']} of {total['grounds']} (≤ 10%, > 0 means fallback is exercised)"),
            (total["groundsUnordered"] > 0, "fallback path exercised"),
            (total["realUnordered"] * 100 <= total["realGrounds"], f"sample()-built grounds that fall back to the plain scan: {total['realUnordered']} of {total['realGrounds']} (≤ 1%: the pruned path is what the game runs)"),
        ]
        for ok, label in gates:
            print(("OK   " if ok else "FAIL ") + label)
            if not ok:
                fails.append(label)

        if not args.no_mutants:
            ground = (repo / "src/main/java/com/yourname/radaraddon/vehicle/wheel/WheelGround.java").read_text(encoding="utf-8")
            for i, (name, old, new) in enumerate(MUTANTS):
                if ground.count(old) != 1:
                    print(f"FAIL mutant '{name}': pattern found {ground.count(old)}× in WheelGround.java (need exactly 1) — update MUTANTS")
                    fails.append(f"mutant pattern {name}")
                    continue
                mdir = Path(folder) / f"m{i}"
                mdir.mkdir()
                msrc = mdir / "src"
                msrc.mkdir()
                (msrc / "WheelGround.java").write_text(ground.replace(old, new), encoding="utf-8")
                mout = mdir / "out"
                mout.mkdir()
                try:
                    compile_probe(javac, repo, mout, msrc / "WheelGround.java")
                except subprocess.CalledProcessError as e:
                    print(f"FAIL mutant '{name}' does not compile:\n{e.stdout.decode('utf-8', 'replace')[-1500:]}")
                    fails.append(f"mutant compile {name}")
                    continue
                ok, stats, bad, text = run_probe(java, mout, args.seed + 1, 8000)
                caught = ok and stats.get("mismatch", 0) > 0
                print(("OK   " if caught else "FAIL ") + f"mutant caught: {name} → {stats.get('mismatch', '?')} mismatches in {stats.get('contact', '?')} contact() cases (contact {stats.get('badContact', '?')}, shoeClear {stats.get('badPredicate', '?')}, closest/heightAt {stats.get('badClosest', '?')})")
                if not caught:
                    fails.append(f"mutant NOT caught: {name}")
    if fails:
        print(f"FAILED {len(fails)}: " + "; ".join(fails))
        sys.exit(1)
    print("ALL PASSED")


if __name__ == "__main__":
    main()
