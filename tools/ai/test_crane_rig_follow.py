#!/usr/bin/env python3
"""RIG-S2 (user 11-10 "跟着走呗"): the client's crane joints follow the server's progress. RIG-S1 evidence: the user's
dedicated server ran at TPS 12 (spark 4uorewmQQ7); the client stepped its servos at 20 Hz on its own, ran ahead of the
server between joint packets (every 40 server ticks while moving) and was pulled back at each one ("伸缩臂来回抽搐").

The real CraneRigServo / CraneRigFollow through javac against a simulated server (the same servo stepping at TPS 10 /
12 / 20, packets on a command, every 40 server ticks while moving and when it stops, latency with jitter), the client at
20 Hz: no backward step over a full extension / retraction / slew past +-180 (the old free-running client is shown to
jump back), a stall mid-extension is not overshot, the shown joint never leads the last packet by more than 40 server
ticks of travel, the pace is measured. Mutants must be caught. Source checks of the block entity wiring.
Run: python tools/ai/test_crane_rig_follow.py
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
    "crane/rig/CraneRigServo.java",
    "crane/rig/CraneRigFollow.java",
    "crane/rig/CraneRigMath.java",
    "crane/rig/CraneRigLayout.java",
    "crane/CraneHoistMath.java",
    "crane/TelescopicBoomMath.java",
)}
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


HARNESS = r"""
package com.yourname.radaraddon.crane.rig;

import java.util.*;

