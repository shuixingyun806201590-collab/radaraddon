#!/usr/bin/env python3
"""PA-3 card 3.7, the first part (card 0): para/ParaJumpPoses, the durations the server reads (LAND_ROLL_TICKS, GATHER_TICKS)
and the client will. The angle functions and the client classes come later and add their own checks here.
  1  the class alone through javac (pure: no Minecraft import), every duration > 0 read back from the compiled class;
  2  each duration equals the card's 3.7 table (and the 30-tick sway, the 3-tick blend);
  3  mutants, each must fail a check here.
Run: python tools/ai/para/test_para_jump_poses.py
"""
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/para/ParaJumpPoses.java"
CARD = ROOT / "docs/ai/tasks/2026-11-18-para-p3-flow.md"
NAMES = ["STAND_UP_TICKS", "HOOK_UP_TICKS", "EXIT_TICKS", "LAND_ROLL_TICKS", "GATHER_TICKS", "CANOPY_SWAY_TICKS", "BLEND_TICKS"]

PRINT = r'''
public class PrintPoses {
  public static void main(String[] a) throws Exception {
    for (String n : a) System.out.println(n + "=" + com.yourname.radaraddon.para.ParaJumpPoses.class.getField(n).getInt(null));
  }
}
'''


def compiled(src):
    jc, jv = shutil.which("javac"), shutil.which("java")
    if not jc or not jv:
        raise SystemExit("javac / java not found")
    with tempfile.TemporaryDirectory(prefix="pa3poses-") as tmp:
        t = Path(tmp)
        pk = t / "src/com/yourname/radaraddon/para"
        pk.mkdir(parents=True)
        (pk / "ParaJumpPoses.java").write_text(src, encoding="utf-8")
        (t / "src/PrintPoses.java").write_text(PRINT, encoding="utf-8")
        c = subprocess.run([jc, "-d", str(t / "out"), *map(str, (t / "src").rglob("*.java"))], capture_output=True, text=True)
        if c.returncode:
            return None
        r = subprocess.run([jv, "-cp", str(t / "out"), "PrintPoses", *NAMES], capture_output=True, text=True, timeout=60)
        if r.returncode:
            return None
        return {k: int(v) for k, v in (l.split("=") for l in r.stdout.split())}


def card_table(card):
    """The 3.7 state table: state -> duration cell; plus the sway and blend sentences."""
    sec = card[card.find("### 3.7"):]
    rows = {}
    for line in sec.splitlines():
        m = re.match(r"\|\s*([A-Z_]+)\s*\|[^|]*\|\s*([^|]+?)\s*\|", line)
        if m:
            rows[m.group(1)] = m.group(2)
    sway = re.search(r"最初 (\d+) tick 有开伞冲击晃动", sec)
    blend = re.search(r"推断出的状态之间用 (\d+) tick 混合", sec)
    return rows, sway and int(sway.group(1)), blend and int(blend.group(1))


def checks(src, card):
    v = compiled(src)
    res = {"1 compiles alone, no Minecraft import": v is not None and "import net.minecraft" not in src}
    if v is None:
        return res
    res["1 every duration > 0 (" + ", ".join(f"{k}={v[k]}" for k in NAMES) + ")"] = all(v[k] > 0 for k in NAMES)
    rows, sway, blend = card_table(card)
    for state in ("STAND_UP", "HOOK_UP", "EXIT", "LAND_ROLL", "GATHER"):
        cell = rows.get(state, "")
        num = re.match(r"(\d+)", cell)
        res[f"2 {state}_TICKS = card 3.7 ({cell!r})"] = bool(num) and v[state + "_TICKS"] == int(num.group(1))
    res[f"2 CANOPY_SWAY_TICKS = card 3.7 ({sway})"] = sway is not None and v["CANOPY_SWAY_TICKS"] == sway
    res[f"2 BLEND_TICKS = card 3.7 ({blend})"] = blend is not None and v["BLEND_TICKS"] == blend
    return res


MUTANTS = [
    ("a zero duration", "LAND_ROLL_TICKS = 16;", "LAND_ROLL_TICKS = 0;"),
    ("off the card", "GATHER_TICKS = 40;", "GATHER_TICKS = 20;"),
    ("a client import", "package com.yourname.radaraddon.para;", "package com.yourname.radaraddon.para;\nimport net.minecraft.client.Minecraft;"),
]


def main():
    src, card = SRC.read_text(encoding="utf-8"), CARD.read_text(encoding="utf-8")
    res = checks(src, card)
    caught = []
    for name, a, b in MUTANTS:
        if src.count(a) != 1:
            res[f"3 mutant anchor unique: {name}"] = False
            continue
        caught.append(not all(checks(src.replace(a, b), card).values()))
        if not caught[-1]:
            print("  mutant missed:", name)
    res[f"3 mutants caught {sum(caught)}/{len(MUTANTS)}"] = len(caught) == len(MUTANTS) and all(caught)
    bad = [k for k, ok in res.items() if not ok]
    for k, ok in res.items():
        print(("ok   " if ok else "FAIL ") + k)
    print(f"{len(res) - len(bad)}/{len(res)} passed")
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
