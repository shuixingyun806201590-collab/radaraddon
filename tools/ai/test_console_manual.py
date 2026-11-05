#!/usr/bin/env python3
"""PL-008 in-game manual (console_manual item, ConsoleManualScreen) asset / data / language consistency.

  A  console_manual/data.json rows == the shipped templates (order, label, type, column, panel kind, wiring) -> a template
     change without re-running `art/radar_console/manual/build_manual.py --game` fails here.
  B  every shot texture exists with the declared size; marks only reference listed parts, lie inside the picture, only on
     their own surface (desk / slant), none on the overview; every part is numbered on at least one shot.
  C  operating animations (search / fc / ant): each has its `frames` PNGs of the declared size; step starts ascending
     inside the loop; one caption key pair per step (art/radar_console/manual/op_anim.py).
  D  every language key the screen builds (tabs, shots, kinds, use.<type>, part / core port names, procedures with the
     counts hard-coded in ConsoleManualScreen, troubles, animation phases) exists in zh_cn and en_us.
Static checks only; the GUI itself is "运行待验".
"""
import json
import re
import struct
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "src/main/resources"
ASSETS = RES / "assets/radaraddon"
SCREEN = ROOT / "src/main/java/com/yourname/radaraddon/client/console/ConsoleManualScreen.java"

fails = []
n = 0


def req(cond, msg):
    global n
    n += 1
    if not cond:
        fails.append(msg)


def png_size(p):
    with open(p, "rb") as f:
        head = f.read(24)
    if head[:8] != b"\x89PNG\r\n\x1a\n":
        return None
    return struct.unpack(">II", head[16:24])


