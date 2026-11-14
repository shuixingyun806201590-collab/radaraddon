#!/usr/bin/env python3
"""RP-1 r3 (user 11-14 "我玩家在顶端时无法W向前走上飞机只能挂在那"): climbing off at the top of a rappel rope.

The anchor hangs under a beam outside the door: at the rope's top the head meets the anchor while the feet are still
about a block under the sill, and the rope pulled the player back to its line every tick, so forward only pushed into the
hull. Now (RappelMath.topOut) at the top, forward held, with something ahead, there is no pull back: still on the rope
(vanilla ladder), the player presses against the hull, rises past the anchor under the beam and steps onto the deck;
standing there off the line lets go. The server keeps them "on the rope" meanwhile (RappelTrail.nearTop).
Checks: the real RappelMath / RappelTrail / CraneRopeClimbMath through javac; a block-world model of the climb (ladder
rise 0.2 a tick while pushing forward, 0.1 a tick across, collisions with the hull, the beam and the anchor) - before:
never aboard, after: standing on the deck and let go; facing open air, mid-rope, or without forward: as before; mutants;
source checks of the client, server and pinned strings.
Run: python tools/ai/test_rappel_topout.py
"""
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
SRC = {"rappel/RappelMath": (J / "rappel/RappelMath.java").read_text(encoding="utf-8"),
       "rappel/RappelTrail": (J / "rappel/RappelTrail.java").read_text(encoding="utf-8"),
       "crane/CraneRopeClimbMath": (J / "crane/CraneRopeClimbMath.java").read_text(encoding="utf-8")}
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


