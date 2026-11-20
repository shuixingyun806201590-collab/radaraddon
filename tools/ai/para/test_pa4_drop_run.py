#!/usr/bin/env python3
"""PA-4 A: compile the real GaDropRun / AirdropCatalog / TacV and check the track.

Mutants of the track must all fail. Compiling the checks without GaDropRun (the baseline)
must fail too.
"""
from __future__ import annotations

import pathlib
import shutil
import subprocess
import sys
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[3]
TAC = ROOT / "src/main/java/com/yourname/radaraddon/ai/tac"
CAT = ROOT / "src/main/java/com/yourname/radaraddon/radionet/AirdropCatalog.java"
FILES = [
    TAC / "TacV.java",
    TAC / "GaMode.java",
    TAC / "GaCommand.java",
    TAC / "GaMemory.java",
    TAC / "GaPicture.java",
    TAC / "GaDropOrder.java",
    CAT,
    TAC / "GaDropRun.java",
]

CHECKS = r"""
package com.yourname.radaraddon.ai.tac;
public final class DropRunChecks {
    static int fails;
    static void ok(boolean c, String m) { if (!c) { System.out.println("FAIL " + m); fails++; } }
    public static void main(String[] args) {
        TacV zone = new TacV(1000, 50, 2000);
        double h = 0; // +Z
        TacV ip = GaDropRun.ip(zone, h), exit = GaDropRun.exitPoint(zone, h);
        ok(Math.abs(ip.x - zone.x) < 1e-6 && Math.abs(ip.z - (zone.z - 1200)) < 1e-6, "ip behind");
        ok(Math.abs(exit.z - (zone.z + 1500)) < 1e-6 && Math.abs(exit.x - zone.x) < 1e-6, "exit ahead");
        ok(Math.abs(ip.sub(zone.flat()).len() - 1200) < 1e-6, "ip dist");
        ok(Math.abs(exit.sub(zone.flat()).len() - 1500) < 1e-6, "exit dist");
        TacV far = new TacV(zone.x, 80, ip.z - 400);
        ok(GaDropRun.step(GaDropRun.INBOUND, far, zone, h, 1, true) == GaDropRun.INBOUND, "far of ip stays inbound");
        TacV atIp = new TacV(zone.x, 80, ip.z + 100);
        ok(GaDropRun.step(GaDropRun.INBOUND, atIp, zone, h, 1, true) == GaDropRun.RUN, "inside 300 of ip runs");
        TacV beforeExit = new TacV(zone.x, 80, exit.z - 50);
        ok(GaDropRun.step(GaDropRun.RUN, beforeExit, zone, h, 1, true) == GaDropRun.RUN, "before exit stays run");
        TacV pastExit = new TacV(zone.x, 80, exit.z + 10);
        ok(GaDropRun.step(GaDropRun.RUN, pastExit, zone, h, 1, true) == GaDropRun.EGRESS, "past exit egress");
        ok(GaDropRun.step(GaDropRun.EGRESS, pastExit, zone, h, 0, true) == GaDropRun.INBOUND, "passes 0 aboard returns");
        ok(GaDropRun.step(GaDropRun.EGRESS, pastExit, zone, h, 1, true) == GaDropRun.INBOUND, "passes 1 aboard returns");
        ok(GaDropRun.step(GaDropRun.EGRESS, pastExit, zone, h, 2, true) == GaDropRun.GONE, "passes 2 is gone");
        ok(GaDropRun.step(GaDropRun.EGRESS, zone, zone, h, 0, false) == GaDropRun.EGRESS, "empty egress not yet gone");
        TacV gone = new TacV(zone.x, 80, zone.z + 3000 + 1);
        ok(GaDropRun.step(GaDropRun.EGRESS, gone, zone, h, 0, false) == GaDropRun.GONE, "empty past gone dist");
        ok(GaDropRun.speed(GaDropRun.RUN, 55) <= 40, "run speed <= 40");
        ok(GaDropRun.speed(GaDropRun.INBOUND, 55) == 55, "inbound is cruise");
        ok(GaDropRun.agl(GaDropRun.RUN) >= 40 + 20, "run agl has margin over the 40 m door");
        if (fails > 0) { System.out.println(fails + " failed"); System.exit(1); }
        System.out.println("PASS drop run");
    }
}
"""