def main():
    data = json.loads((ASSETS / "console_manual/data.json").read_text(encoding="utf-8"))
    langs = {l: json.loads((ASSETS / f"lang/{l}.json").read_text(encoding="utf-8")) for l in ("zh_cn", "en_us")}

    def key(k):
        for l, d in langs.items():
            req(k in d, f"{l} missing {k}")

    # ---- A rows vs templates
    want_ids = ["search_operator", "fire_control"]
    req([t["id"] for t in data["templates"]] == want_ids, "templates in screen order")
    for t in data["templates"]:
        tpl = json.loads((RES / f"data/radaraddon/console_templates/{t['id']}.json").read_text(encoding="utf-8"))
        blocks = {b["id"]: b for b in tpl["blocks"]}
        cols = sorted({abs(b["at"][0]) for b in tpl["blocks"]})
        req(len(t["rows"]) == len(tpl["parts"]), f"{t['id']}: {len(t['rows'])} rows vs {len(tpl['parts'])} parts (re-run build_manual.py --game)")
        for i, (r, p) in enumerate(zip(t["rows"], tpl["parts"]), 1):
            b = blocks[p["on"]]
            wires = []
            byid = {q["id"]: q for q in tpl["parts"]}
            for c in tpl["cables"]:
                for here, there, out in ((c["from"], c["to"], 1), (c["to"], c["from"], 0)):
                    pid, _, port = here.partition(".")
                    if pid != p["id"]:
                        continue
                    if there.startswith("core."):
                        wires.append([port, out, there[5:]])
                    else:  # part to part (FC-6 ANT CTL -> ANT): "@label|type|port"
                        oid, _, oport = there.partition(".")
                        wires.append([port, out, "@" + byid[oid].get("label", oid) + "|" + byid[oid]["type"] + "|" + oport])
            got = (r["n"], r["id"], r["label"], r["type"], r["col"], r["kind"], r["wires"])
            exp = (i, p["id"], p.get("label", p["id"]), p["type"], cols.index(abs(b["at"][0])) + 1, b["kind"], wires)
            req(got == exp, f"{t['id']} row {i}: {got} != template {exp} (stale export)")
        # ---- B shots
        keys = [s["key"] for s in t["shots"]]
        req(keys == ["desk", "slant", "overview"], f"{t['id']} shots {keys}")
        surface = {r["id"]: ("desk" if r["kind"] == "desk" else "slant") for r in t["rows"]}
        seen = set()
        for s in t["shots"]:
            png = ASSETS / s["tex"]
            req(png.is_file(), f"missing {s['tex']}")
            if png.is_file():
                req(png_size(png) == (s["w"], s["h"]), f"{s['tex']} size {png_size(png)} != {(s['w'], s['h'])}")
            if s["key"] == "overview":
                req(not s["marks"], f"{t['id']} overview has numbers")
            for pid, (x, y) in s["marks"].items():
                req(pid in surface, f"{t['id']} {s['key']}: mark for unknown part {pid}")
                req(0 < x < 100 and 0 < y < 100, f"{t['id']} {s['key']}: mark {pid} outside the picture")
                req(surface.get(pid) == s["key"], f"{t['id']} {s['key']}: {pid} belongs on {surface.get(pid)}")
                seen.add(pid)
        missing = [r["id"] for r in t["rows"] if r["id"] not in seen]
        req(not missing, f"{t['id']}: parts never numbered on any shot: {missing}")
        # ---- D per-row keys
        for r in t["rows"]:
            key(f"item.radaraddon.console_part_{r['type']}")
            key(f"console.manual.use.{r['type']}")
            key(f"console.manual.kind.{r['kind']}")
            for port, _out, core in r["wires"]:
                key(f"console.port.{'crt' if r['type'].startswith('crt_') else r['type']}.{port}")  # CRTs share the crt owner (ConsolePartPorts)
                if core.startswith("@"):
                    _lab, otype, oport = core[1:].split("|")
                    key(f"console.port.{'crt' if otype.startswith('crt_') else otype}.{oport}")
                else:
                    key(f"console.port.core.{core}")
        for s in t["shots"]:
            key(f"console.manual.shot.{s['key']}")
    # ---- C animation
    a = data["anim"]
    req(a["fps"] > 0 and a["w"] > 0 and a["h"] > 0, f"anim header {a}")
    req([s["id"] for s in a["scenarios"]] == ["search", "fc", "ant"], "operating animations search / fc / ant")
    for s in a["scenarios"]:
        ph = s["phases"]
        req(s["frames"] > 0 and ph == sorted(ph) and ph[0] == 0 and ph[-1] < s["frames"] / a["fps"], f"{s['id']} phases {ph}")
        req(f"console.manual.anim.{s['id']}.{len(ph)}" not in langs["zh_cn"], f"{s['id']}: more step captions than steps")
        for i in range(s["frames"]):
            p = ASSETS / f"textures/gui/console_manual/anim/{s['id']}_{i:02d}.png"
            req(p.is_file() and png_size(p) == (a["w"], a["h"]), f"frame {p.name} missing or wrong size")
        key(f"console.manual.anim.{s['id']}")
        for i in range(len(ph)):
            key(f"console.manual.anim.{s['id']}.{i}")
            key(f"console.manual.anim.{s['id']}.{i}.d")
    # ---- D screen keys (counts read from the Java source)
    src = SCREEN.read_text(encoding="utf-8")
    for t in re.findall(r'"([a-z]+)"', re.search(r"TABS = \{([^}]*)\}", src).group(1)):
        key(f"console.manual.tab.{t}")
    for sec, cnt in re.findall(r'\{"([a-z]+)", "(\d+)"\}', src):
        key(f"console.manual.proc.{sec}")
        for i in range(1, int(cnt) + 1):
            key(f"console.manual.proc.{sec}.{i}")
        req(f"console.manual.proc.{sec}.{int(cnt) + 1}" not in langs["zh_cn"], f"procedure {sec} has more lines than the screen shows")
    m = re.search(r"for \(int i = 1; i <= (\d+); i\+\+\) \{\s*procLines\.add\(new ConsoleManualLine\(Component\.translatable\(\"console\.manual\.trouble\.", src)
    req(m is not None, "trouble loop not found in the screen")
    if m:
        for i in range(1, int(m.group(1)) + 1):
            key(f"console.manual.trouble.{i}")
            key(f"console.manual.trouble.{i}.d")
    for k in ("console.manual.proc.trouble", "console.manual.place_fmt", "console.manual.no_wire", "console.manual.wire_out",
              "console.manual.wire_in", "console.manual.hint_parts", "console.manual.hint_overview", "console.manual.search.intro",
              "console.manual.fc.intro", "console.manual.anim.play", "console.manual.anim.pause", "console.manual.anim.note"):
        key(k)
    for k in re.findall(r'"(console\.manual\.[a-z_.]+)"', src):
        if not k.endswith("."):
            key(k)
    # Screen-field data types are top-level (project rule)
    req(not re.search(r"\n    (private |public |protected )?(static )?record ", src), "nested record in ConsoleManualScreen (Screen data must be top-level)")
    if fails:
        print("\n".join("FAIL " + f for f in fails[:40]))
        print(f"FAIL console manual {len(fails)}/{n}")
        sys.exit(1)
    print(f"PASS console manual {n} checks (rows = templates / textures / marks / frames / lang zh+en; GUI NOT_RUN)")


if __name__ == "__main__":
    main()
