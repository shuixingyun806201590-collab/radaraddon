#!/usr/bin/env python3
"""User 11-18 (PA-3: "钢索在飞机里面没渲染，但是在伞兵出去后才渲染"): an NPC is hooked onto the cable only at the door
(NpcParachutes.hookAtDoor), so a jumper hooked up in the cabin had no line. client.StaticLineCabinHooks: a caller shows him
as hooked up in the cabin each frame, with a cabin block by him; his cable block is the nearest within LINE + 1 among the
loaded block entities; StaticLineCableRenderer draws a line from that block to his pack while the show is fresh.
  1  the registry on the comment-stripped source: top-level, client; loaded block entities only (no chunk loaded); the
     reach; looked up again when his block changes or after RELOOK; fresh for FRESH ticks; one cable block each;
  2  the renderer: the early return lets cabin hooks through; the line from this block's own span (the snap clamped to
     it) to the pack in the cable's frame, FAR kept; the same sagging line as a real hook;
  3  StaticLineClient: a cabin hook counts as hooked (the pack's stowed line hidden); cleared on logout with the rest;
  4  mutants, each must fail a check; 5  the PC-6 / PC-7 / reel / canopy-redraw tests unchanged still pass.
Run: python tools/ai/test_static_line_cabin.py
"""
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
REG, HOOK, R, CL = ("client/StaticLineCabinHooks.java", "client/StaticLineCabinHook.java", "client/StaticLineCableRenderer.java",
                    "client/StaticLineClient.java")


def code(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    text = re.sub(r"//[^\n]*", "", text)
    return re.sub(r"[ \t]+\n", "\n", text)


def body(text, sig):
    i = text.find(sig)
    if i < 0:
        return ""
    j = text.find("\n\t}\n", i)
    return text[i:j if j > 0 else len(text)]


def top_level(c):
    tops = re.findall(r"^(?:public |final |abstract )*(?:class|interface|record|enum) \w+", c, flags=re.M)
    nested = re.findall(r"^\s+(?:public |private |protected |static |final |abstract )*(?:class|interface|record|enum) \w+", c, flags=re.M)
    return len(tops) == 1 and not nested


def checks(S):
    reg, hk, rd, cl = (code(S[k]) for k in (REG, HOOK, R, CL))
    sh, on, nc = body(reg, "public static void show("), body(reg, "public static List<Integer> on("), body(reg, "static BlockPos nearestCable(")
    rr = body(rd, "public void render(")
    return {
        "1 top-level, client": top_level(reg) and top_level(hk) and "@OnlyIn(Dist.CLIENT)" in reg and "@OnlyIn(Dist.CLIENT)" in hk,
        "1 loaded block entities only, within LINE + 1": (
            "level.getChunkSource().getChunk(cx, cz, false)" in nc and "chunk.getBlockEntities().values()" in nc
            and "int r = (int) Math.ceil(StaticLineMath.LINE) + 1;" in nc and "if (d <= r && d < bestD) {" in nc),
        "1 looked up again on a new block or after RELOOK; fresh FRESH ticks": (
            "if (h == null || !h.near.equals(near) || now - h.lookedAt >= RELOOK) {" in sh and "h.shownAt = now;" in sh
            and "if (h.cable.equals(cable) && now - h.shownAt <= FRESH) {" in on
            and "return h != null && now - h.shownAt <= FRESH;" in body(reg, "public static boolean shown(")),
        "2 the early return lets cabin hooks through": (
            "java.util.List<Integer> cabin = StaticLineCabinHooks.on(pos, level.getGameTime());" in rr
            and "if (be.hooks().isEmpty() && be.trails().isEmpty() && cabin.isEmpty()) {\n\t\t\treturn;" in rr
            and rr.index("isLiveMinecraftLevel") < rr.index("StaticLineCabinHooks.on(")),
        "2 a line from this block's span to the pack (the cable's frame), FAR kept": (
            "for (int id : cabin) {" in rr and "pack = ship == null ? packW : VsPhysics.pointToLocal(ship, packW, true);" in rr
            and "Vec3 snap = be.at(StaticLineMath.snap(self + 0.1, self + 0.9, be.along(pack)));" in rr
            and rr.count("if (snap.distanceTo(pack) > StaticLineMath.FAR) {") == 2 and "line(vc, m, nm, snap, pack, down, origin, light);" in rr),
        "3 a cabin hook counts as hooked; cleared with the rest": (
            "return HOOKED.containsKey(id) || cabinHooked(id);" in cl and "StaticLineCabinHooks.shown(id, level.getGameTime())" in cl
            and "StaticLineCabinHooks.clear();" in body(cl, "public static void clear(")),
    }


MUTANTS = [
    ("never stale", REG, "if (h.cable.equals(cable) && now - h.shownAt <= FRESH) {", "if (h.cable.equals(cable)) {"),
    ("any distance", REG, "if (d <= r && d < bestD) {", "if (d < bestD) {"),
    ("loads chunks", REG, "level.getChunkSource().getChunk(cx, cz, false)", "level.getChunk(cx, cz)"),
    ("cabin hooks dropped by the early return", R, "if (be.hooks().isEmpty() && be.trails().isEmpty() && cabin.isEmpty()) {",
     "if (be.hooks().isEmpty() && be.trails().isEmpty()) {"),
    ("the whole cable, not this block", R, "Vec3 snap = be.at(StaticLineMath.snap(self + 0.1, self + 0.9, be.along(pack)));",
     "Vec3 snap = be.at(be.along(pack));"),
    ("the stowed line kept", CL, "return HOOKED.containsKey(id) || cabinHooked(id);", "return HOOKED.containsKey(id);"),
]


def main():
    S = {k: (J / k).read_text(encoding="utf-8") for k in (REG, HOOK, R, CL)}
    res = checks(S)
    caught = []
    for name, rel, a, b in MUTANTS:
        if S[rel].count(a) != 1:
            res[f"4 mutant anchor unique: {name} ({S[rel].count(a)})"] = False
            continue
        m = dict(S)
        m[rel] = S[rel].replace(a, b)
        caught.append(not all(checks(m).values()))
        if not caught[-1]:
            print("  mutant missed:", name)
    res[f"4 mutants caught {sum(caught)}/{len(MUTANTS)}"] = len(caught) == len(MUTANTS) and all(caught)
    for t, args in (("test_t5_static_line.py", []), ("test_static_line_freefall.py", []), ("test_pc7_npc_parachute.py", ["--quick"]),
                    ("test_static_line_reel.py", []), ("test_chute_skip_draw.py", [])):
        r = subprocess.run([sys.executable, str(ROOT / "tools/ai" / t), *args], capture_output=True, text=True, timeout=3000)
        last = (r.stdout.strip().splitlines() or ["?"])[-1]
        res[f"5 {t} unchanged passes ({last})"] = r.returncode == 0
    bad = [k for k, v in res.items() if not v]
    for k, v in res.items():
        print(("ok   " if v else "FAIL ") + k)
    print(f"{len(res) - len(bad)}/{len(res)} passed")
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
