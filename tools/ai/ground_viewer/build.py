"""GV-6 回放查看器数据打包：把地面 AI 回放 JSON 打成 tools/ai/ground_viewer/data.js（index.html 用 <script> 读，file:// 双击即开）。

来源（按顺序，同名后者不覆盖前者）：
  1. 真车闭环台（GV-INT）：跑 `test_ground_chain.py --no-mutants --replay=临时目录`，11 个场景（GV-3 真蓝图 T-72 + GV-1 驾驶员 + 真实履带）；
  2. GV-2 样例：docs/ai/assets/ground_nav/replays/*.json（替身车，test_ground_nav.py 生成）；
  3. --nav-all：另编 GV-2 台架跑全部 41 个场景（替身车，数据约 6 MB）；
  4. --from DIR：再加某目录下现成的 *.json（例如 GV-4 台架产出）。
Usage: python tools/ai/ground_viewer/build.py [--no-chain] [--nav-all] [--from DIR ...] [--out PATH]
"""
import argparse
import json
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
AI = ROOT / "tools/ai"
NAV_SAMPLES = ROOT / "docs/ai/assets/ground_nav/replays"
FORMAT = "radaraddon-ground-nav-replay-1"

# 场景中文名（没有的直接用英文名）
NAMES = {
    "flat": "平地远距 260 m", "hills_gentle": "缓坡丘陵（1 格台阶）", "ridge_climb": "上 24° 山脊过顶", "river_bridge": "过桥（9 格桥 + 护栏）",
    "narrow_gate": "窄门 7 格", "craters": "弹坑区", "forest": "树林", "village": "村庄街道", "crossing": "两车十字交叉",
    "chain_uturn": "掉头（起点朝西）", "chain_platoon2": "2 车编队（楔形）", "platoon_bridge": "4 车编队过桥", "bridge_meeting": "独道桥会车",
    "large_map": "大地图远距", "eight_vehicles": "8 车同场", "head_on": "对头会车", "maze": "迷宫", "hillside": "横坡",
}
SOURCE = {"chain": "真车", "nav": "GV-2 替身"}


def run_chain(out_dir):
    cmd = [sys.executable, str(AI / "test_ground_chain.py"), "--no-mutants", "--replay=" + str(out_dir)]
    print("运行真车闭环台（约 30 s）…", flush=True)
    r = subprocess.run(cmd, capture_output=True, text=True)
    tail = (r.stdout + r.stderr).strip().splitlines()[-3:]
    print("  " + " / ".join(tail))
    if r.returncode != 0:
        print("闭环台失败（回放仍会打包已写出的文件）", file=sys.stderr)


def run_nav_all(out_dir):
    sys.path.insert(0, str(AI))
    import test_ground_nav as nav  # noqa: E402
    jc, jv = nav.tools()
    if jc is None:
        sys.exit("没有 javac（JDK 17+）")
    classes = Path(out_dir) / "classes"
    classes.mkdir(parents=True, exist_ok=True)
    ok, err = nav.compile_all(jc, classes)
    if not ok:
        sys.exit("GV-2 台架编译失败:\n" + err)
    print("运行 GV-2 台架全部场景…", flush=True)
    code, _ = nav.run_harness(jv, classes, ["--replay=" + str(out_dir), "--frame=5"])
    if code != 0:
        print("GV-2 台架退出码 %d（回放仍会打包）" % code, file=sys.stderr)


def load(path, source):
    try:
        d = json.loads(Path(path).read_text(encoding="utf-8"))
    except (OSError, ValueError) as e:
        print(f"跳过 {path}: {e}", file=sys.stderr)
        return None
    if d.get("format") != FORMAT or "map" not in d or "frames" not in d:
        print(f"跳过 {path}: 不是 {FORMAT}", file=sys.stderr)
        return None
    src = d.get("source", source)
    name = d.get("scenario", Path(path).stem)
    return {"id": f"{src}:{name}", "name": name, "label": NAMES.get(name, name), "source": src, "sourceLabel": SOURCE.get(src, src), "data": d}


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--no-chain", action="store_true", help="不跑真车闭环台")
    ap.add_argument("--nav-all", action="store_true", help="另跑 GV-2 台架全部场景（替身车）")
    ap.add_argument("--from", dest="extra", action="append", default=[], help="再打包该目录下的 *.json")
    ap.add_argument("--out", default=str(HERE / "data.js"))
    args = ap.parse_args()
    items, seen = [], set()

    def add(it):
        if it and it["id"] not in seen:
            seen.add(it["id"])
            items.append(it)

    with tempfile.TemporaryDirectory(prefix="gv6-") as tmp:
        if not args.no_chain:
            d = Path(tmp) / "chain"
            d.mkdir()
            run_chain(d)
            for f in sorted(d.glob("*.json")):
                add(load(f, "chain"))
        for f in sorted(NAV_SAMPLES.glob("*.json")):
            add(load(f, "nav"))
        if args.nav_all:
            d = Path(tmp) / "nav"
            d.mkdir()
            run_nav_all(d)
            for f in sorted(d.glob("*.json")):
                add(load(f, "nav"))
        for extra in args.extra:
            for f in sorted(Path(extra).glob("*.json")):
                add(load(f, "extra"))
    if not items:
        sys.exit("没有可打包的回放")
    order = {k: i for i, k in enumerate(NAMES)}
    items.sort(key=lambda it: (it["source"] != "chain", order.get(it["name"], 999), it["name"]))
    body = json.dumps(items, ensure_ascii=False, separators=(",", ":"))
    out = Path(args.out)
    out.write_text("// 由 tools/ai/ground_viewer/build.py 生成，勿手改\nwindow.GV_REPLAYS=" + body + ";\n", encoding="utf-8")
    print(f"写出 {out.relative_to(ROOT) if out.is_relative_to(ROOT) else out}：{len(items)} 个回放，{out.stat().st_size / 1024:.0f} KB")
    for it in items:
        print(f"  {it['sourceLabel']:6s} {it['name']:16s} {len(it['data']['frames'])} 帧 {it['data'].get('vehicles', '?')} 车")


if __name__ == "__main__":
    main()
