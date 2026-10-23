#!/usr/bin/env python3
"""Stronghold contest HUD (user 10-23: "先做动画就行"): static wiring checks for the animation-only client side.

- ContestHud / ContestSlot / ContestIncoming / ContestHudDemo are top-level and hold no inner types (render/tick path);
- the overlay is registered between the stronghold panel and the kill notice, and cleared on logout;
- the stronghold panel steps aside while the contest wave bar (H2) is up;
- the four elements and their key beats are in the code (banner hold, 3 blinks, +extension, fold timers, edge colours);
- /contesthud demo exists and drives only the public data calls; the preview page exists.
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
CLI = ROOT / "src/main/java/com/yourname/radaraddon/campaign/client"
FAILS = []


def check(ok, name):
    print(("PASS " if ok else "FAIL ") + name)
    if not ok:
        FAILS.append(name)


def src(name):
    return (CLI / name).read_text(encoding="utf-8")


hud, demo = src("ContestHud.java"), src("ContestHudDemo.java")
for name in ["ContestHud.java", "ContestSlot.java", "ContestIncoming.java", "ContestHudDemo.java"]:
    body = src(name)
    tops = re.findall(r"^(?:public |final )*(?:final )?class (\w+)", body, re.M)
    inner = re.findall(r"^\s+(?:public |private |protected |static |final )*(?:class|record|interface|enum) \w+", body, re.M)
    check(len(tops) == 1 and not inner, f"{name} is one top-level class without inner types")

events = src("CampaignThreatHudEvents.java")
order = [events.find('"campaign_front"'), events.find('"campaign_contest"'), events.find('"campaign_kill"')]
check(all(i >= 0 for i in order) and order == sorted(order), "overlay registered between the stronghold panel and the kill notice")
check("ContestHud.clear()" in src("CampaignThreatHudLogout.java"), "contest HUD cleared on logout")
check("if(ContestHud.active())return;" in src("CampaignFrontHud.java"), "stronghold panel steps aside for the wave bar")
check("CampaignFrontHud.bottom = Math.max(CampaignFrontHud.bottom, bottom)" in hud, "kill notice stacks below the contest HUD")

beats = {
    "H1 banner slides in, holds 3 s, slides out": ["seg(t, 0, .38)", "seg(t, 3.35, 3.72)", "争夺开始", "第 1 波"],
    "H2 five cells, new one blinks 3 times": ["i < 5", "bt / .15", "bt < .9"],
    "H2 extension jumps and floats +time": ['"+" + clock(extendBy)', "1.45 - .45"],
    "H2 red in the last 30 s, compact after 8 s": ["remain < 30", "seg(now - lastChange, 8, 8.6)"],
    "H3 silhouettes, cooldown ring, slide-in, fold after 10 s": ["icon(c, s.kind, now)", "arc(cx, cy, 5.2", "slide(s, now)", "seg(now - slotsChange, 10, 10.5)"],
    "H4 edge chevron, colours per kind, transport chime": ["kx = ", "RED : yel ? YEL : INK", "NOTE_BLOCK_BIT", "INC_NAMES"],
}
for name, needles in beats.items():
    check(all(n in hud for n in needles), name)

check('literal("contesthud")' in demo and 'literal("demo")' in demo and 'literal("stop")' in demo, "/contesthud demo | stop")
check(not re.search(r"ContestHud\.(AIR|BOMB|INCOMING)", demo), "demo drives only the public data calls")
check((ROOT / "docs/ai/previews/campaign-contest-hud.html").exists(), "preview page present")

print("ALL PASS" if not FAILS else f"{len(FAILS)} FAILED")
sys.exit(1 if FAILS else 0)
