#!/usr/bin/env python3
"""RP-1 r2 (user 11-10: "难点就是vs实体在动的时候能不能让玩家持续在绳上不被莫名其妙甩出去 而且服务器和单人本地不一样 不要出现
本地游戏没bug 多人服务器有bug"). A model of a player on a rappel rope under a moving, turning, climbing / descending VS
helicopter, run on the real RappelMath / RappelTrail / CraneRopeClimbMath through javac:

  client: sees the ship one way trip + VS interpolation (2 ticks, jitter 0-1) late; each tick the slide, the hold
          (HOLD), the follow from the rope's top (followTop with the helicopter's turn), the let-go check; VS 2.3's
          EntityDragger (end of tick: the ship's motion and turn again for 20 ticks after standing on it, then that
          motion x0.9 each tick) - on in the old code, cleared by RP-1 r2;
  server: gets the client's position one way trip later; the old check (the rope as it is now, drop <= 0.5) and the
          RP-1 r2 check (the rope as it hung over the player's round trip, RappelTrail; drop <= 0.5 + the rope's own
          drop over that time); the fall grace after a lag spike.

Shown: the old server check passes in single player (no round trip) and fails on a server - the "works locally, bugs
on the server" the user warned about; the new one passes everywhere; with the VS drag left on the player is thrown
about and turned twice as fast, cleared not; mutants caught. Source checks of the wiring (VS drag cleared on both sides,
trail on the server, render transform on the client, fall grace).
Run: python tools/ai/test_rappel_mp.py
"""
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
SRC = {k: (J / k).read_text(encoding="utf-8") for k in (
    "rappel/RappelMath.java", "rappel/RappelTrail.java", "crane/CraneRopeClimbMath.java")}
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

public final class MpHarness {
	static int fails;
	static void ok(boolean c, String m) { if (!c) { fails++; if (fails < 25) System.out.println("FAIL " + m); } }

	// ---- the helicopter (server time, ticks): moving along x at v a tick, swaying, climbing / descending, turning ----
	static double v, yawAmp, vyAmp, sway;
	static double[] shipPos(double t) { return new double[] {v * t + 2 * sway * Math.sin(0.05 * t), 32 + vyAmp * Math.sin(0.05 * t), 1.5 * sway * Math.sin(0.04 * t)}; }
	static double shipYaw(double t) { return yawAmp * Math.sin(0.02 * t); }                // radians, turning about +y
	static double[] rot(double[] p, double a) { double c = Math.cos(a), s = Math.sin(a); return new double[] {p[0] * c + p[2] * s, p[1], -p[0] * s + p[2] * c}; }
	static final double[] EYE = {0.5, 0.95, 2.5};                                           // the anchor's rope start (ship frame)
	static double[] top(double t) { double[] o = rot(EYE, shipYaw(t)), s = shipPos(t); return new double[] {s[0] + o[0], s[1] + o[1], s[2] + o[2]}; }
	static double len(double[] top) { return Math.min(RappelMath.MAX_LENGTH, top[1]); }      // flat ground at y 0
	static double heading(double t) { double[] x = rot(new double[] {1, 0, 0}, shipYaw(t)); return CraneRopeClimbMath.yawOf(x[0], x[2]); }
	/** where the ship's motion from time a to time b takes a world point p (rigid: VS EntityDragger's shipToWorld * prevWorldToShip) */
	static double[] carry(double[] p, double a, double b) {
		double[] sa = shipPos(a), sb = shipPos(b);
		double[] local = rot(new double[] {p[0] - sa[0], p[1] - sa[1], p[2] - sa[2]}, -shipYaw(a));
		double[] w = rot(local, shipYaw(b));
		return new double[] {sb[0] + w[0], sb[1] + w[1], sb[2] + w[2]};
	}

	static final class Run { int letGos; double maxOff, maxTurnErr, firstGrab; int serverOld, serverNew, serverTicks; double maxDrop; }

	/** The RP-1 r2 code: client on the render transform, VS drag cleared. */
	static Run run(double vv, double ya, double vya, int rttMs, boolean drag, long seed) {
		return run(vv, ya, vya, 1.0, rttMs, drag, false, seed);
	}

