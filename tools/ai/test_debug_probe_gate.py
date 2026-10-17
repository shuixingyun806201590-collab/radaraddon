"""D:/5 调试写盘必须受 -Dradaraddon.debugProbe 开关控制（DebugProbe.ON）。"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java"
WRITE = re.compile(r'Files\.write(String)?\(\s*(java\.nio\.file\.)?Path\.of\("D:/5')


def main() -> int:
    bad = []
    for p in SRC.rglob("*.java"):
        for n, line in enumerate(p.read_text(encoding="utf-8").splitlines(), 1):
            if WRITE.search(line) and "DebugProbe.ON" not in line and "DEBUG_PROBE" not in line:
                bad.append(f"{p.relative_to(ROOT)}:{n}")
    probe = (SRC / "com/yourname/radaraddon/debug/TickOccupancyProbe.java").read_text(encoding="utf-8")
    if "if (!DebugProbe.ON) return;" not in probe:
        bad.append("TickOccupancyProbe.tickEnd 未受 DebugProbe.ON 控制")
    if bad:
        print("FAIL 未受开关控制的调试写盘:\n  " + "\n  ".join(bad))
        return 1
    print("PASS debug probe gate")
    return 0


if __name__ == "__main__":
    sys.exit(main())
