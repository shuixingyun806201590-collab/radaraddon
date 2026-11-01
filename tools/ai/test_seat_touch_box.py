#!/usr/bin/env python3
"""Logs 11-01: VS "Collision box is too big … returning empty list" every 100 ticks per seated player (3252 lines).
Vanilla Player.aiStep unions the player box (world) with the Create seat box (VS shipyard). MixinPlayerShipSeatTouchBox
swaps such an absurd box for the unseated-player box. Checks: wiring, SRG names against the local 1.20.1 mappings
(skipped if the Gradle cache is absent), the box rule on the logged numbers, mutants. Compile/live NOT_RUN.
"""
import json, re, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/mixin/vs/MixinPlayerShipSeatTouchBox.java"
fails = 0


def check(ok, what):
    global fails
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        fails += 1


def rows(src):
    return [
        ('@ModifyArg(method = "m_8107_"' in src
         and "Lnet/minecraft/world/level/Level;m_45933_(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;" in src,
         "mixin: production target Player.aiStep (m_8107_) -> Level.getEntities(Entity,AABB) (m_45933_)"),
        ("index = 1" in src, "mixin: rewrites the AABB argument"),
        ("box.getXsize() <= RADAR_MAX_TOUCH_SPAN && box.getZsize() <= RADAR_MAX_TOUCH_SPAN" in src,
         "rule: a normal touch box passes through untouched"),
        ("getBoundingBox().inflate(1.0, 0.5, 1.0)" in src, "rule: absurd box -> vanilla unseated touch box"),
        ("import com.yourname" not in src, "mixin: no radaraddon reference"),
    ]


def sane(box, player, span=4096.0):
    (x0, y0, z0, x1, y1, z1) = box
    if x1 - x0 <= span and z1 - z0 <= span:
        return box
    px0, py0, pz0, px1, py1, pz1 = player
    return (px0 - 1, py0 - 0.5, pz0 - 1, px1 + 1, py1 + 0.5, pz1 + 1)


src = SRC.read_text(encoding="utf-8")
for ok, what in rows(src):
    check(ok, what)
cfg = json.loads((ROOT / "src/main/resources/mixins.radaraddon.json").read_text(encoding="utf-8"))
check("vs.MixinPlayerShipSeatTouchBox" in cfg.get("mixins", []), "mixin registered (common list)")

logged = (-2.5217031625e7, 93.80804147396711, -1654.562444228679, 6484.942090522498, 96.17499999701977, 1.2290056625e7)
player = (6484.34, 93.8, -1655.16, 6484.94, 95.6, -1654.56)
fixed = sane(logged, player)
check(fixed[3] - fixed[0] < 5 and fixed[5] - fixed[2] < 5, "rule: the logged 2.5e7-wide box becomes a 2.6-wide world box")
normal = (10, 64, 10, 13, 66, 13)
check(sane(normal, player) == normal, "rule: an ordinary seated box (same space) is unchanged")

tc = Path("/root/.gradle/caches/forge_gradle/mcp_repo/de/oceanlabs/mcp/mcp_config/1.20.1-20230612.114412/joined/rename/config/joined.tsrg")
cm = Path("/root/.gradle/caches/forge_gradle/minecraft_repo/versions/1.20.1/client_mappings.txt")
if tc.exists() and cm.exists():
    m = cm.read_text(encoding="utf-8")
    t = tc.read_text(encoding="utf-8")
    pl = re.search(r"^net\.minecraft\.world\.entity\.player\.Player -> (\S+):", m, re.M).group(1)
    eg = re.search(r"^net\.minecraft\.world\.level\.EntityGetter -> (\S+):", m, re.M).group(1)
    blk = lambda c: re.search(r"^" + re.escape(c) + r" [^\n]*\n((?:\t[^\n]*\n)*)", t, re.M).group(1)
    check(re.search(r"^\tb_ \(\)V m_8107_ ", blk(pl), re.M) is not None, "mappings: Player.aiStep = m_8107_")
    check(re.search(r"^\ta_ \(\S+\)Ljava/util/List; m_45933_ ", blk(eg), re.M) is not None,
          "mappings: EntityGetter.getEntities(Entity,AABB) = m_45933_")
else:
    print("SKIP mappings check (no local Gradle cache)")

mutants = {
    "no span guard": ("box.getXsize() <= RADAR_MAX_TOUCH_SPAN && box.getZsize() <= RADAR_MAX_TOUCH_SPAN", "false"),
    "wrong target": ("m_45933_", "m_6249_"),
}
for name, (a, b) in mutants.items():
    mm = src.replace(a, b, 1)
    check(mm != src and not all(ok for ok, _ in rows(mm)), f"mutant caught: {name}")

print(f"test_seat_touch_box: {'PASS' if not fails else 'FAIL'} ({fails} failed); compile/live NOT_RUN")
sys.exit(1 if fails else 0)