HARNESS = r"""
package com.yourname.radaraddon.rappel;
import com.yourname.radaraddon.crane.CraneRopeClimbMath;
import java.util.*;
public class TopOutHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
    // the scene (x across, y up; z ignored): cabin floor top at y 10 for x < 0 (a hull block under it), the door 2 high
    // over it, a beam at y 12..13 from the cabin out to x 2, the anchor block (its body x 1.125..1.875) at y 11..12 under the
    // beam's end, the rope from its underside (y 10.95) at x 1.5
    static double[][] BOXES = {{-4, 9, 0, 10}, {-4, 12, 2, 13}, {1.125, 11, 1.875, 12}, {-4, 10, -3, 12}};
    static final double W = 0.3, H = 1.8, TOP = 10.95, ROPE = 1.5;
    static boolean hit(double x, double y) {
        for (double[] b : BOXES) if (x - W < b[2] && x + W > b[0] && y < b[3] && y + H > b[1]) return true;
        return false;
    }
    /** As RappelClient.toppingOut: a hull at knee or waist height ahead, or a floor ahead (probed down from waist height). */
    static boolean ahead(double x, double y, double dir) {
        double reach = W + RappelMath.TOP_AHEAD;
        for (double up : new double[] {0.3, 1.0}) for (double d = 0; d <= reach; d += 0.02) {
            double px = x + dir * d, py = y + up;
            for (double[] b : BOXES) if (px > b[0] && px < b[2] && py > b[1] && py < b[3]) return true; }
        for (double d = W + 0.3; d <= reach + 1e-6; d += 0.45) for (double py = y + 1.2; py >= y - 0.6; py -= 0.02) {
            double px = x + dir * d;
            for (double[] b : BOXES) if (px > b[0] && px < b[2] && py > b[1] && py < b[3]) return true; }
        return false;
    }
    /** {aboard, x, y, held}: ticks of forward (dir -1 = toward the door) from hanging at the top, old or new rule. */
    static double[] climb(boolean fixed, double dir, double x0, double y0, int ticks, boolean forward) {
        double x = x0, y = y0; boolean held = true, onGround = false;
        for (int t = 0; t < ticks && held; t++) {
            double nx = forward ? x + dir * 0.1 : x;
            boolean blocked = forward && hit(nx, y);
            if (!blocked) x = nx;
            if (forward && !hit(x, y + 0.2)) y += 0.2;                   // forward on the rope climbs (the ladder mixin)
            else if (forward) { double lo = y, hi = y + 0.2; for (int k = 0; k < 30; k++) { double m = (lo + hi) / 2; if (hit(x, m)) hi = m; else lo = m; } y = lo; }
            // not forward: the ladder holds (no slide in this model)
            onGround = false;
            for (double[] b : BOXES) if (x - W < b[2] && x + W > b[0] && Math.abs(y - b[3]) < 1e-6) onGround = true;
            if (!onGround && hit(x, y - 0.05) == false) {
                // standing check above failed: look for a top just under the feet
                for (double[] b : BOXES) if (x - W < b[2] && x + W > b[0] && y >= b[3] && y - b[3] < 0.2 && !forward) { y = b[3]; onGround = true; }
            }
            double off = Math.abs(x - ROPE), head = y + H;
            boolean top = fixed && RappelMath.topOut(forward, head, TOP, ahead(x, y, dir));
            if (top) {
                if (RappelMath.topRelease(onGround, floorUnder(x, y), off)) held = false;
                else { double[] r = RappelMath.topHold(x - ROPE, 0.0); x += r[0]; maxOff = Math.max(maxOff, Math.abs(x - ROPE)); }
            } else {
                if (onGround && !forward) held = false;
                double[] h = CraneRopeClimbMath.hold(x - ROPE, 0.0);
                x += h[0];
            }
            if (off > (fixed ? Math.max(CraneRopeClimbMath.LET_GO, RappelMath.letGo(head, TOP)) : CraneRopeClimbMath.LET_GO)) held = false;
        }
        if (!held) for (int t = 0; t < 400 && !hit(x, y - 0.01); t++) y -= 0.01;      // let go: falls onto what is under
        boolean aboard = x - W < 0.0 && Math.abs(y - 10.0) < 0.02;
        return new double[] {aboard ? 1 : 0, x, y, held ? 1 : 0, maxOff};
    }
    static double maxOff = 0;
    /** As RappelClient.floorUnder: terrain or a ship within TOP_FLOOR under the feet (the body's centre). */
    static boolean floorUnder(double x, double y) {
        for (double[] b : BOXES) if (x > b[0] && x < b[2] && b[3] <= y + 0.05 && b[3] >= y - RappelMath.TOP_FLOOR) return true;
        return false;
    }
    public static void main(String[] a) {
        // truth tables
        ok(RappelMath.atTop(10.95, 10.95) && RappelMath.atTop(10.4, 10.95) && !RappelMath.atTop(10.3, 10.95) && RappelMath.atTop(12.5, 10.95), "T1 atTop: the head within 0.6 of the top or above");
        ok(RappelMath.topOut(true, 10.9, 10.95, true) && !RappelMath.topOut(false, 10.9, 10.95, true) && !RappelMath.topOut(true, 10.9, 10.95, false)
                && !RappelMath.topOut(true, 9.0, 10.95, true), "T1 topOut: forward, at the top, something ahead");
        ok(RappelMath.TOP_REACH == 2.0 && RappelMath.TOP_AHEAD == 1.7 && RappelMath.TOP_FLOOR == 0.6, "T1 a deck up to 2 blocks from the rope, seen 1.7 past the body, let go over a floor within 0.6");
        ok(RappelMath.letGo(10.9, 10.95) == RappelMath.TOP_REACH + 0.2 && RappelMath.letGo(8.0, 10.95) == CraneRopeClimbMath.LET_GO, "T1 letGo: the reach at the top, LET_GO elsewhere");
        // hanging at the top: head against the anchor's underside, held 0.3 from the rope toward the door
        double y0 = TOP - H, x0 = ROPE - CraneRopeClimbMath.HOLD;
        double[] before = climb(false, -1, x0, y0, 200, true), after = climb(true, -1, x0, y0, 200, true);
        ok(before[0] == 0 && before[3] == 1 && before[2] < 9.3, "T2 before: forward at the top never gets aboard (" + Arrays.toString(before) + ")");
        ok(after[0] == 1 && after[3] == 0, "T2 after: standing on the cabin floor, let go (" + Arrays.toString(after) + ")");
        // the deck's edge 2.25 from the rope: seen ahead, just out of reach - held at the reach, not carried on past the
        // grip's limit (where the rope would let go over the gap)
        double[][] keep = BOXES;
        BOXES = new double[][] {{-4, 9, ROPE - 2.25, 10}, {-4, 12, 2, 13}, {1.125, 11, 1.875, 12}}; maxOff = 0;
        double[] far = climb(true, -1, x0, y0, 300, true);
        ok(far[3] == 1 && maxOff > 1.5 && maxOff <= RappelMath.TOP_REACH + 0.11, "T2 deck out of reach: held at the reach (" + maxOff + "), not dropped short of it (" + Arrays.toString(far) + ")");
        BOXES = keep;
        double[] away = climb(true, 1, ROPE + CraneRopeClimbMath.HOLD, y0, 200, true);
        ok(away[3] == 1 && Math.abs(away[1] - ROPE) <= CraneRopeClimbMath.HOLD + 0.11, "T3 facing open air: nothing ahead, kept on the rope's line (" + Arrays.toString(away) + ")");
        double[] mid = climb(true, -1, x0, 4.0, 10, true);
        ok(mid[3] == 1 && Math.abs(mid[1] - ROPE) <= CraneRopeClimbMath.HOLD + 0.11, "T3 mid-rope: climbing as before, no leaving the line (" + Arrays.toString(mid) + ")");
        double[] still = climb(true, -1, x0, y0, 40, false);
        ok(still[3] == 1 && Math.abs(still[1] - x0) < 1e-9, "T3 no forward at the top: hanging as before");
        // the server: on the rope while climbing off at the top
        RappelTrail tr = new RappelTrail(); tr.record(1.5, 10.95, 0.5, 9.0);
        ok(tr.nearTop(new double[] {0.4, 9.5, 0.5}, 1.8, 1), "T4 server: off the line by 1.1 at the top - still on the rope");
        ok(tr.nearTop(new double[] {-0.5, 10.0, 0.5}, 1.8, 1), "T4 server: 2.0 off the line at the top - still on the rope");
        ok(!tr.nearTop(new double[] {-0.9, 10.0, 0.5}, 1.8, 1), "T4 server: 2.4 off the line - not");
        ok(!tr.nearTop(new double[] {1.0, 5.0, 0.5}, 1.8, 1), "T4 server: mid-rope off the line - not (the plain 0.75 rule)");
        ok(!tr.nearTop(new double[] {1.0, 13.0, 0.5}, 1.8, 1), "T4 server: more than a body above the top - not");
        RappelTrail none = new RappelTrail();
        ok(!none.nearTop(new double[] {1.5, 9.2, 0.5}, 1.8, 5), "T4 server: no rope recorded - not");
        System.out.println("HARNESS fails=" + fails);
    }
}
"""

