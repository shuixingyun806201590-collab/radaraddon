import com.yourname.radaraddon.ai.ground.GroundModel;
import com.yourname.radaraddon.ai.ground.nav.GroundCell;
import com.yourname.radaraddon.ai.ground.nav.GroundContact;
import com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent;
import com.yourname.radaraddon.ai.ground.nav.GroundNavBudget;
import com.yourname.radaraddon.ai.ground.nav.GroundNavMap;
import com.yourname.radaraddon.ai.ground.nav.GroundNavMath;
import com.yourname.radaraddon.ai.ground.nav.GroundNavPilot;
import com.yourname.radaraddon.ai.ground.nav.GroundNavRules;
import com.yourname.radaraddon.ai.ground.nav.GroundNavStatus;
import com.yourname.radaraddon.ai.ground.nav.GroundPlatoon;
import com.yourname.radaraddon.ai.ground.nav.GroundReservations;
import com.yourname.radaraddon.ai.ground.nav.GroundRoute;

import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * GV-2 closed-loop harness: runs every {@link ScenarioLib} scenario with the production navigation ({@link GroundNavPilot},
 * {@link GroundPlatoon}) driving {@link SimTank}s at 20 Hz under one shared {@link GroundNavBudget}, prints one RESULT line per
 * scenario (metrics) and one GATE line (verdict with reasons), optionally writes a replay JSON per scenario.
 * Usage: java GroundNavHarness [--only=a,b] [--mutate=NAME] [--replay=DIR] [--frame=4]
 */
public final class GroundNavHarness {
	static String mutate = "";
	static String replayDir = null;
	static int frameEvery = 4;
	/** {@code --trace=veh:seconds}: print that vehicle's pose, route head and every local candidate at that time (debug aid). */
	static int traceVeh = -1;
	static double traceTime = -1.0;

	public static void main(String[] args) throws IOException {
		String only = null;
		for (String a : args) {
			if (a.startsWith("--only=")) only = a.substring(7);
			if (a.startsWith("--mutate=")) mutate = a.substring(9);
			if (a.startsWith("--replay=")) replayDir = a.substring(9);
			if (a.startsWith("--frame=")) frameEvery = Integer.parseInt(a.substring(8));
			if (a.startsWith("--trace=")) {
				String[] tv = a.substring(8).split(":");
				traceVeh = Integer.parseInt(tv[0]);
				traceTime = Double.parseDouble(tv[1]);
			}
		}
		List<Scenario> all = ScenarioLib.all();
		// JIT warm-up on the first scenario (not reported)
		if (only == null) {
			Scenario warm = ScenarioLib.all().get(1);
			warm.name = "warmup";
			run(warm, false);
			System.out.println(String.format(java.util.Locale.ROOT, "CALIB %.3f", calibrate()));
		}
		int pass = 0, fail = 0;
		for (Scenario s : all) {
			if (only != null && !Arrays.asList(only.split(",")).contains(s.name)) continue;
			boolean ok = run(s, true);
			if (ok) pass++;
			else fail++;
		}
		System.out.println("SUMMARY pass=" + pass + " fail=" + fail + " mutate=" + mutate);
	}

	/**
	 * Machine calibration (ms): the derived layer of a fixed 320 x 320 hills terrain built twice (second pass timed, best of 3), the same
	 * code path the per-tick work runs through. test_ground_nav.py scales its wall-clock gates by this value against the reference machine's.
	 */
	static double calibrate() {
		double best = Double.POSITIVE_INFINITY;
		for (int rep = 0; rep < 3; rep++) {
			SynthTerrain t = ScenarioLib.std().hills(8, 60, 1).forest(0.3, 3, -40, 40, -20, 80);
			GroundNavRules rules = new GroundNavRules(GroundModel.placeholder());
			GroundNavBudget big = new GroundNavBudget(1 << 30, 1 << 30, 1 << 30, 1 << 30);
			big.beginTick();
			GroundNavMap map = new GroundNavMap(t, rules);
			for (int pass = 0; pass < 2; pass++) {
				long t0 = System.nanoTime();
				for (int cz = (t.z0 >> 4); cz <= ((t.z0 + t.h - 1) >> 4); cz++) for (int cx = (t.x0 >> 4); cx <= ((t.x0 + t.w - 1) >> 4); cx++) map.ensureDerivedAround((cx << 4) + 8, (cz << 4) + 8, 0, big);
				double ms = (System.nanoTime() - t0) / 1e6;
				if (pass == 1 && ms < best) best = ms;
				map.clear();
			}
		}
		return best;
	}