	/**
	 * rttMs: round trip; drag: VS EntityDragger left on; oldClient: the rope from the newest ship transform (no VS
	 * interpolation delay; RP-1 r1) - else from the render transform (2 ticks + jitter 0-1 behind); ticks 0..T, grab at G.
	 */
	static Run run(double vv, double ya, double vya, double sw, int rttMs, boolean drag, boolean oldClient, long seed) {
		v = vv; yawAmp = ya; vyAmp = vya; sway = sw;
		Random rnd = new Random(seed);
		int lat = (int) Math.ceil(rttMs / 2.0 / 50.0), T = 260, G = 40;
		int window = RappelMath.trailTicks(rttMs);
		RappelTrail trail = new RappelTrail();
		Run r = new Run();
		// client: the ship time it shows at each client tick (one way + VS interpolation 2 + jitter, never going back)
		double[] seen = new double[T + 1];
		double last = -1e9;
		for (int t = 0; t <= T; t++) { double s = t - lat - (oldClient ? 0 : 2 + (rnd.nextBoolean() ? 1 : 0)); last = Math.max(last, s); seen[t] = last; }
		// the player grabs at G: 0.3 from the rope, 5 under its top, having stood on the deck the tick before
		double[] c0 = top(seen[G]);
		double[] feet = {c0[0] + 0.3, c0[1] - 5, c0[2]};
		double view = heading(seen[G]);
		double[][] clientFeet = new double[T + 1][];
		int sinceStood = 1;
		double[] added = {0, 0, 0};
		double addedYaw = 0;
		boolean held = true;
		for (int t = G + 1; t <= T && held; t++) {
			double[] a0 = top(seen[t - 1]), a1 = top(seen[t]);
			double[] b0 = {a0[0], a0[1] - len(a0), a0[2]}, b1 = {a1[0], a1[1] - len(a1), a1[2]};
			// player tick: vanilla ladder 0.15 + the rappel slide, then the hold (against last tick's rope)
			feet[1] -= RappelMath.LADDER;
			feet[1] -= RappelMath.extraDrop(false, false, false, feet[1], b0[1]);
			feet[1] += RappelMath.hangLift(feet[1], b0[1]);
			double ox = feet[0] - a0[0], oz = feet[2] - a0[2];
			double[] h = CraneRopeClimbMath.hold(ox, oz);
			feet[0] += h[0]; feet[2] += h[1];
			// the anchor's tick: carried from the top, turned with the helicopter
			double dYaw = CraneRopeClimbMath.wrap(heading(seen[t]) - heading(seen[t - 1]));
			double[] d = RappelMath.followTop(a0, b0, a1, b1, feet, dYaw);
			feet[0] += d[0]; feet[1] += d[1]; feet[2] += d[2];
			view += dYaw;
			double dist = CraneRopeClimbMath.toPlayer(a1, b1, feet)[2];
			if (dist > CraneRopeClimbMath.LET_GO) { r.letGos++; held = false; }
			// end of the client tick: VS EntityDragger (old code) - stood on the ship within 20 ticks: the ship's motion again
			if (drag) {
				if (sinceStood < 20) {
					double[] p2 = carry(feet, seen[t - 1], seen[t]);
					added = new double[] {p2[0] - feet[0], p2[1] - feet[1], p2[2] - feet[2]};
					addedYaw = dYaw;
				} else {
					added = new double[] {added[0] * 0.9, added[1] * 0.9, added[2] * 0.9};
					addedYaw *= 0.9;
				}
				feet[0] += added[0]; feet[1] += added[1]; feet[2] += added[2];
				view += addedYaw;
				sinceStood++;
			}
			r.maxOff = Math.max(r.maxOff, CraneRopeClimbMath.toPlayer(a1, b1, feet)[2]);
			r.maxTurnErr = Math.max(r.maxTurnErr, Math.abs(CraneRopeClimbMath.wrap(view - heading(seen[t]))));
			clientFeet[t] = feet.clone();
			if (feet[1] < b1[1] + 2) break;   // near the ground: landing is another story
		}
		// server: its trail; the client's feet arrive one way trip later
		double[] prev = null;
		for (int t = 0; t <= T; t++) {
			double[] tp = top(t);
			trail.record(tp[0], tp[1], tp[2], len(tp));
			int ct = t - lat;
			if (ct <= G || ct > T || clientFeet[ct] == null) { prev = null; continue; }
			double[] p = clientFeet[ct];
			double nowD = CraneRopeClimbMath.toPlayer(tp, new double[] {tp[0], tp[1] - len(tp), tp[2]}, p)[2];
			double drop = prev == null ? 0 : prev[1] - p[1];
			boolean oldOn = nowD <= CraneRopeClimbMath.SERVER_NEAR && drop <= RappelMath.DROP + 1e-9;
			boolean newOn = trail.distance(p, window) <= CraneRopeClimbMath.SERVER_NEAR && drop <= RappelMath.DROP + trail.descent(window) + 1e-9;
			r.serverTicks++;
			if (oldOn) r.serverOld++;
			if (newOn) r.serverNew++;
			r.maxDrop = Math.max(r.maxDrop, drop);
			prev = p;
		}
		return r;
	}