MUTANTS = [
    ("rappel/RappelMath", "no head check", "return headY >= topY - TOP_NEAR;", "return true;"),
    ("rappel/RappelMath", "nothing ahead needed", "return forward && somethingAhead && atTop(headY, topY);", "return forward && atTop(headY, topY);"),
    ("rappel/RappelMath", "grip not widened at the top", "return atTop(headY, topY) ? TOP_REACH + 0.2 : com.yourname.radaraddon.crane.CraneRopeClimbMath.LET_GO;",
     "return com.yourname.radaraddon.crane.CraneRopeClimbMath.LET_GO;"),
    ("rappel/RappelMath", "let go anywhere off the line", "return (onGround || floorUnder) && off > com.yourname.radaraddon.crane.CraneRopeClimbMath.HOLD;",
     "return off > com.yourname.radaraddon.crane.CraneRopeClimbMath.HOLD;"),
    ("rappel/RappelMath", "no reach limit", "if (l <= TOP_REACH || l < 1e-9) {", "if (true) {"),
    ("rappel/RappelTrail", "server reach unlimited", "if (dx * dx + dz * dz <= reach * reach) {", "if (true) {"),
    ("rappel/RappelTrail", "server any height", "if (len[i] <= 0.0 || !RappelMath.atTop(feet[1] + height, y[i]) || feet[1] > y[i] + height) {",
     "if (len[i] <= 0.0) {"),
]