	static void applyMutation(GroundNavRules rules, GroundNavMap map, GroundNavPilot[] pilots) {
		if (mutate.isEmpty()) return;
		if (mutate.equals("margin0")) {
			rules.margin = 0.0;
			rules.cornerClear8 = 0;
			rules.refresh();
			for (GroundNavPilot p : pilots) p.local.cornerMargin = 0.0;
		} else if (mutate.equals("nocorner")) {
			// no hull corner checks anywhere (planner end trimming, local samples, pivots): the hull centre keeps its clearance but the
			// corners of a 7 m hull swing into trees and walls
			rules.cornerClear8 = 0;
			for (GroundNavPilot p : pilots) {
				p.local.cornerMargin = -1.0;
				p.local.cornerSkipClear8 = 0;
			}
		} else if (mutate.equals("noside")) {
			rules.tanSide = 99.0;
			rules.refresh();
		} else if (mutate.equals("step3")) {
			rules.maxStep = 3.0;
			rules.refresh();
		} else if (mutate.equals("unknownok")) {
			rules.unknownBlocked = false;
			rules.classCost[GroundCell.UNKNOWN] = 1.0;
			rules.refresh();
		} else if (mutate.equals("nopredict")) {
			for (GroundNavPilot p : pilots) p.local.predictContacts = false;
		} else if (mutate.equals("fordinf")) {
			rules.fordDepth = 99.0;
		} else if (mutate.equals("noinvalidate")) {
			map.versionCheckTicks = 1 << 28;
			map.refreshTicks = 1 << 28;
			for (GroundNavPilot p : pilots) p.blockedReplanTicks = 1 << 28;
		} else if (mutate.equals("nogradecap")) {
			rules.gradeSlowUp = 0.0;
			rules.gradeSlowDown = 0.0;
			for (GroundNavPilot p : pilots) p.search.smoother.gradeChangeFull = 1e9;
		} else {
			throw new IllegalArgumentException("unknown mutation " + mutate);
		}
	}

	static double percentile(double[] v, int n, double p) {
		if (n == 0) return 0;
		double[] c = Arrays.copyOf(v, n);
		Arrays.sort(c);
		int i = (int) Math.min(n - 1, Math.floor(p * (n - 1)));
		return c[i];
	}