public final class FollowHarness {
	static int fails;
	static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }

	static final int SLIDE = 1, SLEW = 0;

	// one packet as the server sent it
	static final class Pkt { double arrive; long gt; CraneRigServo s; Pkt(double a, long g, CraneRigServo s) { arrive = a; gt = g; this.s = s; } }

	/** Results of one run: per phase the worst backward step (blocks / degrees), stall overshoot, lead past the cap. */
	static final class Res { double back, backSlew, over, lead, endA, endB, endC, stallAt = Double.NaN, paceAfterA, lagSlide, lagSlew, endSlew; }

	/**
	 * Server at {@code tps}, one-way latency {@code lat} s with jitter +-{@code jit}; slide speed {@code v} blocks/s.
	 * Phase A: slide 0 -> 8 and slew +400 deg at 25 deg/s; phase B: slide back to 0; phase C: slide out again, the
	 * server stalls it where the next step would pass {@code stall} (NaN: no stall). {@code old}: the client steps on
	 * its own at 20 Hz (before RIG-S2).
	 */
	static Res run(double tps, double lat, double jit, double v, double stall, long seed, boolean old) {
		return run(tps, lat, jit, v, stall, seed, old, 0.0);
	}

	/** {@code spike}: the server stops ticking this long (s), 2 s into phase A (a lag spike; the user's max was 1.7 s). */
	static Res run(double tps, double lat, double jit, double v, double stall, long seed, boolean old, double spike) {
		CraneRigFollow.resetPace();
		Random rnd = new Random(seed);
		int[] kinds = {CraneRigLayout.ROOT, CraneRigLayout.SLIDE};
		CraneRigServo srv = new CraneRigServo(kinds, new int[] {1, 8});
		srv.setSpeed(SLIDE, v);
		srv.setSpeed(SLEW, 25.0); // 50 deg per packet interval: +-180 is crossed between packets
		List<Pkt> q = new ArrayList<>();
		double[] lastArrive = {0};
		long[] gt = {0};
		double[] st = {0};
		Runnable send = () -> {
			double a = Math.max(lastArrive[0], st[0] + lat + (rnd.nextDouble() * 2 - 1) * jit);
			lastArrive[0] = a;
			q.add(new Pkt(a, gt[0], srv.copy()));
		};
		// server timeline
		srv.setTarget(SLIDE, 8);
		srv.setTarget(SLEW, 400);
		send.run();
		int phase = 0, age = 0;
		boolean was = true;
		double idleSince = -1;
		double[] phaseStart = new double[3];
		List<double[]> timeline = new ArrayList<>();
		boolean spiked = false;
		double cmdAt = -1;
		while (st[0] < 400) {
			st[0] += 1.0 / tps;
			if (spike > 0 && !spiked && st[0] > 2.0) {
				spiked = true;
				st[0] += spike;
				cmdAt = st[0] + 0.3;
			}
			if (cmdAt > 0 && st[0] >= cmdAt) {
				// a command mid-move right after the spike (BE.commanded: packet now, age 0) - its values are behind
				// where the prediction ran to during the spike
				cmdAt = -1;
				srv.setSpeed(SLIDE, v);
				age = 0;
				send.run();
			}
			gt[0]++;
			if (phase == 2 && !Double.isNaN(stall) && !srv.stalled(SLIDE) && srv.peek(SLIDE) > stall) {
				srv.stall(SLIDE, srv.value(SLIDE), 1);
				age = 0;
				send.run(); // the probe's stall is a command (BE: stalled -> commanded)
			}
			srv.step();
			boolean moving = srv.moving();
			if (moving && ++age >= 40) { age = 0; send.run(); }
			else if (!moving && was) { age = 0; send.run(); idleSince = st[0]; }
			was = moving;
			timeline.add(new double[] {st[0], srv.value(SLIDE), srv.value(SLEW)});
			if (!moving && idleSince >= 0 && st[0] - idleSince > 1.0) {
				if (phase == 0) { phase = 1; srv.setTarget(SLIDE, 0); }
				else if (phase == 1) { phase = 2; srv.setTarget(SLIDE, 8); }
				else break;
				phaseStart[phase] = st[0];
				idleSince = -1;
				age = 0;
				send.run();
				was = true;
			}
		}
		Res r = new Res();
		r.stallAt = srv.stalled(SLIDE) ? srv.stallAt(SLIDE) : Double.NaN;
		// client at 20 Hz
		CraneRigServo shown = null;
		CraneRigFollow f = new CraneRigFollow();
		CraneRigServo lastPkt = null;
		int pi = 0, quiet = 0;
		double end = st[0] + 6;
		boolean paceRead = false;
		int ti = 0;
		double bound = lat + jit + 0.05 * (CraneRigFollow.DELAY_TICKS + 2) + 0.06 * 40 / tps;
		for (int j = 1; j * 0.05 < end; j++) {
			double ct = j * 0.05;
			long nanos = Math.round(ct * 1e9);
			double beforeSlide = shown == null ? 0 : shown.value(SLIDE), beforeSlew = shown == null ? 0 : shown.value(SLEW);
			quiet++;
			while (pi < q.size() && q.get(pi).arrive <= ct) {
				Pkt p = q.get(pi++);
				lastPkt = p.s;
				if (shown == null) {
					shown = p.s.copy();
					f.onPacket(p.s.copy(), p.gt, nanos);
				} else {
					shown.resync(p.s.copy(), false);
					f.onPacket(p.s.copy(), p.gt, nanos);
				}
				quiet = 0;
			}
			if (shown == null) continue;
			boolean hold = quiet > 120 && shown.moving();
			if (!hold) { if (old) shown.step(); else f.tick(shown); }
			double now = shown.value(SLIDE);
			int ph = ct < phaseStart[1] + lat ? 0 : ct < phaseStart[2] + lat ? 1 : 2;
			double back = ph == 1 ? now - beforeSlide : beforeSlide - now;
			r.back = Math.max(r.back, back);
			if (ph == 0) {
				r.backSlew = Math.max(r.backSlew, -CraneRigMath.wrap(shown.value(SLEW) - beforeSlew));
				r.lead = Math.max(r.lead, now - lastPkt.value(SLIDE) - 40 * v / 20.0);
				r.endA = now;
				r.endSlew = shown.value(SLEW);
				// how far the shown joints trail the server right now (the server's last tick at or before ct)
				while (ti + 1 < timeline.size() && timeline.get(ti + 1)[0] <= ct) ti++;
				if (j > 40 && spike == 0) {
					double[] sv = timeline.get(ti);
					r.lagSlide = Math.max(r.lagSlide, (sv[1] - now) - bound * v * tps / 20.0);
					r.lagSlew = Math.max(r.lagSlew, CraneRigMath.wrap(sv[2] - shown.value(SLEW)) - bound * 25.0 * tps / 20.0);
				}
			} else if (!paceRead) {
				paceRead = true;
				r.paceAfterA = CraneRigFollow.pace();
			}
			if (ph == 1) r.endB = now;
			if (ph == 2) {
				r.endC = now;
				if (!Double.isNaN(r.stallAt)) r.over = Math.max(r.over, now - r.stallAt);
			}
		}
		return r;
	}

	public static void main(String[] a) {
		double[] tpss = {10, 12, 20};
		double[] vs = {2, 8};
		// 1. the old client (20 Hz on its own) jumps back against a slow server: the bug, reproduced
		Res o = run(12, 0.05, 0.0, 2, Double.NaN, 1, true);
		ok(o.back > 0.5, "old client at TPS 12 jumps back (twitch reproduced): " + o.back);
		for (double tps : tpss) for (double v : vs) for (long seed = 0; seed < 12; seed++) {
			for (double[] lj : new double[][] {{0.05, 0.0}, {0.1, 0.05}, {0.25, 0.05}}) {
				String tag = "tps " + tps + " v " + v + " lat " + lj[0] + " jit " + lj[1] + " seed " + seed;
				Res r = run(tps, lj[0], lj[1], v, Double.NaN, seed, false);
				// 2. no backward step over extension, retraction and a slew past +-180 (cold start included)
				ok(r.back <= 1e-9, tag + ": backward step " + r.back);
				ok(r.backSlew <= 1e-9, tag + ": slew stepped back " + r.backSlew);
				// 3. the shown joint never leads the last packet by more than 40 server ticks of travel
				ok(r.lead <= 1e-9, tag + ": leads the last packet past the cap by " + r.lead);
				// 4. it gets there (no hang), and keeps up: never further behind the server than the latency, jitter, delay
				//    and one interval's pace bias (a held prediction - e.g. a cap left on the wrong turn - trails by more)
				ok(r.endA == 8.0 && r.endB == 0.0 && r.endC == 8.0 && Math.abs(r.endSlew - 40.0) < 1e-9,
						tag + ": ends " + r.endA + " " + r.endB + " " + r.endC + " slew " + r.endSlew);
				ok(r.lagSlide <= 1e-9 && r.lagSlew <= 1e-9, tag + ": trails the server past the bound by " + r.lagSlide + " / " + r.lagSlew + " deg");
				// 5. the pace is measured, a little under the server's real rate (an overestimate would overshoot stalls)
				double real = Math.min(1.0, tps / 20.0);
				ok(r.paceAfterA <= real - 0.01 && r.paceAfterA >= 0.9 * real, tag + ": pace " + r.paceAfterA + " real " + real);
				// 6. a stall mid-extension (pace known from phases A and B): not overshot, nothing steps back
				Res s = run(tps, lj[0], lj[1], v, 3.3, seed, false);
				ok(!Double.isNaN(s.stallAt) && s.stallAt < 3.3, tag + ": server stalled " + s.stallAt);
				ok(s.over <= 1e-9, tag + ": stall overshot by " + s.over);
				ok(s.back <= 1e-9, tag + ": backward step with a stall " + s.back);
				ok(s.endC == s.stallAt, tag + ": ends at the stall " + s.endC);
				// 7. a 1.5 s lag spike mid-move: the prediction overruns the frozen server - the shown joint waits, no step back
				Res k = run(tps, lj[0], lj[1], v, Double.NaN, seed, false, 1.5);
				ok(k.back <= 1e-9 && k.backSlew <= 1e-9, tag + ": lag spike - backward step " + k.back + " / " + k.backSlew);
				ok(k.endA == 8.0 && k.endC == 8.0, tag + ": lag spike - ends " + k.endA + " " + k.endC);
				if (fails > 15) { System.out.println("HARNESS fails=" + fails); return; }
			}
		}
		System.out.println("HARNESS fails=" + fails);
	}
}
"""

MUTATIONS = [
    ("no delay after a packet (jitter overshoots a stall)",
     ("crane/rig/CraneRigFollow.java", "public static final int DELAY_TICKS = 4;", "public static final int DELAY_TICKS = 0;")),
    ("pace not measured (runs at 20 Hz against a slow server)",
     ("crane/rig/CraneRigFollow.java", "\t\tif (ticks < SAMPLE_MIN_TICKS) {\n\t\t\treturn;\n\t\t}\n", "\t\tif (true) {\n\t\t\treturn;\n\t\t}\n")),
    ("shown servo steps back to the prediction",
     ("crane/rig/CraneRigServo.java", "\t\t\t\tif (d * way > 0.0) {\n", "\t\t\t\tif (d != 0.0) {\n")),
    ("no cap past the last packet",
     ("crane/rig/CraneRigServo.java", "\t\t\tif (!Double.isNaN(capBase[i])) {\n\t\t\t\tdouble span",
      "\t\t\tif (false) {\n\t\t\t\tdouble span")),
    ("prediction does not restart from the packet",
     ("crane/rig/CraneRigFollow.java", "\t\tshadow = server;\n", "\t\tif (shadow == null) shadow = server;\n")),
    ("cap not moved with the wrap",
     ("crane/rig/CraneRigServo.java", "\t\tif (!Double.isNaN(capBase[i])) {\n\t\t\tcapBase[i] -= k;\n\t\t}\n", "")),
    ("pace not biased low",
     ("crane/rig/CraneRigFollow.java", "public static final double BIAS = 0.95;", "public static final double BIAS = 1.0;")),
]


def run(srcs):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        files = []
        for rel, text in dict(srcs, **{"crane/rig/FollowHarness.java": HARNESS}).items():
            p = t / "com/yourname/radaraddon" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
            files.append(str(p))
        r = subprocess.run([javac, "-d", str(t / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-1200:]
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.crane.rig.FollowHarness"],
                              capture_output=True, text=True, timeout=300).stdout


res = run(SRC)
if res is None:
    print("SKIP: no javac/java")
    sys.exit(0)
for line in res.splitlines()[:20]:
    if line.startswith("FAIL") or line.startswith("compile"):
        print("  harness", line)
check("HARNESS fails=0" in res, "harness on the real classes (TPS 10/12/20, 2 and 8 blocks/s, latency 50-250 ms, jitter to 50 ms)")
for name, (rel, old, new) in MUTATIONS:
    if SRC[rel].count(old) != 1:
        check(False, f"mutation anchor missing / not unique: {name}")
        continue
    out = run(dict(SRC, **{rel: SRC[rel].replace(old, new, 1)})) or ""
    check("HARNESS fails=0" not in out and "compile:" not in out,
          f"mutation caught: {name}" + (" (compile error)" if "compile:" in out else ""))

# pure, client-only state, constants agree
FO, SV = SRC["crane/rig/CraneRigFollow.java"], SRC["crane/rig/CraneRigServo.java"]
check("import net.minecraft" not in FO and "import net.minecraft" not in SV, "CraneRigFollow / CraneRigServo stay pure")
BE = (J / "crane/rig/CraneBaseBlockEntity.java").read_text(encoding="utf-8")
sync = re.search(r"static final int SYNC_TICKS = (\d+);", BE)
cap = re.search(r"public static final int CAP_TICKS = (\d+);", FO)
check(sync and cap and sync.group(1) == cap.group(1), "CAP_TICKS = the server's SYNC_TICKS")
check("public void step() {\n\t\tstep(1.0);\n\t}" in SV and "double next = scale == 1.0 ? peek(i) : peek(i, scale);" in SV,
      "server step unchanged: step() = step(1.0) = peek(i) (no cap is ever set on the server)")
check(SV.count("capFromHere(") == 1 and FO.count("capFromHere(CAP_TICKS)") == 1 and "capFromHere" not in BE,
      "only the client's prediction is capped")


def body(text, head):
    i = text.index(head)
    return text[i:text.index("\n\t}\n", i)]


tk = body(BE, "public void tick() {")
check(re.search(r"CraneRigFollow f = follow;\s*if \(client && f != null\) \{[^}]*if \(!hold\) \{\s*f\.tick\(s\);\s*\}\s*\} else if \(!hold\) \{\s*s\.step\(\);", tk)
      is not None, "tick: the client follows (when it has a prediction), the server steps as before")
check(tk.find("probe(s);") < tk.find("f.tick(s);") < tk.find("CraneRigKinematics.solve("), "tick: follow after drive / probe, before the kinematics")
wr = body(BE, "protected void write(CompoundTag compound, boolean clientPacket) {")
check("if (clientPacket && level != null) {\n\t\t\tcompound.putLong(NBT_SERVER_TIME, level.getGameTime());" in wr
      and 'static final String NBT_SERVER_TIME = "Gt";' in BE, "write: the server's game time in the client packet only (not saved)")
rd = body(BE, "protected void read(CompoundTag compound, boolean clientPacket) {")
check("long serverTime = compound.contains(NBT_SERVER_TIME, Tag.TAG_LONG) ? compound.getLong(NBT_SERVER_TIME) : CraneRigFollow.NO_TIME;" in rd,
      "read: the server time, NO_TIME from an older server")
nf = rd.split("if (clientPacket && !first) {", 1)[1].split("\n\t\t} else {\n\t\t\tservo = got;", 1)[0]
check(nf.find("int mask = mine.resync(got, false);") < nf.find("follow.onPacket(got, serverTime, System.nanoTime());"),
      "read: targets / stall resynced first, then the packet becomes the prediction")
check("servo = got;\n\t\t\tif (clientPacket) {\n\t\t\t\tfollow = new CraneRigFollow();\n\t\t\t\tfollow.onPacket(got.copy(), serverTime, System.nanoTime());" in rd,
      "read: a first packet starts a prediction of its own (a copy, not the shown servo)")
check("servo = null;\n\t\t\tfollow = null;" in rd, "read: not assembled - no prediction")
check(BE.count("sendData();") == 4, "no extra packets (sendData still 4)")
print(f"test_crane_rig_follow: {PASS} passed, {FAIL} failed")
raise SystemExit(1 if FAIL else 0)