	public static void main(String[] a) {
		int[] rtts = {0, 50, 100, 200, 400};
		double[] speeds = {0.0, 0.1, 0.3, 0.6, 1.0};        // blocks a tick: hover .. 20 blocks/s
		// 1. RP-1 r2: the client never lets go and stays within HOLD (plus a hair) of the rope, its view turns with the
		//    helicopter exactly; the server counts the player on the rope every tick - at every speed, turn and latency
		for (double sp : speeds) for (double ya : new double[] {0, 0.5}) for (double vya : new double[] {0, 6}) for (int rtt : rtts) for (long seed = 0; seed < 4; seed++) {
			String tag = "v " + sp + " yaw " + ya + " vy " + vya + " rtt " + rtt + " seed " + seed;
			Run r = run(sp, ya, vya, rtt, false, seed);
			ok(r.letGos == 0, tag + ": thrown off the rope");
			ok(r.maxOff <= CraneRopeClimbMath.HOLD + 0.05, tag + ": off the rope by " + r.maxOff);
			ok(r.maxTurnErr < 1e-6, tag + ": view not turned with the helicopter " + r.maxTurnErr);
			ok(r.serverTicks > 50 && r.serverNew == r.serverTicks, tag + ": server lost the player on " + (r.serverTicks - r.serverNew) + " of " + r.serverTicks + " ticks");
		}
		// 2. the RP-1 r1 code (newest transform, VS drag on, plain server check): single player (no round trip) fine with
		//    the helicopter flying level, a server (200 ms) loses the player most ticks - "works locally, bugs online"
		//    (VS drag off here, to show the round trip alone; the drag is item 3 and hurts single player too)
		Run sp0 = run(0.5, 0.5, 0, 1, 0, false, true, 1), mp = run(0.5, 0.5, 0, 1, 200, false, true, 1);
		ok(sp0.serverOld == sp0.serverTicks, "r1, single player: on the rope every tick " + sp0.serverOld + "/" + sp0.serverTicks);
		ok(mp.serverOld < mp.serverTicks * 0.5, "r1, server (200 ms, 10 blocks/s): lost the player most ticks " + mp.serverOld + "/" + mp.serverTicks);
		Run hover = run(0.0, 0, 0, 0, 200, true, true, 1);
		ok(hover.serverOld == hover.serverTicks, "r1, hovering dead still: fine on a server too " + hover.serverOld + "/" + hover.serverTicks);
		Run desc = run(0.0, 0, 6, 0, 0, true, true, 1);
		ok(desc.serverOld < desc.serverTicks, "r1, a helicopter coming down fast: lost even in single player (slide + its drop > 0.5) " + desc.serverOld + "/" + desc.serverTicks);
		// 3. VS's drag left on (r1): thrown about and turned twice as fast while it lasts
		Run dr = run(0.5, 0.5, 6, 1, 100, true, true, 1);
		ok(dr.maxOff > 0.45, "VS drag left on: thrown off the rope's line by " + dr.maxOff);
		ok(dr.maxTurnErr > 1.0, "VS drag left on: view turned twice " + dr.maxTurnErr);
		// 4. the round trip window and the fall grace
		ok(RappelMath.trailTicks(0) == 7 && RappelMath.trailTicks(100) == 9 && RappelMath.trailTicks(5000) == RappelTrail.TICKS
				&& RappelMath.trailTicks(-5) == 7, "4. window: round trip + interpolation and rounding, capped at the trail");
		ok(RappelMath.forgiveFall(100, 95) && RappelMath.forgiveFall(100, 90) && !RappelMath.forgiveFall(100, 89)
				&& !RappelMath.forgiveFall(100, Long.MIN_VALUE), "4. fall grace: 10 server ticks after the rope, not after");
		// a lag spike: 30 client ticks of sliding handed over in one server tick, landing in the batch, the player was on
		// the rope the server tick before: forgiven; a player who let go 2 s up: not
		ok(RappelMath.forgiveFall(5001, 5000), "4. lag spike landing forgiven");
		ok(!RappelMath.forgiveFall(5040, 5000), "4. let go 2 s before landing: not forgiven");
		RappelTrail tr = new RappelTrail();
		ok(tr.distance(new double[] {0, 0, 0}, 5) == Double.POSITIVE_INFINITY && tr.descent(5) == 0.0, "4. empty trail: nothing");
		for (int i = 0; i < 50; i++) tr.record(i, 30 - 0.2 * i, 0, 20);
		ok(tr.size() == RappelTrail.TICKS && Math.abs(tr.descent(10) - 0.2 * RappelTrail.SPAN) < 1e-9 && Math.abs(tr.descent(2) - 0.2) < 1e-9,
				"4. trail keeps 40 ticks; the rope's drop within 3 ticks (several transforms in one client tick)");
		ok(Math.abs(tr.distance(new double[] {49.0, 20, 0}, 1)) < 1e-9 && tr.distance(new double[] {40.0, 20, 0}, 1) > 8
				&& tr.distance(new double[] {40.0, 20, 0}, 12) < 1e-9, "4. distance over the newest records only");
		System.out.println("HARNESS fails=" + fails);
	}
}
"""

MUTATIONS = [
    ("window ignores the round trip", ("rappel/RappelMath.java", "return Math.min(RappelTrail.TICKS, rtt + INTERP_TICKS);",
                                       "return Math.min(RappelTrail.TICKS, INTERP_TICKS);")),
    ("trail checks the newest rope only", ("rappel/RappelTrail.java", "int n = Math.min(Math.max(1, ticks), count);\n\t\tfor (int k = 0; k < n; k++) {",
                                           "int n = Math.min(1, count);\n\t\tfor (int k = 0; k < n; k++) {")),
    ("no allowance for a descending helicopter", ("rappel/RappelTrail.java", "best = Math.max(best, y[j] - y[i]);", "best = Math.max(best, 0.0);")),
    ("no fall grace", ("rappel/RappelMath.java", "public static final int GRACE_TICKS = 10;", "public static final int GRACE_TICKS = 0;")),
]
# (the follow geometry's own mutants - no turn, held from the bottom - are test_rappel's)


def run(srcs):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        files = []
        for rel, text in dict(srcs, **{"rappel/MpHarness.java": HARNESS}).items():
            p = t / "com/yourname/radaraddon" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
            files.append(str(p))
        r = subprocess.run([javac, "-d", str(t / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-1200:]
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.rappel.MpHarness"],
                              capture_output=True, text=True, timeout=300).stdout


res = run(SRC)
if res is None:
    print("SKIP: no javac/java")
    sys.exit(0)
for line in res.splitlines()[:25]:
    if line.startswith("FAIL") or line.startswith("compile"):
        print("  harness", line)
check("HARNESS fails=0" in res, "the model on the real RappelMath / RappelTrail / CraneRopeClimbMath")
for name, (rel, old, new) in MUTATIONS:
    if SRC[rel].count(old) != 1:
        check(False, f"mutation anchor missing / not unique: {name}")
        continue
    out = run(dict(SRC, **{rel: SRC[rel].replace(old, new, 1)})) or ""
    check("HARNESS fails=0" not in out and "compile:" not in out, f"mutation caught: {name}" + (" (compile error)" if "compile:" in out else ""))
check("import net.minecraft" not in SRC["rappel/RappelTrail.java"] + SRC["rappel/RappelMath.java"], "RappelTrail / RappelMath stay pure")


def rd(rel):
    return (J / rel).read_text(encoding="utf-8")


def body(text, head):
    i = text.index(head)
    return text[i:text.index("\n\t}\n", i)]


# wiring: VS drag cleared on both sides while a rope holds the player
VR = rd("vs2/VS2ReflectionHelper.java")
cd = VR[VR.index("public static boolean clearEntityShipDrag(Entity e) {"):]
cd = cd[:cd.index("\n    }\n")]
check('"org.valkyrienskies.mod.common.util.IEntityDraggingInformationProvider"' in cd and '"getDraggingInformation"' in cd
      and 'getMethod("setLastShipStoodOn", Long.class)' in cd and '"setAddedMovementLastTick"' in cd and 'getMethod("setAddedYawRotLastTick", double.class)' in cd
      and "dragSetLastShip.invoke(info, (Object) null);" in cd and "dragSetAddedMove.invoke(info, new org.joml.Vector3d());" in cd
      and "dragSetAddedYaw.invoke(info, 0.0);" in cd, "5. VS EntityDraggingInformation: ship stood on, carried motion and turn cleared")
check("LOGGER.warn(" in cd and "catch (ClassNotFoundException ex)" in cd, "5. without VS: nothing; API missing: logged once (not swallowed)")
check("return VS2ReflectionHelper.clearEntityShipDrag(e);" in rd("vs2/VsPhysics.java"), "5. through VsPhysics (the VS rule)")
RC = rd("client/RappelClient.java")
pt = body(RC, "public static void onPlayerTick(TickEvent.PlayerTickEvent event) {")
check(pt.find("VsPhysics.clearShipDrag(p);") >= 0 and pt.find("VsPhysics.clearShipDrag(p);") < pt.find("if (!CraneRopeGrip.rappel()) {")
      and "!CraneRopeGrip.holding(p.getId(), p.level())" in pt, "5. client, tick END: any rope held (crane too) - VS drag cleared before VS drags at the end of the tick")
po = body(RC, "public static void posed(RappelAnchorBlockEntity a) {")
check(po.find("p.move(MoverType.SHULKER") < po.find("VsPhysics.clearShipDrag(p);"), "5. client, after the follow's move: cleared again")
CL = rd("crane/CraneRopeClimb.java")
ot = body(CL, "public static void onPlayerTick(TickEvent.PlayerTickEvent event) {")
check(re.search(r"if \(climbing\(sp\)\) \{\s*sp\.resetFallDistance\(\);\s*ground\(sp\);[^}]*VsPhysics\.clearShipDrag\(sp\);\s*ON_ROPE\.put\(sp, sp\.level\(\)\.getGameTime\(\)\);", ot) is not None,
      "5. server: on a rope - fall reset, fly kick reset, VS drag cleared, time noted")
fe = body(CL, "public static void onFall(net.minecraftforge.event.entity.living.LivingFallEvent event) {")
check("event.getEntity() instanceof ServerPlayer sp" in fe and "RappelMath.forgiveFall(sp.level().getGameTime()" in fe and "event.setCanceled(true);" in fe,
      "6. fall grace (lag spike) on the server")
rn = body(CL, "private static boolean rappelNear(Player p, @Nullable Double y0) {")
check("RappelMath.trailTicks(p instanceof ServerPlayer sp ? sp.latency : 0)" in rn and "a.trailDistance(feet, ticks) > CraneRopeClimbMath.SERVER_NEAR" in rn
      and "RappelMath.DROP + a.trailDescent(ticks)" in rn, "6. server: the rope as it hung over the player's round trip, drop allowance for a descending helicopter")
nr = body(CL, "public static CraneRopeSeg near(Player p) {")
check("if (s.rappel()) {\n\t\t\t\tcontinue;" in nr, "6. near(): rappel ropes go through the trail, not the rope as it is now")
cm = body(CL, "public static boolean climbing(Player p) {")
check("|| rappelNear(p, y0);" in cm and "CraneRopeClimbMath.SERVER_DROP" in cm, "6. climbing: crane ropes as before, rappel ropes by the trail")
check("ON_ROPE.clear();" in CL, "6. cleared when the server stops")
BE = rd("rappel/RappelAnchorBlockEntity.java")
tk = body(BE, "private void tick(Level level, BlockState state) {")
check("VsPhysics.pointToWorld(ship, local, client)" in tk and "VsPhysics.directionToWorld(ship, new Vec3(1.0, 0.0, 0.0), client)" in tk,
      "7. client: the rope where it is drawn (VS render transform), server: its one transform")
check("if (!client) {\n\t\t\ttrail.record(t.x, t.y, t.z, length);" in tk and "trail.clear();" in BE, "7. server records the trail; stowed clears it")
print(f"test_rappel_mp: {PASS} passed, {FAIL} failed")
raise SystemExit(1 if FAIL else 0)