	static boolean run(Scenario sc, boolean report) throws IOException {
		SynthTerrain t = sc.terrain;
		t.computeHardDist();
		GroundModel model = GroundModel.placeholder();
		if (!Double.isNaN(sc.sideLimitDeg)) model = model.withSideSlope(sc.sideLimitDeg);
		GroundNavRules rules = new GroundNavRules(model);
		GroundNavBudget budget = new GroundNavBudget();
		// no wall-clock cap here: the count budgets keep the runs deterministic (replay bytes); the game sets budget.nanosPerTick = 1 ms on
		// top (GV-5), and the wall-clock gates in test_ground_nav.py are scaled by the CALIB line below
		GroundNavMap map = new GroundNavMap(t, rules);
		if (sc.maxChunks > 0) map.maxChunks = sc.maxChunks;
		int n = sc.vehicles.size();
		GroundReservations res = new GroundReservations(Math.max(8, n));
		GroundNavPilot[] pilots = new GroundNavPilot[n];
		SimTank[] tanks = new SimTank[n];
		for (int i = 0; i < n; i++) {
			double[] v = sc.vehicles.get(i);
			pilots[i] = new GroundNavPilot(i, model, map, res);
			tanks[i] = new SimTank(model, rules, t, v[0], v[1], v[2]);
		}
		applyMutation(rules, map, pilots);
		GroundPlatoon platoon = null;
		if (sc.platoon > 0) {
			GroundNavPilot[] f = new GroundNavPilot[sc.platoon];
			for (int i = 0; i < sc.platoon; i++) f[i] = pilots[i + 1];
			platoon = new GroundPlatoon(pilots[0], f);
		}
		for (int i = 0; i < n; i++) {
			double[] v = sc.vehicles.get(i);
			if (!Double.isNaN(v[3])) pilots[i].goTo(v[3], v[4]);
		}
		// contacts
		int nm = sc.movers.size();
		GroundContact[][] contacts = new GroundContact[n][n + nm];
		for (int i = 0; i < n; i++) for (int j = 0; j < n + nm; j++) contacts[i][j] = new GroundContact();
		double[] mv = new double[4];
		double[][] moverPos = new double[nm][4];
		// metrics
		int maxTicks = (int) (sc.timeLimit * 20);
		double[] tickNanos = new double[maxTicks];
		int tickCount = 0;
		double minVehicleGap = Double.POSITIVE_INFINITY, minMoverGap = Double.POSITIVE_INFINITY;
		List<Double> formErr = new ArrayList<>();
		double lastFoldTime = -1, respreadTime = -1, foldedAt = -1;
		boolean everFolded = false;
		double maxCrestSpeed = 0;
		int roadTicks = 0, movingTicksAll = 0;
		double[] lastRouteLen = new double[n];
		GroundRoute[] lastRoute = new GroundRoute[n];
		int firstPlanTicks = -1;
		long firstFine = 0, firstAbs = 0;
		int firstCorridor = 0;
		int firstStatus = -1;
		int[] firstPhases = new int[5];
		int editIdx = 0;
		int stuckEvents = 0;
		PrintWriter rp = null;
		StringBuilder events = new StringBuilder();
		if (replayDir != null && report) {
			rp = new PrintWriter(new FileWriter(replayDir + "/" + sc.name + ".json"));
			writeReplayHead(rp, sc, t, n, model);
		}
		String[] lastEvent = new String[n];
		int tick;
		boolean done = false;
		double[] followerX = new double[Math.max(1, sc.platoon)], followerZ = new double[Math.max(1, sc.platoon)];
		for (tick = 0; tick < maxTicks && !done; tick++) {
			double time = tick * 0.05;
			budget.beginTick();
			while (editIdx < sc.edits.size() && sc.editTimes.get(editIdx)[0] <= time) {
				sc.edits.get(editIdx).apply(t);
				t.computeHardDist();
				editIdx++;
			}
			for (int m = 0; m < nm; m++) {
				sc.movers.get(m).at(time, mv);
				System.arraycopy(mv, 0, moverPos[m], 0, 4);
			}
			for (int i = 0; i < n; i++) {
				int k = 0;
				for (int j = 0; j < n; j++) {
					if (j == i) continue;
					GroundContact c = contacts[i][k++];
					c.id = j;
					c.kind = GroundContact.FRIEND;
					c.priority = pilots[j].priority;
					c.x = tanks[j].x;
					c.z = tanks[j].z;
					c.vx = Math.sin(tanks[j].h) * tanks[j].v;
					c.vz = Math.cos(tanks[j].h) * tanks[j].v;
					c.radius = rules.halfDiag;
					c.heading = tanks[j].h;
					c.halfLength = rules.halfLength;
					c.halfWidth = rules.halfWidth;
				}
				for (int m = 0; m < nm; m++) {
					GroundContact c = contacts[i][k++];
					c.id = 1000 + m;
					c.kind = GroundContact.OTHER;
					c.x = moverPos[m][0];
					c.z = moverPos[m][1];
					c.vx = moverPos[m][2];
					c.vz = moverPos[m][3];
					c.radius = sc.movers.get(m).radius;
				}
			}
			long t0 = System.nanoTime();
			double leaderCap = -1;
			if (platoon != null) {
				for (int i = 0; i < sc.platoon; i++) {
					followerX[i] = tanks[i + 1].x;
					followerZ[i] = tanks[i + 1].z;
				}
				platoon.update(tanks[0].x, tanks[0].z, tanks[0].h, tanks[0].v, followerX, followerZ, budget);
				leaderCap = platoon.suggestedCap;
			}
			for (int i = 0; i < n; i++) {
				boolean tracing = traceVeh == i && Math.abs(time - traceTime) < 0.026;
				if (tracing) {
					System.out.printf(java.util.Locale.ROOT, "TRACE %s v%d t=%.2f pos=(%.2f,%.2f) h=%.1f v=%.2f clear=%d look=(%.1f,%.1f) cap=%.2f progress=%.1f mode=%d slot=(%.1f,%.1f)%n", sc.name, i, time,
							tanks[i].x, tanks[i].z, Math.toDegrees(tanks[i].h), tanks[i].v, map.clear8At(tanks[i].x, tanks[i].z), pilots[i].follower.lookX, pilots[i].follower.lookZ, pilots[i].follower.cap,
							pilots[i].follower.progress, pilots[i].mode, pilots[i].slotX, pilots[i].slotZ);
					GroundRoute r = pilots[i].route();
					if (r != null) for (int k = 0; k < Math.min(8, r.n()); k++) System.out.printf(java.util.Locale.ROOT, "  route (%.2f,%.2f)%n", r.x[k], r.z[k]);
					pilots[i].local.trace = true;
				}
				GroundDriveIntent in = pilots[i].tick(tanks[i].state, contacts[i], n - 1 + nm, budget);
				if (tracing) {
					pilots[i].local.trace = false;
					System.out.println("  intent " + in.why + " mode=" + in.mode + " speed=" + in.speed + " curvature=" + in.curvature);
				}
				if (i == 0 && leaderCap >= 0 && in.mode == GroundDriveIntent.DRIVE && in.speed > leaderCap) in.speed = leaderCap;
			}
			long t1 = System.nanoTime();
			tickNanos[tickCount++] = (t1 - t0) / 1e6;
			for (int i = 0; i < n; i++) {
				tanks[i].tick(pilots[i].intent);
				if (pilots[i].lastEventTick == tick && !pilots[i].lastEvent.equals(lastEvent[i])) {
					lastEvent[i] = pilots[i].lastEvent;
					events.append(String.format("{\"t\":%.2f,\"veh\":%d,\"what\":\"%s\"},", time, i, pilots[i].lastEvent));
					if (pilots[i].lastEvent.startsWith("stuck")) stuckEvents++;
				}
				GroundRoute r = pilots[i].route();
				if (r != null && r != lastRoute[i]) {
					lastRoute[i] = r;
					lastRouteLen[i] = r.length();
					if (i == 0 && firstPlanTicks < 0) {
						firstPlanTicks = r.planTicks;
						firstFine = r.expansions;
						firstAbs = r.abstractExpansions;
						firstCorridor = r.corridorChunks;
						firstStatus = r.status;
						firstPhases = pilots[0].search.phaseTicks.clone();
					}
				}
			}
			// gaps
			for (int i = 0; i < n; i++) {
				for (int j = i + 1; j < n; j++) {
					boolean overlap = GroundNavMath.boxesOverlap(tanks[i].x, tanks[i].z, tanks[i].h, rules.halfLength, rules.halfWidth, tanks[j].x, tanks[j].z,
							tanks[j].h, rules.halfLength, rules.halfWidth, 0.0);
					double d = Math.hypot(tanks[i].x - tanks[j].x, tanks[i].z - tanks[j].z);
					if (overlap) d = -1;
					if (d < minVehicleGap) minVehicleGap = d;
				}
				for (int m = 0; m < nm; m++) {
					double d = Math.hypot(tanks[i].x - moverPos[m][0], tanks[i].z - moverPos[m][1]) - sc.movers.get(m).radius - rules.halfDiag;
					if (d < minMoverGap) minMoverGap = d;
				}
			}
			if (platoon != null) {
				if (time > 30 && !pilots[0].arrived()) for (int i = 0; i < sc.platoon; i++) formErr.add(Math.hypot(tanks[i + 1].x - platoon.slotX[i], tanks[i + 1].z - platoon.slotZ[i]));
				if (platoon.lambda == 0.0) {
					everFolded = true;
					lastFoldTime = time;
					if (foldedAt < 0) foldedAt = time;
				} else if (everFolded && platoon.lambda >= 0.99 && respreadTime < 0) respreadTime = time - lastFoldTime;
			}
			if (!Double.isNaN(sc.crestX) && Math.abs(tanks[0].x - sc.crestX) <= sc.crestHalf && Math.abs(tanks[0].v) > maxCrestSpeed) maxCrestSpeed = Math.abs(tanks[0].v);
			if (Math.abs(tanks[0].v) > 0.2) {
				movingTicksAll++;
				if (t.trueClass(tanks[0].x, tanks[0].z) == GroundCell.ROAD) roadTicks++;
			}
			if (rp != null && tick % frameEvery == 0) writeFrame(rp, time, tanks, pilots, n, sc, lastRoute, platoon);
			// done?
			boolean allDone = true;
			for (int i = 0; i < n; i++) {
				if (platoon != null && i > 0) continue;
				if (!(pilots[i].arrived() || pilots[i].failed())) allDone = false;
			}
			if (platoon != null && allDone) {
				for (int i = 0; i < sc.platoon; i++) if (Math.hypot(tanks[i + 1].x - platoon.slotX[i], tanks[i + 1].z - platoon.slotZ[i]) > 6.0 && time < sc.timeLimit - 1) allDone = false;
			}
			if (allDone) done = true;
		}
		double endTime = tick * 0.05;
		int chunksRun = map.chunkCount();
		long bytesRun = map.bytes(), evictionsRun = map.evictions;
		double msMap = 0, msSearch = 0, msLocal = 0;
		for (GroundNavPilot p : pilots) {
			msMap += p.nanosMap / 1e6;
			msSearch += p.nanosSearch / 1e6;
			msLocal += p.nanosLocal / 1e6;
		}
		int[] phases = pilots[0].search.phaseTicks.clone();
		if (rp != null) {
			rp.print("],\"events\":[" + (events.length() > 0 ? events.substring(0, events.length() - 1) : "") + "]}");
			rp.close();
		}
		// reference route for vehicle 0 (cost-optimal Dijkstra on the final map over the production rules)
		double refLen = -1;
		map.maxChunks = Integer.MAX_VALUE;
		if (sc.maxRatio > 0 && report) {
			double[] v = sc.vehicles.get(0);
			refLen = reference(map, rules, budget, t, v[0], v[1], v[3], v[4]);
		}
		// aggregate
		boolean arrived0 = pilots[0].arrived();
		String firstSide = "";
		for (SimTank k : tanks) if (!k.firstSide.isEmpty() && firstSide.isEmpty()) firstSide = k.firstSide;
		int collisions = 0, stepStalls = 0, slopeStalls = 0, side = 0, deep = 0, unknown = 0, traps = 0;
		double minClear = Double.POSITIVE_INFINITY, travelled0 = tanks[0].travelled, maxCross = 0, maxAlong = 0;
		boolean allArrived = true;
		for (int i = 0; i < n; i++) {
			collisions += tanks[i].collisions;
			stepStalls += tanks[i].stepStalls;
			slopeStalls += tanks[i].slopeStalls;
			side += tanks[i].sideViolations;
			deep += tanks[i].deepWater;
			unknown += tanks[i].unknownEntries;
			traps += tanks[i].trapStalls;
			if (tanks[i].minClearance < minClear) minClear = tanks[i].minClearance;
			if (tanks[i].maxCross > maxCross) maxCross = tanks[i].maxCross;
			if (tanks[i].maxAlong > maxAlong) maxAlong = tanks[i].maxAlong;
			if (platoon == null && !Double.isNaN(sc.vehicles.get(i)[3]) && !pilots[i].arrived()) allArrived = false;
		}
		double ratio = refLen > 0 ? travelled0 / refLen : -1;
		double p50 = percentile(tickNanos, tickCount, 0.5), p99 = percentile(tickNanos, tickCount, 0.99), pmax = percentile(tickNanos, tickCount, 1.0);
		double mean = 0;
		for (int i = 0; i < tickCount; i++) mean += tickNanos[i];
		mean /= Math.max(1, tickCount);
		double formMedian = -1;
		if (!formErr.isEmpty()) {
			double[] fe = new double[formErr.size()];
			for (int i = 0; i < fe.length; i++) fe[i] = formErr.get(i);
			Arrays.sort(fe);
			formMedian = fe[fe.length / 2];
		}
		double roadFraction = movingTicksAll == 0 ? 0 : (double) roadTicks / movingTicksAll;
		int replans = 0;
		stuckEvents = 0;
		for (GroundNavPilot p : pilots) {
			replans += p.replans;
			stuckEvents += p.stuckEventsTotal;
		}
		// gates
		StringBuilder why = new StringBuilder();
		boolean ok = true;
		if (sc.expectArrive && !arrived0) { ok = false; why.append("not arrived(" + pilots[0].lastEvent + ");"); }
		double[] g0 = sc.vehicles.get(0);
		double goalDist = Math.hypot(tanks[0].x - g0[3], tanks[0].z - g0[4]);
		if (sc.expectArrive && sc.expectStatus != GroundNavStatus.PARTIAL && !sc.name.equals("goal_in_wall") && goalDist > 6.0) { ok = false; why.append(String.format("goal dist=%.1f;", goalDist)); }
		if (sc.expectArrive && platoon == null && !allArrived) { ok = false; why.append("not all arrived;"); }
		if (!sc.expectArrive && arrived0) { ok = false; why.append("arrived unexpectedly;"); }
		if (collisions > 0) { ok = false; why.append("collisions=" + collisions + ";"); }
		if (stepStalls > 0) { ok = false; why.append("stepStalls=" + stepStalls + ";"); }
		if (slopeStalls > 0 && !sc.allowSlopeStall) { ok = false; why.append("slopeStalls=" + slopeStalls + ";"); }
		if (side > 0) { ok = false; why.append("sideSlope=" + side + ";"); }
		if (deep > 0) { ok = false; why.append("deepWater=" + deep + ";"); }
		if (unknown > 0) { ok = false; why.append("unknown=" + unknown + ";"); }
		if (minClear < sc.minClear) { ok = false; why.append(String.format("minClear=%.2f;", minClear)); }
		if (sc.maxRatio > 0 && (ratio < 0 || ratio > sc.maxRatio)) { ok = false; why.append(String.format("ratio=%.3f (ref %.1f);", ratio, refLen)); }
		if (sc.expectStatus >= 0 && firstStatus != sc.expectStatus) { ok = false; why.append("status=" + GroundNavStatus.name(firstStatus) + ";"); }
		if (n > 1 && minVehicleGap < 0) { ok = false; why.append("vehicle overlap;"); }
		if (nm > 0 && minMoverGap < 0) { ok = false; why.append(String.format("mover gap=%.2f;", minMoverGap)); }
		if (sc.maxFormationMedian > 0 && (formMedian < 0 || formMedian > sc.maxFormationMedian)) { ok = false; why.append(String.format("formation median=%.2f;", formMedian)); }
		if (sc.respreadWithin > 0 && (!everFolded || respreadTime < 0 || respreadTime > sc.respreadWithin)) { ok = false; why.append("fold/respread " + everFolded + "/" + respreadTime + ";"); }
		if (sc.minRoadFraction > 0 && roadFraction < sc.minRoadFraction) { ok = false; why.append(String.format("road=%.2f;", roadFraction)); }
		if (sc.maxCrestSpeedFraction > 0 && maxCrestSpeed > sc.maxCrestSpeedFraction * model.maxSpeed()) { ok = false; why.append(String.format("crest speed=%.2f;", maxCrestSpeed)); }
		if (sc.maxPlanTicks > 0 && (firstPlanTicks < 0 || firstPlanTicks > sc.maxPlanTicks)) { ok = false; why.append("planTicks=" + firstPlanTicks + ";"); }
		if (sc.expectStuckEvent && stuckEvents == 0) { ok = false; why.append("no stuck event;"); }
		if (sc.expectReplan && replans == 0) { ok = false; why.append("no replan;"); }
		if (sc.name.equals("unknown_goal") && (tanks[0].x < 120 || tanks[0].x > 148)) { ok = false; why.append(String.format("final x=%.1f;", tanks[0].x)); }
		if (sc.name.equals("memory_cap") && chunksRun > sc.maxChunks + 64) { ok = false; why.append("chunks=" + chunksRun + " over cap " + sc.maxChunks + ";"); }
		if (sc.name.equals("goal_in_wall") && Math.hypot(tanks[0].x - 185, tanks[0].z - 60) > 12) { ok = false; why.append("far from snapped goal;"); }
		if (report) {
			System.out.println(String.format(java.util.Locale.ROOT,
					"RESULT %s arrived=%b status=%s time=%.1f travelled=%.1f ref=%.1f ratio=%.3f minClear=%.2f collisions=%d stepStalls=%d slopeStalls=%d side=%d maxCross=%.3f maxAlong=%.3f deep=%d unknown=%d traps=%d "
							+ "vehGap=%.2f moverGap=%.2f formMedian=%.2f folded=%b respread=%.1f road=%.2f crestV=%.2f planTicks=%d fine=%d abs=%d corridor=%d replans=%d stuck=%d "
							+ "phases=%d/%d/%d/%d msMap=%.1f msSearch=%.1f msLocal=%.1f navMs_mean=%.4f navMs_p50=%.4f navMs_p99=%.4f navMs_max=%.4f chunks=%d bytes=%d evictions=%d terrainAvg=%.1f terrainMax=%d expandAvg=%.1f expandMax=%d localAvg=%.1f localMax=%d buildsMax=%d rawChanges=%d",
					sc.name, arrived0, GroundNavStatus.name(firstStatus), endTime, travelled0, refLen, ratio, minClear, collisions, stepStalls, slopeStalls, side, maxCross, maxAlong, deep, unknown, traps,
					minVehicleGap, minMoverGap, formMedian, everFolded, respreadTime, roadFraction, maxCrestSpeed, firstPlanTicks, firstFine, firstAbs, firstCorridor, replans, stuckEvents,
					firstPhases[0], firstPhases[1], firstPhases[2], firstPhases[3], msMap, msSearch, msLocal, mean, p50, p99, pmax, chunksRun, bytesRun, evictionsRun, budget.terrainAvg(), budget.terrainMax, budget.expandAvg(), budget.expandMax, budget.localAvg(), budget.localMax, budget.buildMax, map.rawChanges));
			System.out.println(String.format(java.util.Locale.ROOT, "BUILDS %s derived=%d (%.1f us each) graphs=%d (%.1f us each, %.1f entrances avg) rows=%d (%.1f us each)", sc.name, map.derivedBuilt,
					map.derivedNanos / 1e3 / Math.max(1, map.derivedBuilt), map.graphsBuilt, map.graphNanos / 1e3 / Math.max(1, map.graphsBuilt), (double) map.graphEntrances / Math.max(1, map.graphsBuilt),
					map.rowsBuilt, map.rowNanos / 1e3 / Math.max(1, map.rowsBuilt)));
			if (!firstSide.isEmpty()) System.out.println("SIDE " + sc.name + " first " + firstSide);
			System.out.println("GATE " + sc.name + " " + (ok ? "PASS" : "FAIL") + " " + why);
		}
		return ok;
	}

