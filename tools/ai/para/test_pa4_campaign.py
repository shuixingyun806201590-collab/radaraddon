#!/usr/bin/env python3
"""PA-4 C: compile the real CampaignAirdropRules and check wants / point / heading.

Five mutants must all fail.
"""
from __future__ import annotations

import pathlib
import shutil
import subprocess
import sys
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[3]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/campaign/CampaignAirdropRules.java"

CHECKS = r"""
package com.yourname.radaraddon.campaign;
public final class AirdropRuleChecks {
    static int fails;
    static void ok(boolean c, String m) { if (!c) { System.out.println("FAIL " + m); fails++; } }
    public static void main(String[] args) {
        ok(CampaignAirdropRules.wants(true, 1, false, true, true), "all true");
        ok(!CampaignAirdropRules.wants(false, 1, false, true, true), "not contested");
        ok(!CampaignAirdropRules.wants(true, 1, true, true, true), "already dropped");
        ok(!CampaignAirdropRules.wants(true, 1, false, false, true), "budget");
        ok(!CampaignAirdropRules.wants(true, 1, false, true, false), "no player");
        ok(!CampaignAirdropRules.wants(true, -1, false, true, true), "no wave");
        double[] p = CampaignAirdropRules.point(0, 0, 0, 300);
        ok(Math.abs(p[0]) < 1e-6 && Math.abs(p[1] - 150) < 1e-6, "point 150 toward the node");
        double[] back = CampaignAirdropRules.point(0, 0, 300, 0);
        ok(Math.abs(back[0] - 150) < 1e-6 && Math.abs(back[1]) < 1e-6, "point on the line");
        double h = CampaignAirdropRules.heading(0, 0, 0, 300);
        ok(Math.abs(h - Math.PI) < 1e-6 || Math.abs(h + Math.PI) < 1e-6, "heading from node to site");
        if (fails > 0) { System.out.println(fails + " failed"); System.exit(1); }
        System.out.println("PASS campaign rules");
    }
}
"""

MUTANTS = [
    ("return contested && wave >= 0 && !droppedThisWave && reinfReady && playersNear;",
     "return contested && wave >= 0 && droppedThisWave && reinfReady && playersNear;"),
    ("return contested && wave >= 0 && !droppedThisWave && reinfReady && playersNear;",
     "return contested && wave >= 0 && !droppedThisWave && reinfReady;"),
    ("return contested && wave >= 0 && !droppedThisWave && reinfReady && playersNear;",
     "return wave >= 0 && !droppedThisWave && reinfReady && playersNear;"),
    ("siteX + dx / len * OFFSET", "siteX + dx / len * 100"),
    ("return Math.atan2(siteX - nodeX, siteZ - nodeZ);", "return Math.atan2(nodeX - siteX, nodeZ - siteZ);"),
]


def main() -> int:
    with tempfile.TemporaryDirectory() as td:
        base = pathlib.Path(td)
        src = base / "src/com/yourname/radaraddon/campaign"
        src.mkdir(parents=True)
        text = SRC.read_text(encoding="utf-8")
        (src / "CampaignAirdropRules.java").write_text(text, encoding="utf-8")
        (src / "AirdropRuleChecks.java").write_text(CHECKS, encoding="utf-8")
        out = base / "out"
        out.mkdir()
        files = [str(p) for p in src.glob("*.java")]
        c = subprocess.run(["javac", "--release", "17", "-encoding", "UTF-8", "-d", str(out), *files],
                           capture_output=True, text=True)
        if c.returncode != 0:
            print(c.stderr)
            return 1
        r = subprocess.run(["java", "-cp", str(out), "com.yourname.radaraddon.campaign.AirdropRuleChecks"],
                           capture_output=True, text=True)
        print(r.stdout, end="")
        if r.returncode != 0:
            print(r.stderr)
            return 1
        killed = 0
        for i, (old, new) in enumerate(MUTANTS):
            msrc = base / f"m{i}/com/yourname/radaraddon/campaign"
            msrc.mkdir(parents=True)
            mutated = text.replace(old, new, 1)
            if mutated == text:
                print("FAIL anchor", i)
                return 1
            (msrc / "CampaignAirdropRules.java").write_text(mutated, encoding="utf-8")
            (msrc / "AirdropRuleChecks.java").write_text(CHECKS, encoding="utf-8")
            mout = base / f"o{i}"
            mout.mkdir()
            mc = subprocess.run(["javac", "--release", "17", "-encoding", "UTF-8", "-d", str(mout),
                                 *src.glob("*.java"), *(msrc.glob("*.java"))], capture_output=True, text=True)
            # compile only the mutant sources, not mixed with the original
            shutil.rmtree(mout)
            mout.mkdir()
            mc = subprocess.run(["javac", "--release", "17", "-encoding", "UTF-8", "-d", str(mout),
                                 *[str(p) for p in msrc.glob("*.java")]], capture_output=True, text=True)
            if mc.returncode != 0:
                print("FAIL mutant compile", i, mc.stderr)
                return 1
            mr = subprocess.run(["java", "-cp", str(mout), "com.yourname.radaraddon.campaign.AirdropRuleChecks"],
                                capture_output=True, text=True)
            if mr.returncode == 0:
                print("FAIL mutant lived", i)
                return 1
            killed += 1
            print(f"killed {killed}")
        print(f"PASS campaign rules, mutants killed {killed}")
        return 0


if __name__ == "__main__":
    sys.exit(main())
