#!/usr/bin/env python3
"""ZF-1 贴图闪烁守门：全 mod 的方块 / 物品模型（含零厚度贴片）和 GeckoLib geo 没有"共面、同朝向、重叠、露在外面"的面；
起落架 geo 按游戏里的真实姿态查（art/landing_gear/zfight.py：放下 / 收好 / 加长），不查它的骨骼静止姿态。

新模型或重新生成后报错时：python tools/ai/zfight_lib.py --fix <文件>（小面往外错开 0.05 px），生成脚本里在写出前调
zfight_lib.fix_data(data)（旋翼 / PBK-500 / 固定阵列 / 雷达馈源 / 起落架物品图标已接）。
用法：python tools/ai/test_model_zfight.py [--verbose]
"""
import json
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(HERE))
import zfight_lib as Z  # noqa: E402

POSED = "landing_gear_"  # 起落架 geo：按姿态查


def main():
    verbose = "--verbose" in sys.argv
    bad, n = [], 0
    for sub in ("models", "geo", "blockbench"):
        for f in sorted((ROOT / "src/main/resources/assets/radaraddon" / sub).rglob("*.json")):
            if sub == "geo" and f.name.startswith(POSED):
                continue
            try:
                d = json.loads(f.read_text(encoding="utf-8"))
            except (ValueError, UnicodeDecodeError):
                continue
            res = Z.scan_data(d)
            if res is None:
                continue
            n += 1
            if res:
                bad.append((f.relative_to(ROOT), res))
    for rel, res in bad[: (len(bad) if verbose else 20)]:
        a = res[0]
        print(f"FAIL {rel}: {len(res)} 处，最大 {a[0]:.2f} px² @ {a[5]}")
    r = subprocess.run([sys.executable, str(ROOT / "art/landing_gear/zfight.py")], capture_output=True, text=True)
    posed_ok = r.returncode == 0
    if not posed_ok:
        print(r.stdout[-2000:])
    if bad or not posed_ok:
        print(f"FAILED {len(bad)} model files" + ("" if posed_ok else " + landing gear poses"))
        return 1
    print(f"model z-fighting: {n} models clean + landing gear poses clean")
    return 0


if __name__ == "__main__":
    sys.exit(main())