	/** Cost-optimal Dijkstra over the whole terrain with the production map / rules (public queries only); returns its length in metres. */
	static double reference(GroundNavMap map, GroundNavRules rules, GroundNavBudget budget, SynthTerrain t, double sx, double sz, double gx, double gz) {
		GroundNavBudget big = new GroundNavBudget(1 << 30, 1 << 30, 1 << 30, 1 << 30);
		big.beginTick();
		for (int cz = (t.z0 >> 4) - 1; cz <= ((t.z0 + t.h) >> 4) + 1; cz++) for (int cx = (t.x0 >> 4) - 1; cx <= ((t.x0 + t.w) >> 4) + 1; cx++) map.ensureDerivedAround((cx << 4) + 8, (cz << 4) + 8, 0, big);
		int W = t.w + 2, H = t.h + 2, ox = t.x0 - 1, oz = t.z0 - 1;
		double[] dist = new double[W * H];
		int[] parent = new int[W * H];
		Arrays.fill(dist, Double.POSITIVE_INFINITY);
		Arrays.fill(parent, -1);
		if (!snap(map, rules, (int) Math.floor(sx), (int) Math.floor(sz), 6)) return -1;
		int sxi = snapX, szi = snapZ;
		if (!snap(map, rules, (int) Math.floor(gx), (int) Math.floor(gz), 16)) return -1;
		int gxi = snapX, gzi = snapZ;
		java.util.PriorityQueue<double[]> pq = new java.util.PriorityQueue<>((a, b) -> a[0] != b[0] ? Double.compare(a[0], b[0]) : Double.compare(a[1], b[1]));
		int si = (szi - oz) * W + (sxi - ox);
		dist[si] = 0;
		pq.add(new double[] { 0, si });
		int[] DX = { 1, -1, 0, 0, 1, 1, -1, -1 }, DZ = { 0, 0, 1, -1, 1, -1, 1, -1 };
		int need = rules.clearNeed8;
		int goalIdx = (gzi - oz) * W + (gxi - ox);
		long popped = 0;
		while (!pq.isEmpty()) {
			double[] e = pq.poll();
			int u = (int) e[1];
			if (e[0] > dist[u]) continue;
			popped++;
			if (u == goalIdx) break;
			int ux = u % W + ox, uz = u / W + oz;
			double hu = map.heightAt(ux + 0.5, uz + 0.5);
			for (int d = 0; d < 8; d++) {
				int vx = ux + DX[d], vz = uz + DZ[d];
				if (vx < ox || vz < oz || vx >= ox + W || vz >= oz + H) continue;
				int c8 = map.clear8At(vx + 0.5, vz + 0.5);
				if (c8 < need) continue;
				double len = d < 4 ? 1 : Math.sqrt(2);
				double hv = map.heightAt(vx + 0.5, vz + 0.5);
				double cost = rules.edgeCost(len, DX[d] / len, DZ[d] / len, map.gradXAt(vx + 0.5, vz + 0.5), map.gradZAt(vx + 0.5, vz + 0.5), map.classAt(vx + 0.5, vz + 0.5), c8 / 8.0, hv - hu);
				if (cost == Double.POSITIVE_INFINITY) continue;
				if (map.roadEdgeAt(vx + 0.5, vz + 0.5)) cost *= rules.roadEdgeCost;
				int v = (vz - oz) * W + (vx - ox);
				double nd = dist[u] + cost;
				if (nd < dist[v]) {
					dist[v] = nd;
					parent[v] = u;
					pq.add(new double[] { nd, v });
				}
			}
		}
		if (System.getProperty("gnav.debug") != null) System.out.println("ref debug: s=" + sxi + "," + szi + " g=" + gxi + "," + gzi + " distGoal=" + dist[goalIdx] + " popped=" + popped);
		if (dist[goalIdx] == Double.POSITIVE_INFINITY) return -1;
		double len = 0;
		for (int v = goalIdx; parent[v] >= 0; v = parent[v]) {
			int p = parent[v];
			len += Math.hypot(v % W - p % W, v / W - p / W);
		}
		return len;
	}