MUTANTS = [
    ("AirdropCatalog.java", "IP_DIST = 1200", "IP_DIST = 1100"),
    ("AirdropCatalog.java", "EXIT_DIST = 1500", "EXIT_DIST = 1400"),
    ("GaDropRun.java", "len() <= IP_GATE ? RUN", "len() > IP_GATE ? RUN"),
    ("GaDropRun.java", "dot(dir) >= 0 ? EGRESS", "dot(dir) < 0 ? EGRESS"),
    ("GaDropRun.java", "if (anyAboard) return INBOUND;", "if (!anyAboard) return INBOUND;"),
    ("AirdropCatalog.java", "DROP_SPEED = 35", "DROP_SPEED = 55"),
    ("AirdropCatalog.java", "DROP_AGL = 80", "DROP_AGL = 30"),
]


def javac(src: pathlib.Path, out: pathlib.Path) -> subprocess.CompletedProcess:
    files = [str(p) for p in src.rglob("*.java")]
    return subprocess.run(["javac", "--release", "17", "-encoding", "UTF-8", "-d", str(out), *files],
                          capture_output=True, text=True)


def run(cp: pathlib.Path) -> subprocess.CompletedProcess:
    return subprocess.run(["java", "-cp", str(cp), "com.yourname.radaraddon.ai.tac.DropRunChecks"],
                          capture_output=True, text=True)


def copy_tree(dst: pathlib.Path) -> None:
    for f in FILES:
        rel = f.relative_to(ROOT / "src/main/java")
        target = dst / rel
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy(f, target)


def main() -> int:
    with tempfile.TemporaryDirectory() as td:
        base = pathlib.Path(td)
        src = base / "src"
        out = base / "out"
        copy_tree(src)
        checks = src / "com/yourname/radaraddon/ai/tac/DropRunChecks.java"
        checks.write_text(CHECKS, encoding="utf-8")
        out.mkdir()
        c = javac(src, out)
        if c.returncode != 0:
            print(c.stdout)
            print(c.stderr)
            print("FAIL compile")
            return 1
        r = run(out)
        print(r.stdout, end="")
        if r.returncode != 0:
            print(r.stderr)
            return 1
        killed = 0
        for name, old, new in MUTANTS:
            msrc = base / "m" / name
            if msrc.exists():
                shutil.rmtree(base / "m")
            copy_tree(base / "m")
            (base / "m/com/yourname/radaraddon/ai/tac/DropRunChecks.java").write_text(CHECKS, encoding="utf-8")
            path = next((base / "m").rglob(name))
            text = path.read_text(encoding="utf-8")
            if old not in text:
                print("FAIL mutant anchor missing", name, old)
                return 1
            path.write_text(text.replace(old, new, 1), encoding="utf-8")
            mout = base / "mout"
            if mout.exists():
                shutil.rmtree(mout)
            mout.mkdir()
            mc = javac(base / "m", mout)
            if mc.returncode != 0:
                print("FAIL mutant did not compile", name)
                print(mc.stderr)
                return 1
            mr = run(mout)
            if mr.returncode == 0:
                print("FAIL mutant lived", name, old)
                return 1
            killed += 1
            print(f"killed {killed} {name}")
        # Baseline: the checks with no GaDropRun.
        bsrc = base / "base"
        copy_tree(bsrc)
        (bsrc / "com/yourname/radaraddon/ai/tac/GaDropRun.java").unlink()
        (bsrc / "com/yourname/radaraddon/ai/tac/DropRunChecks.java").write_text(CHECKS, encoding="utf-8")
        bout = base / "bout"
        bout.mkdir()
        bc = javac(bsrc, bout)
        print("--- baseline (no GaDropRun) ---")
        print(bc.stderr.strip())
        if bc.returncode == 0:
            print("FAIL baseline compiled")
            return 1
        print(f"PASS drop run, mutants killed {killed}")
        return 0


if __name__ == "__main__":
    sys.exit(main())