def run(srcs):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        files = []
        for rel, text in srcs.items():
            f = t / "com/yourname/radaraddon" / f"{rel}.java"
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(text, encoding="utf-8")
            files.append(str(f))
        h = t / "com/yourname/radaraddon/rappel/TopOutHarness.java"
        h.write_text(HARNESS, encoding="utf-8")
        files.append(str(h))
        r = subprocess.run([javac, "-d", str(t / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-1200:]
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.rappel.TopOutHarness"], capture_output=True, text=True, timeout=120).stdout


out = run(SRC)
if out is None:
    print("NOT RUN: no javac/java - this is not a pass")
    sys.exit(2)
for ln in out.splitlines():
    if ln.startswith("FAIL") or ln.startswith("compile"):
        print("  harness", ln[:300])
check("HARNESS fails=0" in out, "the climb-off rules and the block-world climb on the real classes")
for rel, name, old, new in MUTANTS:
    if SRC[rel].count(old) != 1:
        check(False, f"mutation anchor missing / not unique: {name}")
        continue
    o = run({**SRC, rel: SRC[rel].replace(old, new, 1)}) or ""
    caught = "HARNESS fails=0" not in o and "compile:" not in o
    first = next((ln for ln in o.splitlines() if ln.startswith("FAIL")), o[:120])
    print(f"  mutant {'caught' if caught else 'SURVIVED'}: {name}  <- {first[:140]}")
    check(caught, f"mutation caught: {name}")

CC = (J / "client/CraneRopeClimbClient.java").read_text(encoding="utf-8")
RC = (J / "client/RappelClient.java").read_text(encoding="utf-8")
CR = (J / "crane/CraneRopeClimb.java").read_text(encoding="utf-8")
af = CC[CC.index("private static void after(LocalPlayer p) {"):]
check(af.index("if (CraneRopeGrip.rappel() && RappelClient.toppingOut(p, top)) {") < af.index("double[] h = CraneRopeClimbMath.hold(ox, oz);")
      and "RappelMath.topRelease(p.onGround(), RappelClient.floorUnder(p), off)" in af and "RappelMath.topHold(ox, oz)" in af,
      "C1 client: at a rappel rope's top no pull back to the line; let go over something to stand on; never past the reach (crane ropes untouched)")
tp = RC[RC.index("public static boolean toppingOut(LocalPlayer p, Vec3 top) {"):]
check("WorldShipRayClip.clip(p.level(), from, from.add(f.scale(reach)), -1L)" in tp and "new double[] {0.3, 1.0}" in tp
      and "WorldShipRayClip.clip(p.level(), from, from.add(0.0, -1.8, 0.0), -1L)" in tp and "add(0.0, 1.2, 0.0)" in tp
      and "return RappelMath.topOut(forward, head, top.y, ahead);" in tp, "C2 client: something ahead = terrain or any ship at knee or waist height, or a floor ahead")
po = RC[RC.index("public static void posed(RappelAnchorBlockEntity a) {"):]
check("Math.max(CraneRopeClimbMath.LET_GO, RappelMath.letGo(p.getY() + p.getBbHeight(), s.top.y))" in po, "C3 the grip holds through the reach at the top")
check("|| a.trailDistance(feet, ticks) > CraneRopeClimbMath.SERVER_NEAR && !a.trailTop(feet, p.getBbHeight(), ticks)) {" in CR,
      "C4 server: still on the rope while climbing off at the top (no fly kick, no fall)")
check("import net.minecraft" not in SRC["rappel/RappelMath"] and "import net.minecraft" not in SRC["rappel/RappelTrail"], "C5 the math stays pure")
print(f"{PASS}/{PASS + FAIL} passed")
sys.exit(1 if FAIL else 0)