	static int snapX, snapZ;

	static boolean snap(GroundNavMap map, GroundNavRules rules, int x, int z, int radius) {
		for (int r = 0; r <= radius; r++) {
			double best = Double.POSITIVE_INFINITY;
			for (int dz = -r; dz <= r; dz++) for (int dx = -r; dx <= r; dx++) {
				if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
				if (map.clear8At(x + dx + 0.5, z + dz + 0.5) < rules.clearNeed8) continue;
				if (dx * dx + dz * dz < best) {
					best = dx * dx + dz * dz;
					snapX = x + dx;
					snapZ = z + dz;
				}
			}
			if (best < Double.POSITIVE_INFINITY) return true;
		}
		return false;
	}

	static void writeReplayHead(PrintWriter w, Scenario sc, SynthTerrain t, int n, GroundModel model) {
		w.print("{\"format\":\"radaraddon-ground-nav-replay-1\",\"scenario\":\"" + sc.name + "\",\"dt\":" + (0.05 * frameEvery) + ",\"vehicles\":" + n
				+ ",\"hull\":{\"length\":" + model.length + ",\"width\":" + model.width + "},\"map\":{\"x0\":" + t.x0 + ",\"z0\":" + t.z0 + ",\"w\":" + t.w + ",\"h\":" + t.h + ",\"classRows\":[");
		for (int z = 0; z < t.h; z++) {
			StringBuilder sb = new StringBuilder();
			int run = 0, last = -1;
			for (int x = 0; x <= t.w; x++) {
				int c = x < t.w ? (t.loaded(x + t.x0, z + t.z0) ? t.cls[z * t.w + x] : 0) : -1;
				if (c == last) run++;
				else {
					if (last >= 0) sb.append(last).append('x').append(run).append(' ');
					last = c;
					run = 1;
				}
			}
			w.print((z > 0 ? "," : "") + "\"" + sb.toString().trim() + "\"");
		}
		w.print("],\"heightRows\":[");
		for (int z = 0; z < t.h; z++) {
			StringBuilder sb = new StringBuilder();
			int run = 0;
			double last = Double.NaN;
			for (int x = 0; x <= t.w; x++) {
				double c = x < t.w ? (t.loaded(x + t.x0, z + t.z0) ? Math.round(t.hgt[z * t.w + x] * 4) / 4.0 : -1) : Double.NEGATIVE_INFINITY;
				if (c == last) run++;
				else {
					if (!Double.isNaN(last)) sb.append(last == Math.floor(last) ? Long.toString((long) last) : Double.toString(last)).append('x').append(run).append(' ');
					last = c;
					run = 1;
				}
			}
			w.print((z > 0 ? "," : "") + "\"" + sb.toString().trim() + "\"");
		}
		w.print("]},\"frames\":[");
		firstFrame = true;
	}

