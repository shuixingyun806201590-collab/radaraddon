#!/usr/bin/env python3
"""PR-1 Radar Probe: offline checks (no Forge here; the mod itself is built with reobfJar on the Windows box).

  J  the probe's real Json builder (javac) writes valid JSON for awkward strings / NaN / nested raw values.
  S  probe_summary.py on a synthetic probe file: verdict counts, cancelled starts by listener, silent ends, HP unchanged.
  C  source contracts: records only (no setCanceled / no setAmount / no setImpactResult anywhere), server-only mods.toml,
     no import of radaraddon / VS / TAOV classes (reflection only), file IO only on the writer thread.
"""
import json
import re
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
P = ROOT / "tools/probe/radarprobe"
SRC = P / "src/main/java/com/radarprobe"
sys.path.insert(0, str(ROOT / "tools/ai"))
import probe_summary  # noqa: E402

results = []


def check(ok, name):
    results.append((bool(ok), name))


def j_test():
    h = """public class JT { public static void main(String[] a) {
      System.out.println(com.radarprobe.Json.of("impact").s("type", "q\\"uo\\\\te\\n\\u0001").n("t", 5).d("nan", Double.NaN)
        .xyz("pos", 1.234, Double.POSITIVE_INFINITY, -3).bool("c", true).raw("ships", "[1,2]")
        .s("z", null).raw("nbt", "{" + com.radarprobe.Json.quote("k\\"") + ":" + com.radarprobe.Json.quote("v") + "}"));
    }}"""
    with tempfile.TemporaryDirectory() as td:
        (Path(td) / "JT.java").write_text(h, encoding="utf-8")
        r = subprocess.run(["javac", "-d", td, str(SRC / "Json.java"), str(Path(td) / "JT.java")], capture_output=True, text=True)
        if r.returncode != 0:
            check(False, "J compiles: " + r.stderr[-300:])
            return
        out = subprocess.run(["java", "-cp", td, "JT"], capture_output=True, text=True).stdout.strip()
    try:
        o = json.loads(out)
        check(o["type"] == 'q"uo\\te\n\x01' and o["nan"] is None and o["pos"][1] is None and o["ships"] == [1, 2]
              and o["z"] is None and o["nbt"] == {'k"': "v"}, "J escapes, NaN -> null, raw values")
    except ValueError as e:
        check(False, f"J valid JSON: {e}: {out}")


def s_test():
    ev = [
        {"ev": "session", "earlyWarning": "0.1.5.4", "vs": "yes", "taov": "yes", "cbc": "yes", "config": "x"},
        {"ev": "explosion_start", "exploder": "radaraddon:r37m", "cancelled": True, "cancelledBy": "a_listener"},
        {"ev": "explosion_start", "exploder": "radaraddon:r37m", "cancelled": False, "cancelledBy": "none"},
        {"ev": "impact", "type": "radaraddon:agm", "hit": "block", "cancelled": True, "cancelledBy": "a_listener"},
        {"ev": "end", "type": "radaraddon:r37m", "verdict": "START_CANCELLED", "id": 1},
        {"ev": "end", "type": "radaraddon:r37m", "verdict": "BURST", "id": 2},
        {"ev": "end", "type": "radaraddon:agm", "verdict": "SILENT_END", "id": 3, "nbt": {"launch_ship": "7"}},
        {"ev": "taov_hp", "ship": 9, "before": 0.8, "after": 0.8, "taovAi": 1},
        {"ev": "taov_hp", "ship": 10, "before": 0.8, "after": 0.7, "taovAi": 1},
        {"ev": "log", "msg": "[terminal] declined reason=own_ship_blast:launch_voxel_2m_60t source=x"},
        {"ev": "mark", "text": "开火", "pos": [1, 2, 3]},
    ]
    with tempfile.TemporaryDirectory() as td:
        f = Path(td) / "p.jsonl"
        f.write_text("\n".join(json.dumps(e, ensure_ascii=False) for e in ev) + "\nnot json\n", encoding="utf-8")
        s = probe_summary.summary(probe_summary.load(str(f)))
    check("radaraddon:r37m: START_CANCELLED=1, BURST=1" in s or "radaraddon:r37m: BURST=1, START_CANCELLED=1" in s, "S verdicts per type")
    check("cancelled radaraddon:r37m by=a_listener: 1" in s, "S cancelled explosion starts by listener")
    check("#3 radaraddon:agm SILENT_END" in s, "S silent end listed")
    check("unchanged after hit 1" in s and "ship 9 hp 0.8 -> 0.8" in s, "S TAOV HP unchanged listed")
    check("reason=own_ship_blast" in s and "mark: 开火" in s, "S diagnostic lines grouped, marks shown")


def c_test():
    srcs = {p.name: p.read_text(encoding="utf-8") for p in SRC.glob("*.java")}
    allsrc = "\n".join(srcs.values())
    check(not re.search(r"setCanceled|setAmount|setImpactResult|discard\(|setPos\(|setDeltaMovement", allsrc),
          "C records only: no cancel / damage / entity change")
    check(not re.search(r"import com\.yourname|import org\.valkyrienskies|import com\.verr1", allsrc), "C no hard import of radaraddon / VS / TAOV")
    io = [n for n, s in srcs.items() if re.search(r"Files\.(newBufferedWriter|write|newOutputStream)", s)]
    check(set(io) <= {"ProbeWriter.java", "ProbeConfig.java"}, f"C file writes only in the writer thread / config load ({io})")
    toml = (P / "src/main/resources/META-INF/mods.toml").read_text(encoding="utf-8")
    check('displayTest="IGNORE_SERVER_VERSION"' in toml and 'modId="radarprobe"' in toml, "C server-only mods.toml (clients may join without it)")
    check("receiveCanceled = true" in srcs["ProbeEvents.java"] and srcs["ProbeEvents.java"].count("EventPriority.HIGHEST") >= 3,
          "C impact / start / hurt heard before and after everyone")
    check('resolve("radar")' in srcs["RadarProbe.java"], "C output folder <server>/radar")
    build = (P / "build.gradle").read_text(encoding="utf-8")
    check("1.20.1-47.2.0" in build and "official', version: '1.20.1'" in build, "C same Forge / mappings as the main project")
    check("tools/probe" not in (ROOT / "settings.gradle").read_text(encoding="utf-8"), "C not part of the main jar build")


j_test()
s_test()
c_test()
for ok, n in results:
    print(("PASS " if ok else "FAIL ") + n)
bad = sum(1 for ok, _ in results if not ok)
print(f"test_radar_probe: {'PASS' if bad == 0 else 'FAIL'} ({bad} failed); Forge build NOT_RUN")
sys.exit(1 if bad else 0)