	static boolean firstFrame = true;

	static void writeFrame(PrintWriter w, double time, SimTank[] tanks, GroundNavPilot[] pilots, int n, Scenario sc, GroundRoute[] lastRoute, GroundPlatoon platoon) {
		StringBuilder sb = new StringBuilder();
		sb.append(firstFrame ? "" : ",").append("{\"t\":").append(String.format(java.util.Locale.ROOT, "%.2f", time)).append(",\"v\":[");
		firstFrame = false;
		for (int i = 0; i < n; i++) {
			SimTank k = tanks[i];
			GroundDriveIntent in = pilots[i].intent;
			sb.append(i > 0 ? "," : "").append(String.format(java.util.Locale.ROOT, "[%.2f,%.2f,%.2f,%.3f,%.2f,%d,\"%s\",%.2f,%.3f]", k.x, k.z, k.y, k.h, k.v, in.mode, in.why, in.speed, in.curvature));
		}
		sb.append("]");
		// routes that changed since the last frame
		boolean any = false;
		for (int i = 0; i < n; i++) {
			GroundRoute r = pilots[i].route();
			if (r == null || r == routeWritten(i)) continue;
			sb.append(any ? "," : ",\"routes\":{").append("\"").append(i).append("\":[");
			for (int p = 0; p < r.n(); p++) sb.append(p > 0 ? "," : "").append(String.format(java.util.Locale.ROOT, "[%.1f,%.1f,%.1f]", r.x[p], r.z[p], r.vCap[p]));
			sb.append("]");
			setRouteWritten(i, r);
			any = true;
		}
		if (any) sb.append("}");
		// best local trajectory samples
		sb.append(",\"cand\":[");
		for (int i = 0; i < n; i++) {
			sb.append(i > 0 ? "," : "").append("[");
			int c = pilots[i].local.bestCount;
			for (int p = 0; p < c; p += 2) sb.append(p > 0 ? "," : "").append(String.format(java.util.Locale.ROOT, "[%.1f,%.1f]", pilots[i].local.bestX[p], pilots[i].local.bestZ[p]));
			sb.append("]");
		}
		sb.append("]");
		if (platoon != null) {
			sb.append(String.format(java.util.Locale.ROOT, ",\"platoon\":{\"lambda\":%.2f,\"cap\":%.1f,\"slots\":[", platoon.lambda, platoon.suggestedCap));
			for (int i = 0; i < platoon.followers.length; i++) sb.append(i > 0 ? "," : "").append(String.format(java.util.Locale.ROOT, "[%.1f,%.1f]", platoon.slotX[i], platoon.slotZ[i]));
			sb.append("]}");
		}
		sb.append("}");
		w.print(sb);
	}

	static final GroundRoute[] WRITTEN = new GroundRoute[64];

	static GroundRoute routeWritten(int i) {
		return WRITTEN[i];
	}

	static void setRouteWritten(int i, GroundRoute r) {
		WRITTEN[i] = r;
	}
}
