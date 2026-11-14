import com.yourname.radaraddon.ai.ground.GroundBench;
import com.yourname.radaraddon.ai.ground.GroundModel;
import com.yourname.radaraddon.ai.ground.GroundNavBridge;
import com.yourname.radaraddon.ai.ground.GroundState;
import com.yourname.radaraddon.ai.ground.camp.GroundCampLedger;
import com.yourname.radaraddon.ai.ground.camp.GroundCampPlan;
import com.yourname.radaraddon.ai.ground.camp.GroundCampPlatoons;
import com.yourname.radaraddon.ai.ground.camp.GroundCampRules;
import com.yourname.radaraddon.ai.ground.camp.GroundRayTrim;
import com.yourname.radaraddon.ai.ground.camp.GroundVirtualMarch;
import com.yourname.radaraddon.ai.ground.gun.GroundGunSpec;
import com.yourname.radaraddon.ai.ground.gun.GroundGunnery;
import com.yourname.radaraddon.ai.ground.nav.GroundContact;
import com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent;
import com.yourname.radaraddon.ai.ground.nav.GroundNavBudget;
import com.yourname.radaraddon.ai.ground.nav.GroundNavMap;
import com.yourname.radaraddon.ai.ground.nav.GroundNavMath;
import com.yourname.radaraddon.ai.ground.nav.GroundNavPilot;
import com.yourname.radaraddon.ai.ground.nav.GroundNavRules;
import com.yourname.radaraddon.ai.ground.nav.GroundNavState;
import com.yourname.radaraddon.ai.ground.nav.GroundPlatoon;
import com.yourname.radaraddon.ai.ground.nav.GroundReservations;
import com.yourname.radaraddon.ai.ground.tac.GroundMode;
import com.yourname.radaraddon.ai.ground.tac.GroundObs;
import com.yourname.radaraddon.ai.ground.tac.GroundPicture;
import com.yourname.radaraddon.ai.ground.tac.GroundPlatoonNet;
import com.yourname.radaraddon.ai.ground.tac.GroundRoadGraph;
import com.yourname.radaraddon.ai.ground.tac.GroundSightBudget;
import com.yourname.radaraddon.ai.ground.tac.GroundTacRules;
import com.yourname.radaraddon.ai.ground.tac.GroundTactician;
import com.yourname.radaraddon.ai.ground.tac.GroundTrack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * GV-5 offline bench (PL-007 L8, tools/ai/test_ground_campaign.py):
 * <ol>
 * <li>{@code unit}: pure checks of the platoon split, the real / virtual plan (range, hysteresis, cap, swap, fighting, hits, retry),
 * the virtual march, the own-hull ray trim and verdicts, the spawn ring, the lifecycle ledger. Lines {@code C name 0|1}.</li>
 * <li>{@code cycle}: the GV-5 director's lifecycle on a stand-in world (hull table that survives "restarts", build queue with a failure,
 * static T-72 blocks that need loaded chunks, a scripted player, kills, ground_ai 0 / 1, a hull in another dimension, hulls that load
 * late after a restart). The mini director below mirrors CampaignGroundTanks.plan / stepBuilds / died / revertAll step for step and
 * takes every decision from the same pure classes. Lines {@code M camp_cycle key value}.</li>
 * <li>{@code eight [rays]}: 8 real T-72s (2 platoons × 4, GV-2 formations) with GV-1 tanks, GV-2 nav, GV-3 gunnery, GV-4 tactics,
 * against 3 scripted players: per-tank main-thread ms, nav sum per tick, rays per tick against the shared quota.
 * Lines {@code M camp_eight_<rays> key value}.</li>
 * </ol>
 */
public final class GroundCampBench {
	static final double DT = 0.05;
	static final boolean DEBUG = System.getenv("GV5_DEBUG") != null;
	static boolean ROTATE = System.getenv("GV5_NOROTATE") == null;

	public static void main(String[] args) throws Exception {
		String mode = args.length > 0 ? args[0] : "all";
		StringBuilder sb = new StringBuilder();
		if (mode.equals("all") || mode.equals("unit")) unit(sb);
		if (mode.equals("all") || mode.equals("cycle")) cycle(sb);
		if (mode.equals("all") || mode.equals("cycle") || mode.equals("turret")) turret(sb);
		if (mode.equals("all") || mode.equals("eight")) {
			m(sb, "camp_calib", "ms", GroundNavHarness.calibrate());
			String list = args.length > 1 ? args[1] : "6,8,1000,8c,8f,8s";
			for (String r : list.split(",")) {
				boolean cap = r.endsWith("c"), fixed = r.endsWith("f"), starve = r.endsWith("s");
				eight(sb, Integer.parseInt(cap || fixed || starve ? r.substring(0, r.length() - 1) : r), cap, fixed, starve);
			}
		}
		sb.append("DONE\n");
		System.out.print(sb);
	}

	static void c(StringBuilder sb, String name, boolean ok) {
		sb.append("C ").append(name).append(' ').append(ok ? 1 : 0).append('\n');
	}

	static void m(StringBuilder sb, String scen, String key, double v) {
		sb.append("M ").append(scen).append(' ').append(key).append(' ').append(String.format(Locale.ROOT, "%.6g", v)).append('\n');
	}

	// ================================================================== 1 unit checks

	static void unit(StringBuilder sb) {
		c(sb, "platoon_sizes", Arrays.equals(GroundCampPlatoons.sizes(5, 4), new int[] {3, 2}) && Arrays.equals(GroundCampPlatoons.sizes(6, 4), new int[] {3, 3})
				&& Arrays.equals(GroundCampPlatoons.sizes(7, 4), new int[] {4, 3}) && Arrays.equals(GroundCampPlatoons.sizes(8, 4), new int[] {4, 4})
				&& Arrays.equals(GroundCampPlatoons.sizes(4, 4), new int[] {4}) && Arrays.equals(GroundCampPlatoons.sizes(9, 4), new int[] {3, 3, 3})
				&& Arrays.equals(GroundCampPlatoons.sizes(1, 4), new int[] {1}) && GroundCampPlatoons.sizes(0, 4).length == 0);
		c(sb, "platoon_assign", Arrays.equals(GroundCampPlatoons.assign(5, 4), new int[] {0, 0, 0, 1, 0, 2, 1, 0, 1, 1}));
		GroundCampRules r = new GroundCampRules();
		// one platoon of 4: near → materialise, out of liveNear → keep virtual
		c(sb, "plan_near", plan1(r, 700, false, false, false, -100000, 0, 0) == GroundCampPlan.MATERIALIZE
				&& plan1(r, 900, false, false, false, -100000, 0, 0) == GroundCampPlan.KEEP);
		// hysteresis: a real platoon at 1000 m stays real; past liveFar it goes only after farHoldTicks
		long[] far = {-1};
		boolean h1 = decide1(r, 0, 1000, true, false, false, -100000, far, 0, 4) == GroundCampPlan.KEEP && far[0] == -1;
		boolean h2 = decide1(r, 100, 1200, true, false, false, -100000, far, 0, 4) == GroundCampPlan.KEEP && far[0] == 100;
		boolean h3 = decide1(r, 100 + r.farHoldTicks - 1, 1200, true, false, false, -100000, far, 0, 4) == GroundCampPlan.KEEP;
		boolean h4 = decide1(r, 100 + r.farHoldTicks, 1200, true, false, false, -100000, far, 0, 4) == GroundCampPlan.VIRTUALIZE;
		long[] far2 = {50};
		boolean h5 = decide1(r, 5000, 900, true, false, false, -100000, far2, 0, 4) == GroundCampPlan.KEEP && far2[0] == -1;
		c(sb, "plan_hysteresis", h1 && h2 && h3 && h4 && h5);
		long[] far3 = {0};
		c(sb, "plan_fighting", decide1(r, 5000, 1500, true, false, true, -100000, far3, 0, 4) == GroundCampPlan.KEEP);
		long[] far4 = {0};
		c(sb, "plan_recent_hit", decide1(r, 5000, 1500, true, false, false, 5000 - r.keepAfterHitTicks + 1, far4, 0, 4) == GroundCampPlan.KEEP
				&& decide1(r, 5000, 1500, true, false, false, 5000 - r.keepAfterHitTicks, new long[] {0}, 0, 4) == GroundCampPlan.VIRTUALIZE);
		c(sb, "plan_busy_retry", plan1(r, 300, false, true, false, -100000, 0, 0) == GroundCampPlan.KEEP
				&& plan1(r, 300, false, false, false, -100000, 99999, 0) == GroundCampPlan.KEEP);
		{   // cap: three virtual platoons of 4 near, nothing real → the two nearest only
			int[] out = GroundCampPlan.decide(r, 1000, 3, new double[] {300, 100, 200}, new double[3], new int[] {4, 4, 4}, new boolean[3], new boolean[3],
					new boolean[3], new long[] {-100000, -100000, -100000}, new long[] {-1, -1, -1}, new long[3], 0, new double[] {0}, new double[] {0}, 1);
			c(sb, "plan_cap", out[1] == GroundCampPlan.MATERIALIZE && out[2] == GroundCampPlan.MATERIALIZE && out[0] == GroundCampPlan.KEEP);
		}
		{   // swap: 8 real (an idle one at 950 m, a fighting one at 300 m), a virtual one at 400 m → the idle far one gives its slots
			int[] out = GroundCampPlan.decide(r, 1000, 3, new double[] {950, 300, 400}, new double[3], new int[] {4, 4, 4}, new boolean[] {true, true, false},
					new boolean[3], new boolean[] {false, true, false}, new long[] {-100000, -100000, -100000}, new long[] {-1, -1, -1}, new long[3], 8,
					new double[] {0}, new double[] {0}, 1);
			c(sb, "plan_swap", out[0] == GroundCampPlan.VIRTUALIZE && out[1] == GroundCampPlan.KEEP && out[2] == GroundCampPlan.MATERIALIZE);
		}
		{   // no players → nothing becomes real
			int[] out = GroundCampPlan.decide(r, 0, 1, new double[] {0}, new double[] {0}, new int[] {3}, new boolean[1], new boolean[1], new boolean[1],
					new long[] {-100000}, new long[] {-1}, new long[1], 0, new double[0], new double[0], 0);
			c(sb, "plan_no_players", out[0] == GroundCampPlan.KEEP);
		}
		// virtual march on an L-shaped road: road speed, column behind the leader, arrival
		GroundRoadGraph g = new GroundRoadGraph();
		int a = g.addVertex(0, 0), b = g.addVertex(400, 0), cc = g.addVertex(400, 400);
		g.addEdge(a, b, null);
		g.addEdge(b, cc, null);
		GroundVirtualMarch vm = new GroundVirtualMarch();
		vm.plan(g, 0, 0, 400, 400, r);
		for (int i = 0; i < 10; i++) vm.advance(1.0, r);
		double[] p0 = new double[3], p1 = new double[3];
		vm.member(0, r, p0);
		vm.member(1, r, p1);
		boolean along = Math.abs(p0[0] - 80) < 1e-6 && Math.abs(p0[1]) < 1e-6 && Math.abs(p1[0] - 65) < 1e-6 && Math.abs(p1[1]) < 1e-6;
		c(sb, "march_road", vm.road && Math.abs(vm.length - 800) < 1.0 && along && !vm.arrived());
		for (int i = 0; i < 95; i++) vm.advance(1.0, r);
		vm.member(0, r, p0);
		c(sb, "march_arrive", vm.arrived() && Math.abs(p0[0] - 400) < 1e-6 && Math.abs(p0[1] - 400) < 1e-6);
		GroundVirtualMarch off = new GroundVirtualMarch();
		off.plan(null, 0, 0, 300, 400, r);
		off.advance(10.0, r);
		off.member(0, r, p0);
		c(sb, "march_offroad", !off.road && Math.abs(off.length - 500) < 1e-6 && Math.abs(Math.hypot(p0[0], p0[1]) - 10 * r.virtualOff) < 1e-6);
		// own-hull ray trim
		c(sb, "ray_start_inside", Math.abs(GroundRayTrim.passT(1, 1, 1, 11, 1, 1, 0, 0, 0, 2, 2, 2) - 0.1) < 1e-9);
		double dip = GroundRayTrim.passT(-5, 3, 1, 5, -1, 1, -1, 0, 0, 1, 2, 2);
		c(sb, "ray_dip_through", dip > 0.5 && dip < 0.7);
		c(sb, "ray_miss", GroundRayTrim.passT(5, 5, 5, 10, 10, 10, 0, 0, 0, 2, 2, 2) == 0.0 && GroundRayTrim.passT(-5, 3, 1, 5, 3, 1, -1, 0, 0, 1, 2, 2) == 0.0);
		c(sb, "ray_end_inside", GroundRayTrim.passT(-5, 1, 1, 1, 1, 1, 0, 0, 0, 2, 2, 2) == 1.0);
		c(sb, "ray_verdict", GroundRayTrim.verdict(false, 0, 7, false, 0) == GroundRayTrim.CLEAR
				&& GroundRayTrim.verdict(true, 7, 7, false, 0) == GroundRayTrim.RETRY
				&& GroundRayTrim.verdict(true, 7, 7, false, GroundRayTrim.MAX_RETRIES) == GroundRayTrim.BLOCKED
				&& GroundRayTrim.verdict(true, 9, 7, true, 0) == GroundRayTrim.CLEAR
				&& GroundRayTrim.verdict(true, 9, 7, false, 0) == GroundRayTrim.BLOCKED
				&& GroundRayTrim.verdict(true, 0, 7, false, 0) == GroundRayTrim.BLOCKED
				&& GroundRayTrim.verdict(true, 0, 0, true, 0) == GroundRayTrim.BLOCKED);
		c(sb, "ray_sight_own_hull", ownHullSight());
		// spawn ring: unique offsets, 4 rings of 8, out to 24 m
		boolean uniq = true;
		double maxR = 0;
		List<String> seen = new ArrayList<>();
		for (int i = 0; i < r.spotCandidates(); i++) {
			double[] o = r.spotOffset(i);
			String k = Math.round(o[0] * 10) + "," + Math.round(o[1] * 10);
			if (seen.contains(k)) uniq = false;
			seen.add(k);
			maxR = Math.max(maxR, Math.hypot(o[0], o[1]));
		}
		c(sb, "spawn_ring", uniq && r.spotCandidates() == 33 && Math.abs(maxR - 24) < 1e-9 && r.spotOffset(33) == null);
		// ledger
		c(sb, "ledger_reload", GroundCampLedger.reload(true, false, -1, 0, 200) == GroundCampLedger.ATTACH
				&& GroundCampLedger.reload(false, false, -1, 0, 200) == GroundCampLedger.WAIT
				&& GroundCampLedger.reload(false, false, 0, 199, 200) == GroundCampLedger.WAIT
				&& GroundCampLedger.reload(false, false, 0, 200, 200) == GroundCampLedger.TO_VIRTUAL
				&& GroundCampLedger.reload(true, true, -1, 0, 200) == GroundCampLedger.TO_VIRTUAL);
		c(sb, "ledger_orphan", GroundCampLedger.orphanHull(5, 0, false) == 5 && GroundCampLedger.orphanHull(5, 5, false) == 0
				&& GroundCampLedger.orphanHull(5, 0, true) == 0 && GroundCampLedger.orphanHull(0, 0, false) == 0);
		c(sb, "ledger_build_done", GroundCampLedger.buildDone(true, true, true, true) == GroundCampLedger.BIND
				&& GroundCampLedger.buildDone(true, true, false, true) == GroundCampLedger.DELETE
				&& GroundCampLedger.buildDone(true, false, true, true) == GroundCampLedger.DELETE
				&& GroundCampLedger.buildDone(true, true, true, false) == GroundCampLedger.DELETE
				&& GroundCampLedger.buildDone(false, true, true, true) == GroundCampLedger.DELETE_RETRY);
		c(sb, "ledger_may_build", GroundCampLedger.mayBuild(true, false, 0, false, false) && !GroundCampLedger.mayBuild(true, true, 9, false, false)
				&& !GroundCampLedger.mayBuild(true, false, 9, false, false) && !GroundCampLedger.mayBuild(true, false, 0, true, false)
				&& !GroundCampLedger.mayBuild(true, false, 0, false, true) && !GroundCampLedger.mayBuild(false, false, 0, false, false));
		c(sb, "ledger_wreck", GroundCampLedger.layWreck(false, true, 0, true, false) && !GroundCampLedger.layWreck(true, true, 5, true, false)
				&& GroundCampLedger.layWreck(false, false, 0, true, false) && !GroundCampLedger.layWreck(false, false, 0, false, false)
				&& !GroundCampLedger.layWreck(false, false, 0, true, true));
		c(sb, "ledger_static_block", GroundCampLedger.removeStaticBlock(true, true, false) && !GroundCampLedger.removeStaticBlock(false, true, false)
				&& !GroundCampLedger.removeStaticBlock(true, true, true) && !GroundCampLedger.removeStaticBlock(true, false, false));
		c(sb, "ledger_turret_breaker", !GroundCampLedger.turretTrips(r, 2) && GroundCampLedger.turretTrips(r, 3)
				&& GroundCampLedger.turretPause(r, 0) == 12000 && GroundCampLedger.turretPause(r, 1) == 24000
				&& GroundCampLedger.turretPause(r, 3) == 72000 && GroundCampLedger.turretPause(r, 9) == 72000);
		c(sb, "ledger_retry", GroundCampLedger.retryDelay(r, 1) == 200 && GroundCampLedger.retryDelay(r, 5) == 2400 && GroundCampLedger.retryDelay(r, 9) == 2400);
	}

	static int plan1(GroundCampRules r, double dist, boolean live, boolean busy, boolean fighting, long lastHit, long retryAt, int liveCount) {
		return GroundCampPlan.decide(r, 1000, 1, new double[] {dist}, new double[] {0}, new int[] {4}, new boolean[] {live}, new boolean[] {busy},
				new boolean[] {fighting}, new long[] {lastHit}, new long[] {-1}, new long[] {retryAt}, liveCount, new double[] {0}, new double[] {0}, 1)[0];
	}

	static int decide1(GroundCampRules r, long now, double dist, boolean live, boolean busy, boolean fighting, long lastHit, long[] far, long retryAt, int liveCount) {
		return GroundCampPlan.decide(r, now, 1, new double[] {dist}, new double[] {0}, new int[] {4}, new boolean[] {live}, new boolean[] {busy},
				new boolean[] {fighting}, new long[] {lastHit}, far, new long[] {retryAt}, liveCount, new double[] {0}, new double[] {0}, 1)[0];
	}

	/**
	 * The GroundTacSight procedure on a stand-in VS world: own hull = an 8 × 2.7 × 5 box of blocks whose top (67.2) is above the eye
	 * (ground 64 + GroundTacRules.eyeHeight 3); a target vehicle hull 300 m out. Without the trim every ray toward a lower target hits the own deck; with it the
	 * ray is clear to a foot target, clear to the vehicle (its own hull ends the ray), blocked by a wall.
	 */
	static boolean ownHullSight() {
		double[] own = {-4, 64.5, -2.5, 4, 67.2, 2.5};   // hull blocks (the turret contraption is an entity: not in the clip)
		double[] tgt = {296, 63, -3, 304, 66, 3};
		double[] wall = {150, 63, 5, 151, 70, 40};
		double ex = 0, ey = 67, ez = 0;
		boolean footClear = sightRay(ex, ey, ez, 300, 63.9, 0, own, tgt, wall, 7, true);
		boolean vehClear = sightRay(ex, ey, ez, 300, 64.5, 0, own, tgt, wall, 7, true);
		boolean wallBlocks = !sightRay(ex, ey, ez, 300, 63.9, 30, own, tgt, wall, 7, true);
		boolean untrimmedBlocked = !sightRay(ex, ey, ez, 300, 63.9, 0, own, tgt, wall, 7, false);
		boolean nearDown = sightRay(ex, ey, ez, 12, 63.5, 0, own, tgt, wall, 7, true);   // a person 12 m off the nose, ray over the deck
		return footClear && vehClear && wallBlocks && untrimmedBlocked && nearDown;
	}

	/** First box hit along the segment (1 cm steps), as VS's clip would report: 0 none, 7 own, 9 target, 1 terrain wall. */
	static long clip(double ax, double ay, double az, double bx, double by, double bz, double[] own, double[] tgt, double[] wall, double[] at) {
		double len = Math.sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay) + (bz - az) * (bz - az));
		int n = Math.max(1, (int) Math.ceil(len / 0.01));
		for (int i = 0; i <= n; i++) {
			double f = (double) i / n, x = ax + (bx - ax) * f, y = ay + (by - ay) * f, z = az + (bz - az) * f;
			long hit = in(own, x, y, z) ? 7 : in(tgt, x, y, z) ? 9 : in(wall, x, y, z) ? 1 : 0;
			if (hit != 0) {
				at[0] = x;
				at[1] = y;
				at[2] = z;
				return hit;
			}
		}
		return 0;
	}

	static boolean in(double[] b, double x, double y, double z) {
		return x > b[0] && x < b[3] && y > b[1] && y < b[4] && z > b[2] && z < b[5];
	}

	/** GroundTacSight.rayClear's own-hull handling (passT skip, verdict loop) against {@link #clip}. */
	static boolean sightRay(double ax, double ay, double az, double bx, double by, double bz, double[] own, double[] tgt, double[] wall, long ownId, boolean trim) {
		double sx = ax, sy = ay, sz = az;
		if (trim) {
			double t = GroundRayTrim.passT(ax, ay, az, bx, by, bz, own[0] - 0.25, own[1] - 0.25, own[2] - 0.25, own[3] + 0.25, own[4] + 0.25, own[5] + 0.25);
			if (t >= 1.0) return true;
			if (t > 0) {
				sx = ax + (bx - ax) * t;
				sy = ay + (by - ay) * t;
				sz = az + (bz - az) * t;
			}
		}
		double[] at = new double[3];
		for (int retry = 0; ; retry++) {
			long hit = clip(sx, sy, sz, bx, by, bz, own, tgt, wall, at);
			boolean endIn = hit == 9 && GroundRayTrim.inside(bx, by, bz, tgt[0], tgt[1], tgt[2], tgt[3], tgt[4], tgt[5], 1.0);
			int v = GroundRayTrim.verdict(hit != 0, hit == 1 ? 0 : hit, trim ? ownId : 0, endIn, retry);
			if (v == GroundRayTrim.CLEAR) return true;
			if (v == GroundRayTrim.BLOCKED) return false;
			double dx = bx - at[0], dy = by - at[1], dz = bz - at[2], l = Math.sqrt(dx * dx + dy * dy + dz * dz);
			sx = at[0] + dx / l * GroundRayTrim.STEP_PAST;
			sy = at[1] + dy / l * GroundRayTrim.STEP_PAST;
			sz = at[2] + dz / l * GroundRayTrim.STEP_PAST;
		}
	}

	// ================================================================== 2 lifecycle on a stand-in world

	/** What the campaign unit saves (CampaignUnit fields GV-5 reads / writes). */
	static final class SimUnit {
		final int id, node;
		double x, z, homeX, homeZ;
		boolean alive = true, live;
		long shipId, gvTel, gvBuild;
		String task = "PATROL", diag = "";
		boolean staticBlock;   // CampaignNode.blocks holds its pad root (old static T-72)

		SimUnit(int id, int node, double x, double z) {
			this.id = id;
			this.node = node;
			this.x = this.homeX = x;
			this.z = this.homeZ = z;
		}

		SimUnit copy() {
			SimUnit u = new SimUnit(id, node, homeX, homeZ);
			u.x = x;
			u.z = z;
			u.alive = alive;
			u.live = live;
			u.shipId = shipId;
			u.gvTel = gvTel;
			u.gvBuild = gvBuild;
			u.task = task;
			u.diag = diag;
			u.staticBlock = staticBlock;
			return u;
		}
	}

	/** A hull in the VS world (survives restarts); {@code owner} = the unit it was built for, {@code elsewhere} = another dimension. */
	static final class SimHull {
		final long id;
		final int owner;
		double x, z;
		boolean elsewhere;

		SimHull(long id, int owner, double x, double z) {
			this.id = id;
			this.owner = owner;
			this.x = x;
			this.z = z;
		}
	}

	/** A build in flight: its hull appears one tick after the start (GV-3 step 0), done at {@code doneAt}, fails when {@code fail}. */
	static final class SimBuild {
		long hull, start, doneAt;
		int owner;
		/** {@code turret}: GV-8 — the hull was made, the turret would not assemble (GV-3 gives up after 40 attempts). */
		boolean fail, turret;
	}

	/** Runtime (CampaignGroundTank): lost on a restart. */
	static final class SimRt {
		SimBuild build;
		boolean tac;
		long attachSince = -1;
		long platoon;
		int rank;
	}

	static final class SimPlatoon {
		final long key;
		final int node;
		final List<SimUnit> members = new ArrayList<>();
		boolean real;
		long farSince = -1, retryAt;
		int fails;
		double homeX, homeZ;
		final GroundVirtualMarch march = new GroundVirtualMarch();

		SimPlatoon(long key, int node) {
			this.key = key;
			this.node = node;
		}
	}

	/** Stand-in world + mini director (mirrors CampaignGroundTanks). */
	static final class Sim {
		final GroundCampRules r = new GroundCampRules();
		final List<SimUnit> units = new ArrayList<>();
		final Map<Long, SimHull> hulls = new LinkedHashMap<>();
		final Map<Integer, SimRt> rts = new HashMap<>();
		final Map<Long, SimPlatoon> platoons = new LinkedHashMap<>();
		final List<double[]> wrecks = new ArrayList<>();
		/** CampaignGroundTanks.ABANDONED: builds nobody wants any more, deleted when they end. */
		final List<SimBuild> abandoned = new ArrayList<>();
		final double[][] nodes = {{0, 0}, {3000, 0}};
		final boolean[] battle = new boolean[2];
		GroundRoadGraph roads;
		boolean groundAi = true;
		long offAt = Long.MAX_VALUE;
		long clock, nextHull = 100;
		double playerX = -3000, playerZ = 0;
		boolean player = true;
		int buildFailOnce = -1;
		/** GV-8: every build's turret fails; the breaker (CampaignGroundTanks.turretFailed) mirrored. */
		boolean turretFailAlways;
		int turretFailsInRow, turretTrips;
		long pauseUntil = Long.MIN_VALUE, lastPause;
		int hullsWhilePaused;
		/** After a restart, hulls are visible only from this tick (VS loads ships lazily). */
		long hullsVisibleAt;
		// metrics
		int maxHullsPerUnit, buildsStarted, maxLive, staticPlaced;
		int deletedElsewhere, hullsWhileOff;

		boolean loaded(double x, double z) {
			return player && Math.hypot(playerX - x, playerZ - z) <= 600;
		}

		SimHull hull(long id) {
			SimHull h = hulls.get(id);
			return h == null || clock < hullsVisibleAt ? null : h;
		}

		SimRt rt(SimUnit u) {
			SimRt rt = rts.get(u.id);
			if (rt == null) {
				rt = new SimRt();
				rts.put(u.id, rt);
			}
			return rt;
		}

		void deleteHull(long id) {
			SimHull h = hulls.get(id);
			if (h != null && h.elsewhere) deletedElsewhere++;
			hulls.remove(id);
		}

		/** CampaignGroundTanks.enabled: config on and the GV-8 turret breaker closed. */
		boolean enabled() {
			return groundAi && clock >= pauseUntil;
		}

		/** One campaign tick. */
		void tick() {
			clock++;
			if (!enabled()) {
				if (!rts.isEmpty() && clock % 20 == 0) revertAll();
				sweepAbandoned();
				// CampaignBases: static blocks laid for T-72s near a player (one a second)
				if (clock % 20 == 0) for (SimUnit u : units) if (u.alive && !u.staticBlock && loaded(u.x, u.z)) {
					u.staticBlock = true;
					staticPlaced++;
					break;
				}
				measure();
				return;
			}
			if (clock % 20 == 0) plan();
			stepBuilds();
			for (SimPlatoon p : platoons.values()) {
				if (!p.real) continue;
				for (SimUnit u : p.members) {
					SimRt rt = rt(u);
					if (!rt.tac) continue;
					SimHull h = hull(u.shipId);
					if (h == null || h.elsewhere) {
						if (clock >= hullsVisibleAt) {   // lost(): virtual, nothing deleted
							rt.tac = false;
							u.shipId = 0;
							u.live = false;
							u.gvTel = 0;
						}
						continue;
					}
					// the hull drives toward its leader's goal (stand-in for the GV-4 unit): 2 m/s
					double gx = Double.isNaN(goal(p)[0]) ? u.homeX : goal(p)[0], gz = Double.isNaN(goal(p)[1]) ? u.homeZ : goal(p)[1];
					double dx = gx - h.x, dz = gz - h.z, d = Math.hypot(dx, dz);
					if (d > 20 && !"GV_HOLD".equals(u.task)) {
						h.x += dx / d * 2 * DT;
						h.z += dz / d * 2 * DT;
					}
					if (clock % 4 == 0) {
						u.x = h.x;
						u.z = h.z;
					}
				}
			}
			measure();
		}

		double[] goal(SimPlatoon p) {
			return battle[p.node] ? nodes[p.node] : new double[] {Double.NaN, Double.NaN};
		}

		void measure() {
			Map<Integer, Integer> per = new HashMap<>();
			int live = 0;
			for (SimHull h : hulls.values()) {
				if (h.elsewhere) continue;
				per.merge(h.owner, 1, Integer::sum);
			}
			for (int v : per.values()) maxHullsPerUnit = Math.max(maxHullsPerUnit, v);
			for (SimUnit u : units) if (u.live) live++;
			for (SimRt rt : rts.values()) if (rt.build != null) live++;
			maxLive = Math.max(maxLive, live);
			if (!groundAi && clock - offAt > 40) {
				for (SimHull h : hulls.values()) if (!h.elsewhere && !abandonedInFlight(h.id)) hullsWhileOff++;
			}
			if (groundAi && clock < pauseUntil && clock - (pauseUntil - lastPause) > 40) {
				for (SimHull h : hulls.values()) if (!h.elsewhere && !abandonedInFlight(h.id)) hullsWhilePaused++;
			}
		}

		void plan() {
			Map<Integer, List<SimUnit>> groups = new LinkedHashMap<>();
			for (SimUnit u : units) {
				if (!u.alive) continue;
				groups.computeIfAbsent(u.node, k -> new ArrayList<>()).add(u);
			}
			for (SimPlatoon p : platoons.values()) p.members.clear();
			List<Long> keys = new ArrayList<>();
			for (Map.Entry<Integer, List<SimUnit>> g : groups.entrySet()) {
				List<SimUnit> list = g.getValue();
				list.sort((x, y) -> Integer.compare(x.id, y.id));
				int[] a = GroundCampPlatoons.assign(list.size(), r.platoonMax);
				for (int i = 0; i < list.size(); i++) {
					SimUnit u = list.get(i);
					long key = g.getKey() * 16L + a[2 * i];
					SimPlatoon p = platoons.computeIfAbsent(key, k -> new SimPlatoon(k, g.getKey()));
					keys.add(key);
					SimRt rt = rt(u);
					rt.platoon = key;
					rt.rank = a[2 * i + 1];
					p.members.add(u);
					if (rt.rank == 0) {
						p.homeX = u.homeX;
						p.homeZ = u.homeZ;
					}
					// migrate
					if (u.staticBlock && loaded(u.x, u.z)) {
						if (GroundCampLedger.removeStaticBlock(true, true, false)) u.staticBlock = false;
						else u.diag = "static block kept";
					}
					// orphan build hull
					if (u.gvBuild != 0 && rt.build == null && !abandonedInFlight(u.gvBuild)) {
						long id = GroundCampLedger.orphanHull(u.gvBuild, u.shipId, false);
						u.gvBuild = 0;
						if (id != 0 && hulls.containsKey(id) && !hulls.get(id).elsewhere) deleteHull(id);
					}
					// reload attach
					if (u.live && !rt.tac && rt.build == null) {
						SimHull h = hull(u.shipId);
						boolean elsewhere = h != null && h.elsewhere;
						int v = GroundCampLedger.reload(h != null, elsewhere, rt.attachSince, clock, r.attachGraceTicks);
						if (v == GroundCampLedger.ATTACH) {
							rt.tac = true;
							rt.attachSince = -1;
							p.real = true;
						} else {
							if (rt.attachSince < 0) rt.attachSince = clock;
							if (v == GroundCampLedger.TO_VIRTUAL) {
								if (!elsewhere && hulls.containsKey(u.shipId)) deleteHull(u.shipId);
								u.live = false;
								u.shipId = 0;
								u.gvTel = 0;
							} else p.real = true;
						}
					}
				}
			}
			platoons.keySet().retainAll(keys);
			List<SimPlatoon> ps = new ArrayList<>(platoons.values());
			int n = ps.size(), liveCount = 0;
			double[] px = new double[n], pz = new double[n];
			int[] members = new int[n];
			boolean[] live = new boolean[n], busy = new boolean[n], fighting = new boolean[n];
			long[] lastHit = new long[n], far = new long[n], retry = new long[n];
			for (int i = 0; i < n; i++) {
				SimPlatoon p = ps.get(i);
				members[i] = p.members.size();
				live[i] = p.real;
				lastHit[i] = -100000;
				far[i] = p.farSince;
				retry[i] = p.retryAt;
				double sx = 0, sz = 0;
				int k = 0;
				for (SimUnit u : p.members) {
					SimRt rt = rt(u);
					if (rt.build != null || u.live && !rt.tac || u.staticBlock) busy[i] = true;
					if (rt.build != null || u.live) liveCount++;
					if (k == 0 || p.real) {
						sx += u.x;
						sz += u.z;
						k++;
					}
				}
				px[i] = k == 0 ? p.homeX : sx / k;
				pz[i] = k == 0 ? p.homeZ : sz / k;
				if (!p.real) virtualMarch(p);
			}
			double[] plx = player ? new double[] {playerX} : new double[0], plz = player ? new double[] {playerZ} : new double[0];
			int[] out = GroundCampPlan.decide(r, clock, n, px, pz, members, live, busy, fighting, lastHit, far, retry, liveCount, plx, plz, plx.length);
			for (int i = 0; i < n; i++) {
				SimPlatoon p = ps.get(i);
				p.farSince = far[i];
				if (out[i] == GroundCampPlan.MATERIALIZE) p.real = true;
				else if (out[i] == GroundCampPlan.VIRTUALIZE && GroundCampLedger.mayVirtualize(false)) {
					for (SimUnit u : p.members) toVirtual(u);
					p.real = false;
					p.farSince = -1;
					p.march.clear();
				}
			}
		}

		void virtualMarch(SimPlatoon p) {
			if (p.members.isEmpty()) return;
			SimUnit lead = p.members.get(0);
			double[] g = goal(p);
			double gx = Double.isNaN(g[0]) ? p.homeX : g[0], gz = Double.isNaN(g[1]) ? p.homeZ : g[1];
			if (Math.hypot(gx - lead.x, gz - lead.z) < 30 && !p.march.active()) return;
			if (!p.march.active() || Math.hypot(p.march.goalX - gx, p.march.goalZ - gz) > 30) p.march.plan(roads, lead.x, lead.z, gx, gz, r);
			p.march.advance(1.0, r);
			double[] at = new double[3];
			for (SimUnit u : p.members) {
				if (u.live || rt(u).build != null) continue;
				p.march.member(rt(u).rank, r, at);
				u.x = at[0];
				u.z = at[1];
			}
			if (p.march.arrived()) p.march.clear();
		}

		void toVirtual(SimUnit u) {
			SimRt rt = rt(u);
			SimHull h = hulls.get(u.shipId);
			if (h != null) {
				u.x = h.x;
				u.z = h.z;
			}
			rt.tac = false;
			long sid = u.shipId;
			u.shipId = 0;
			u.live = false;
			u.gvTel = 0;
			if (sid != 0 && h != null && !h.elsewhere) deleteHull(sid);
			if (rt.build != null) abandon(rt);
		}

		/** GV-3 step 0: the hull is placed one tick after the request. */
		void grow(SimBuild b) {
			if (b.hull == 0 && clock >= b.start + 1) {
				b.hull = nextHull++;
				SimUnit u = unit(b.owner);
				hulls.put(b.hull, new SimHull(b.hull, b.owner, u == null ? 0 : u.x, u == null ? 0 : u.z));
			}
		}

		SimUnit unit(int id) {
			for (SimUnit u : units) if (u.id == id) return u;
			return null;
		}

		void abandon(SimRt rt) {
			abandoned.add(rt.build);
			rt.build = null;
		}

		boolean abandonedInFlight(long hull) {
			for (SimBuild b : abandoned) if (hull != 0 && b.hull == hull) return true;
			return false;
		}

		void stepBuilds() {
			sweepAbandoned();
			stepOwnBuilds();
		}

		void sweepAbandoned() {
			for (int i = abandoned.size() - 1; i >= 0; i--) {
				SimBuild b = abandoned.get(i);
				grow(b);
				SimUnit u = unit(b.owner);
				if (u != null && b.hull != 0 && u.gvBuild == 0 && u.shipId != b.hull) u.gvBuild = b.hull;
				if (clock < b.doneAt) continue;
				abandoned.remove(i);
				if (b.hull != 0 && (u == null || u.shipId != b.hull)) deleteHull(b.hull);
				if (u != null && u.gvBuild == b.hull) u.gvBuild = 0;
			}
		}

		void stepOwnBuilds() {
			for (SimRt rt : rts.values()) if (rt.build != null) grow(rt.build);
			int active = abandoned.size();
			for (SimRt rt : rts.values()) if (rt.build != null) active++;
			for (SimUnit u : units) {
				SimRt rt = rts.get(u.id);
				if (rt == null || rt.build == null) continue;
				SimBuild b = rt.build;
				if (b.hull != 0 && u.gvBuild != b.hull) u.gvBuild = b.hull;
				if (clock < b.doneAt) continue;
				rt.build = null;
				SimPlatoon p = platoons.get(rt.platoon);
				int v = GroundCampLedger.buildDone(!b.fail, u.alive, p != null && p.real, enabled());
				if (b.turret) {   // CampaignGroundTanks.turretFailed
					turretFailsInRow++;
					if (GroundCampLedger.turretTrips(r, turretFailsInRow)) {
						lastPause = GroundCampLedger.turretPause(r, turretTrips);
						pauseUntil = clock + lastPause;
						turretTrips++;
						turretFailsInRow = 0;
					}
				}
				if (v != GroundCampLedger.BIND) {
					if (b.fail) hulls.remove(b.hull);   // a failed GV-3 build leaves its hull: the director deletes it
					else deleteHull(b.hull);
					u.gvBuild = 0;
					if (v == GroundCampLedger.DELETE_RETRY) {
						p.fails++;
						p.retryAt = clock + GroundCampLedger.retryDelay(r, p.fails);
					}
					continue;
				}
				u.shipId = b.hull;
				u.live = true;
				u.gvTel = b.hull * 7;
				u.gvBuild = 0;
				rt.tac = true;
				p.fails = 0;
				turretFailsInRow = 0;
				turretTrips = 0;
			}
			for (SimPlatoon p : platoons.values()) {
				if (!p.real || clock < p.retryAt) continue;
				for (SimUnit u : p.members) {
					if (active >= r.maxBuilding) return;
					SimRt rt = rt(u);
					if (!GroundCampLedger.mayBuild(u.alive, u.live, u.shipId, rt.build != null, u.staticBlock)) continue;
					if (!loaded(u.x, u.z)) continue;   // spot(): needs loaded chunks
					SimBuild b = new SimBuild();
					b.start = clock;
					b.owner = u.id;
					b.doneAt = clock + 8;
					b.fail = u.id == buildFailOnce || turretFailAlways;
					if (u.id == buildFailOnce) buildFailOnce = -1;
					b.turret = turretFailAlways;
					if (b.turret) b.doneAt = clock + 4 + 40;   // GV-3: 3 steps, then 40 assembly attempts
					rt.build = b;
					buildsStarted++;
					active++;
				}
			}
		}

		/** CampaignCombat.damage → CampaignGroundTanks.died, then CampaignBases.destroy → died again every second. */
		void kill(SimUnit u) {
			u.alive = false;
			died(u);
		}

		void died(SimUnit u) {
			boolean laid = "gv_wreck".equals(u.diag);
			SimRt rt = rts.remove(u.id);
			long sid = u.shipId;
			if (sid != 0) {
				SimHull h = hulls.get(sid);
				if (h != null) {
					u.x = h.x;
					u.z = h.z;
					if (!h.elsewhere) deleteHull(sid);
				}
				u.shipId = 0;
			}
			if (rt != null && rt.build != null) abandon(rt);
			boolean lay = GroundCampLedger.layWreck(laid, rt != null, sid, enabled(), u.staticBlock);
			u.live = false;
			if (!lay) return;
			u.diag = "gv_wreck";
			wrecks.add(new double[] {u.x, u.z});
		}

		void revertAll() {
			for (SimUnit u : units) {
				if (!rts.containsKey(u.id)) continue;
				toVirtual(u);
				if (u.alive) {
					u.x = u.homeX;
					u.z = u.homeZ;
				}
			}
			rts.clear();
			platoons.clear();
		}

		/** Server stop + start: the saved units come back from NBT, the runtime is gone, hulls load late. */
		void restart(long hullDelay) {
			List<SimUnit> saved = new ArrayList<>();
			for (SimUnit u : units) saved.add(u.copy());
			units.clear();
			units.addAll(saved);
			rts.clear();
			platoons.clear();
			abandoned.clear();
			hullsVisibleAt = clock + hullDelay;
		}

		int hullsOf(boolean includeElsewhere) {
			int n = 0;
			for (SimHull h : hulls.values()) if (includeElsewhere || !h.elsewhere) n++;
			return n;
		}

		int liveUnits() {
			int n = 0;
			for (SimUnit u : units) if (u.alive && u.live) n++;
			return n;
		}

		/** Hulls nobody holds (not a unit's shipId, not a build in flight). */
		int orphans() {
			int n = 0;
			for (SimHull h : hulls.values()) {
				if (h.elsewhere) continue;
				boolean held = false;
				for (SimUnit u : units) if (u.shipId == h.id) held = true;
				for (SimRt rt : rts.values()) if (rt.build != null && rt.build.hull == h.id) held = true;
				if (abandonedInFlight(h.id)) held = true;
				if (!held) n++;
			}
			return n;
		}

		void run(long ticks) {
			for (long i = 0; i < ticks; i++) tick();
		}
	}

	static void cycle(StringBuilder sb) {
		String s = "camp_cycle";
		Sim w = new Sim();
		// node 0: 5 T-72s round (0, 0) (3 of them old static blocks); node 1: 5 round (3000, 0), all virtual all along
		double[][] at0 = {{-150, 40}, {-100, -60}, {-40, 120}, {60, -100}, {130, 30}};
		for (int i = 0; i < 5; i++) {
			SimUnit u = new SimUnit(i, 0, at0[i][0], at0[i][1]);
			u.staticBlock = i < 3;
			w.units.add(u);
		}
		for (int i = 0; i < 5; i++) w.units.add(new SimUnit(10 + i, 1, 3000 + at0[i][0], at0[i][1]));
		w.roads = new GroundRoadGraph();
		int a = w.roads.addVertex(-200, 600), b = w.roads.addVertex(3000, 600), c = w.roads.addVertex(3000, 0);
		w.roads.addEdge(a, b, null);
		w.roads.addEdge(b, c, null);
		w.buildFailOnce = 1;
		// phase 1: the player far away → nothing real, static blocks stay (chunks unloaded)
		w.run(600);
		m(sb, s, "hullsFar", w.hullsOf(false));
		m(sb, s, "staticWhileUnloaded", count(w, true, 0));
		// phase 2: the player comes to 400 m west of node 0 → static blocks come off, the 5 become real (2 platoons), one build fails once
		w.playerX = -450;
		w.playerZ = 0;
		w.run(1200);
		m(sb, s, "liveNear", w.liveUnits());
		m(sb, s, "hullsNear", w.hullsOf(false));
		m(sb, s, "migrated", 3 - count(w, true, 0));
		int built = w.buildsStarted;
		m(sb, s, "buildsNear", built);
		// phase 3: restart with all 5 real; hulls load 60 ticks late → re-attach, no new build, no new hull
		int hullsBefore = w.hullsOf(false);
		w.restart(60);
		w.run(400);
		m(sb, s, "buildsAfterReload", w.buildsStarted - built);
		m(sb, s, "liveAfterReload", w.liveUnits());
		m(sb, s, "hullDeltaReload", w.hullsOf(false) - hullsBefore);
		// phase 4: the player leaves → after farHold the platoons go virtual where they stand, hulls deleted
		w.playerX = -5000;
		w.run(1200);
		m(sb, s, "hullsAfterLeave", w.hullsOf(false));
		m(sb, s, "liveAfterLeave", w.liveUnits());
		// phase 5: back, and a restart while builds are in flight → the cut builds' hulls are deleted on load and rebuilt once
		w.playerX = -450;
		w.run(26);   // decision at the next whole second, then 2 builds start
		int inFlight = 0;
		for (SimUnit u : w.units) if (u.gvBuild != 0) inFlight++;
		w.run(1);
		m(sb, s, "buildsInFlightAtStop", inFlight);
		w.restart(0);
		w.run(1000);
		m(sb, s, "liveAfterCutReload", w.liveUnits());
		m(sb, s, "orphansAfterCutReload", w.orphans());
		// phase 6: node 1 under attack → its virtual platoons march along the road toward it… while node 0 stays real
		w.battle[1] = true;
		double x0 = w.units.get(5).x, z0 = w.units.get(5).z;
		w.run(400);
		m(sb, s, "virtualMarched", Math.hypot(w.units.get(5).x - x0, w.units.get(5).z - z0));
		w.battle[1] = false;
		// phase 7: a kill: hull gone, one wreck even though destroy runs every second afterwards
		SimUnit victim = w.units.get(0);
		w.kill(victim);
		for (int i = 0; i < 5; i++) {
			w.run(20);
			w.died(victim);
		}
		m(sb, s, "wrecks", w.wrecks.size());
		m(sb, s, "victimHull", w.hulls.containsKey(victim.shipId) && victim.shipId != 0 ? 1 : 0);
		// phase 8: ground_ai 0 while two builds are in flight → every hull goes, units at home, static blocks laid again
		SimUnit rebuilt = new SimUnit(20, 0, victim.homeX, victim.homeZ);   // repairComponents: a replacement unit
		w.units.add(rebuilt);
		w.run(25);
		w.groundAi = false;
		w.offAt = w.clock;
		w.run(600);
		m(sb, s, "hullsWhenOff", w.hullsOf(false));
		m(sb, s, "hullsWhileOff", w.hullsWhileOff);
		m(sb, s, "staticPlacedWhenOff", w.staticPlaced);
		int atHome = 0;
		for (SimUnit u : w.units) if (u.alive && Math.hypot(u.x - u.homeX, u.z - u.homeZ) < 1e-6) atHome++;
		m(sb, s, "unitsAtHomeWhenOff", atHome);
		// phase 9: ground_ai 1 again → the static blocks come off and the tanks become real again
		w.groundAi = true;
		w.run(1200);
		m(sb, s, "liveWhenBackOn", w.liveUnits());
		m(sb, s, "staticBesideLive", staticBesideLive(w));
		// phase 10: DIM-1: a hull reported in another dimension after a restart → the unit lets it go (never deleted), rebuilt here
		SimUnit ex = null;
		for (SimUnit u : w.units) if (u.alive && u.live) {
			ex = u;
			break;
		}
		if (ex == null) {   // nothing real here: the earlier phases already failed; report the DIM-1 phase as failed, not a crash
			m(sb, s, "elsewhereKept", 0);
			m(sb, s, "elsewhereRebuilt", 0);
			m(sb, s, "elsewhereDeleted", 0);
			ex = w.units.get(0);
		}
		long exHull = ex.shipId;
		if (exHull != 0) {
			w.hulls.get(exHull).elsewhere = true;
			w.restart(0);
			w.run(600);
		}
		if (exHull != 0) {
			m(sb, s, "elsewhereDeleted", w.deletedElsewhere);
			m(sb, s, "elsewhereKept", w.hulls.containsKey(exHull) ? 1 : 0);
			SimUnit ex2 = w.unit(ex.id);   // the restart reloaded the units from their saved copies
			m(sb, s, "elsewhereRebuilt", ex2 != null && ex2.live && ex2.shipId != exHull ? 1 : 0);
		}
		// totals over the whole run
		m(sb, s, "maxHullsPerUnit", w.maxHullsPerUnit);
		m(sb, s, "maxLive", w.maxLive);
		m(sb, s, "orphansEnd", w.orphans());
		int lost = 0;
		for (SimUnit u : w.units) if (u.alive && !u.live && u.node == 0) lost++;
		m(sb, s, "node0VirtualEnd", lost);
		int far1 = 0;
		for (SimUnit u : w.units) if (u.node == 1 && u.live) far1++;
		m(sb, s, "node1LiveEver", far1);
	}

	/**
	 * GV-8: every turret fails (an environment fault, the same on each tank): the breaker pauses ground AI (static T-72s, no hulls)
	 * instead of deleting and rebuilding hulls every few seconds; once the fault is gone the tanks come back after the pause.
	 */
	static void turret(StringBuilder sb) {
		String s = "camp_turret";
		Sim w = new Sim();
		double[][] at0 = {{-150, 40}, {-100, -60}, {-40, 120}, {60, -100}, {130, 30}};
		for (int i = 0; i < 5; i++) w.units.add(new SimUnit(i, 0, at0[i][0], at0[i][1]));
		w.roads = new GroundRoadGraph();
		w.playerX = -450;
		w.playerZ = 0;
		w.turretFailAlways = true;
		w.run(36000);   // 30 min
		m(sb, s, "builds30min", w.buildsStarted);
		m(sb, s, "trips", w.turretTrips);
		m(sb, s, "hullsWhilePaused", w.hullsWhilePaused);
		m(sb, s, "staticWhilePaused", w.staticPlaced);
		m(sb, s, "maxHullsPerUnit", w.maxHullsPerUnit);
		m(sb, s, "orphansPaused", w.orphans());
		// the fault is fixed: after the running pause the static blocks come off and the five become real
		w.turretFailAlways = false;
		w.run((w.pauseUntil > w.clock ? w.pauseUntil - w.clock : 0) + 2400);   // pauseUntil is Long.MIN_VALUE when it never tripped
		m(sb, s, "liveAfterFix", w.liveUnits());
		m(sb, s, "staticBesideLive", staticBesideLive(w));
		m(sb, s, "tripsAfterFix", w.turretTrips);
	}

	static int count(Sim w, boolean staticBlock, int node) {
		int n = 0;
		for (SimUnit u : w.units) if (u.alive && u.node == node && u.staticBlock == staticBlock) n++;
		return n;
	}

	static int staticBesideLive(Sim w) {
		int n = 0;
		for (SimUnit u : w.units) if (u.alive && u.staticBlock && (u.live || u.shipId != 0)) n++;
		return n;
	}

	// ================================================================== 3 eight real tanks: main-thread budget

	/** @param capped GV-2 wall-clock cap 1 ms/tick for all tanks together, as in the game (CampaignGroundTanks: navNanosPerTick) */
	/** @param fixed tanks always ticked in the same order (worst case for the shared local budget: the last tank starves first) */
	/**
	 * @param starve GV-5 / GV-9: the GV-2 local-decision count budget is 0 every tick, so every due local decision is refused and only the
	 *               anti-starvation rule (GroundNavPilot localStarveTicks) lets a tank decide at all: a deterministic repro of local
	 *               starvation that does not hang on the blueprint, firing timing or tick order (the fixed-order run's overlap repro
	 *               stopped reproducing after the GV-9 hull change)
	 */
	static void eight(StringBuilder sb, int raysPerTick, boolean capped, boolean fixed, boolean starve) {
		String s = "camp_eight_" + raysPerTick + (capped ? "_cap" : "") + (fixed ? "_fixed" : "") + (starve ? "_starve" : "");
		boolean rotate = ROTATE && !fixed;
		GroundCampRules cr = new GroundCampRules();
		SynthTerrain t = new SynthTerrain(-160, -160, 640, 560, ScenarioLib.FORD);
		t.computeHardDist();
		GroundChainBench.NavTerrain terrain = new GroundChainBench.NavTerrain(t);
		GroundModel model = GroundModel.T72;
		GroundNavRules rules = new GroundNavRules(model);
		GroundNavBudget budget = new GroundNavBudget();   // count budgets: reproducible (GV-2 lesson); wall clock measured below
		if (capped) budget.nanosPerTick = cr.navNanosPerTick;
		if (starve) budget.localPerTick = 0;
		GroundNavMap map = new GroundNavMap(t, rules);
		GroundTacRules tr = new GroundTacRules();
		// GV-21 P3: the starved run is a stress test of the nav's anti-starvation, not of the tactics - with fire distribution the eight hulls
		// split over their targets and never crowd, and the run lost its signal (the anti-starvation mutant went uncaught); it keeps the
		// crowding fight it was written with
		if (starve) tr.spread = false;
		GroundSightBudget sight = new GroundSightBudget();
		sight.raysPerTick = raysPerTick;
		sight.coarsePerTick = cr.coarsePerTick;
		GroundTacBench.Sight sightPort = new GroundTacBench.Sight(t);
		GroundTacBench.Drv drv = new GroundTacBench.Drv(map, rules, budget);
		int n = 8;
		GroundReservations res = new GroundReservations(16);
		GroundNavPilot[] pilots = new GroundNavPilot[n];
		GroundBench.Tank[] tanks = new GroundBench.Tank[n];
		GroundNavState[] states = new GroundNavState[n];
		GroundTactician[] tacs = new GroundTactician[n];
		GroundTacBench.Nav[] navs = new GroundTacBench.Nav[n];
		GroundTacBench.Turret[] turrets = new GroundTacBench.Turret[n];
		GroundGunnery[] guns = new GroundGunnery[n];
		GroundTacBench.Gun[] gunPorts = new GroundTacBench.Gun[n];
		GroundPicture[] pics = new GroundPicture[n];
		List<GroundTacBench.Shell> shells = new ArrayList<>();
		GroundGunSpec spec = new GroundGunSpec(24.0, 6.0, -6.0, 14.0, GroundGunSpec.T72_DEPRESSION, 5, 180.0, 150, 8.0, -0.05, 0.01, true, 200, 4.0, 39);
		double[][] start = {{-60, 0}, {-75, 12}, {-75, -12}, {-90, 0}, {-60, 220}, {-75, 232}, {-75, 208}, {-90, 220}};
		for (int i = 0; i < n; i++) {
			pilots[i] = new GroundNavPilot(i, model, map, res);
			tanks[i] = new GroundBench.Tank(terrain, start[i][0], start[i][1], GroundNavBridge.navHeadingToYaw(ScenarioLib.EAST), 0.0);
			tanks[i].intent = com.yourname.radaraddon.ai.ground.GroundDriveIntent.STOP;
			states[i] = new GroundNavState();
			tacs[i] = new GroundTactician(i, tr);
			navs[i] = new GroundTacBench.Nav(pilots[i], tanks[i]);
			turrets[i] = new GroundTacBench.Turret(tanks[i], spec, 4321 + i, shells, i);
			guns[i] = new GroundGunnery(turrets[i], spec, 200 + i);
			gunPorts[i] = new GroundTacBench.Gun(guns[i]);
			pics[i] = new GroundPicture();
			pics[i].homeX = i < 4 ? -60 : -60;
			pics[i].homeZ = i < 4 ? 0 : 220;
			pics[i].rank = i % 4;
		}
		GroundPlatoon[] platoons = {new GroundPlatoon(pilots[0], new GroundNavPilot[] {pilots[1], pilots[2], pilots[3]}),
				new GroundPlatoon(pilots[4], new GroundNavPilot[] {pilots[5], pilots[6], pilots[7]})};
		GroundPlatoonNet[] nets = {new GroundPlatoonNet(), new GroundPlatoonNet()};
		for (GroundBench.Tank k : tanks) k.run(2.0);
		GroundContact[] contacts = new GroundContact[16];
		for (int i = 0; i < contacts.length; i++) contacts[i] = new GroundContact();
		List<GroundTacBench.Tgt> tg = new ArrayList<>();
		tg.add(GroundTacBench.foot(1, GroundTacBench.still(250, 10)));
		tg.add(GroundTacBench.vehicle(2, new Mover("ship", 4.0, 6.0, 0.0, 300, -60, 300, 300, 300, -60, 300, 300)));
		tg.add(GroundTacBench.foot(3, new Mover("player", 0.5, 4.0, 0.0, 220, 260, 260, 160, 220, 260, 260, 160)));
		GroundObs[] obs = new GroundObs[tg.size()];
		for (int i = 0; i < obs.length; i++) obs[i] = new GroundObs();
		double[] mv = new double[4];
		double[] fx = new double[3], fz = new double[3];
		double timeLimit = 120.0;
		int maxTicks = (int) (timeLimit * 20);
		double[] tankNs = new double[n], tacNs = new double[n], navNs = new double[n];
		double[] navSumTick = new double[maxTicks], allTick = new double[maxTicks];
		int raysMax = 0;
		long rays = 0;
		int shots = 0, hits = 0, blocked = 0, friendly = 0, overlap = 0, flipped = 0;
		double[] firstShot = new double[n];
		Arrays.fill(firstShot, -1);
		int shooters = 0;
		// warm-up (JIT) excluded from timing: the first 200 ticks
		int warm = 200;
		int measured = 0;
		for (int tick = 0; tick < maxTicks; tick++) {
			double time = tick * DT;
			budget.beginTick();
			sight.beginTick();
			int nObs = 0;
			for (GroundTacBench.Tgt g : tg) {
				g.at(time, t, mv);
				obs[nObs].set(g.id, g.kind, g.x, g.y, g.z, g.vx, 0.0, g.vz, g.radius, g.height, g.agl);
				// GV-14: the node reports its attackers once (every tank senses within the first sense period) — the 8 tanks still go for
				// them together, which is what this budget / collision stress needs; finding them is the vision benches' job
				if (tick < 4) obs[nObs].reportErr = 0.01;
				nObs++;
			}
			long tickNav = 0, tickAll = 0;
			// CampaignGroundTanks.tick order: platoons from a rotating start; per platoon its GV-2 formation (from last tick's pictures), then its
			// tanks from a rotating start (the shared GV-2 local / time budget is not always spent before the same tank gets its turn)
			for (int ii = 0; ii < n; ii++) {
				int pl = ((ii / 4) + (rotate ? tick : 0)) % 2, i = pl * 4 + ((ii % 4) + (rotate ? tick : 0)) % 4;
				if (ii % 4 == 0 && !(pics[pl * 4].t == 0 && tick == 0)) {
					int l0 = pl * 4;
					for (int k = 0; k < 3; k++) {
						fx[k] = pics[l0 + 1 + k].x;
						fz[k] = pics[l0 + 1 + k].z;
					}
					long tf = System.nanoTime();
					platoons[pl].update(pics[l0].x, pics[l0].z, pics[l0].heading, pics[l0].speed, fx, fz, budget);
					tickNav += System.nanoTime() - tf;
				}
				long t0 = System.nanoTime();
				GroundBench.Tank k = tanks[i];
				GroundNavBridge.toNav(k.gs(), k.lastOut, states[i]);
				GroundPicture pc = pics[i];
				pc.t = tick;
				pc.x = states[i].x;
				pc.y = states[i].y;
				pc.z = states[i].z;
				pc.heading = states[i].heading;
				pc.speed = states[i].speed;
				pc.mates = 0;
				pc.matesEngaged = 0;
				int base = i < 4 ? 0 : 4;
				for (int j = base; j < base + 4 && pc.mates < 4; j++) {
					if (j == i) continue;
					pc.mateX[pc.mates] = pics[j].x;
					pc.mateZ[pc.mates] = pics[j].z;
					pc.mates++;
					if (fighting(tacs[j].memory.mode)) pc.matesEngaged++;
				}
				pc.leaderX = pics[base].x;
				pc.leaderZ = pics[base].z;
				int nc = 0;
				for (int j = 0; j < n; j++) {
					if (j == i || Math.hypot(pics[j].x - pc.x, pics[j].z - pc.z) > cr.contactRange) continue;
					GroundContact cc = contacts[nc++];
					double h = pics[j].heading, v = pics[j].speed;
					cc.id = j;
					cc.kind = GroundContact.FRIEND;
					cc.priority = pilots[j].priority;
					cc.x = pics[j].x;
					cc.z = pics[j].z;
					cc.vx = Math.sin(h) * v;
					cc.vz = Math.cos(h) * v;
					cc.radius = rules.halfDiag;
					cc.heading = h;
					cc.halfLength = rules.halfLength;
					cc.halfWidth = rules.halfWidth;
				}
				turrets[i].beTick(tick);
				long t1 = System.nanoTime();
				tacs[i].tick(pc, obs, nObs, sightPort, sight, drv, null, nets[i / 4], i % 4, gunPorts[i], navs[i]);
				long t2 = System.nanoTime();
				if (i % 4 > 0) platoons[i / 4].detached[i % 4 - 1] = fighting(tacs[i].memory.mode);
				guns[i].tick();
				long t3 = System.nanoTime();
				navs[i].drive(states[i], contacts, nc, budget, -1);
				long t4 = System.nanoTime();
				if (tick >= warm) {
					tacNs[i] += t2 - t1;
					navNs[i] += t4 - t3;
					tankNs[i] += t4 - t0;
				}
				tickNav += t4 - t3;
				tickAll += t4 - t0;
			}
			if (tick >= warm) {
				navSumTick[measured] = tickNav / 1e6;
				allTick[measured] = tickAll / 1e6;
				measured++;
			}
			int used = sight.raysUsed();
			raysMax = Math.max(raysMax, used);
			rays += used;
			// shells fired this tick
			for (GroundTacBench.Shell sh : shells) {
				if (sh.tick0 != tick || sh.range > 0) continue;
				GroundTrack tk = tacs[sh.shooter].memory.target();
				GroundTacBench.Tgt target = null;
				for (GroundTacBench.Tgt g : tg) if (tk != null && g.id == tk.id) target = g;
				double[] gw = turrets[sh.shooter].trunnionWorld();
				sh.range = 1;
				if (target != null) sh.losAtFire = GroundTacBench.trueLos(t, gw[0], gw[1] + 0.5, gw[2], target.x, target.y, target.z);
				else sh.losAtFire = true;
				if (!sh.losAtFire) blocked++;
				shots++;
				if (firstShot[sh.shooter] < 0) {
					firstShot[sh.shooter] = time;
					shooters++;
				}
			}
			// shells in flight (CBC drag a = −0.01·v, g −0.05 per tick)
			for (GroundTacBench.Shell sh : shells) {
				if (sh.outcome != 0) continue;
				if (tick - sh.tick0 > 200) {
					sh.outcome = 4;
					continue;
				}
				double ax = -sh.vx * 0.01, ay = -sh.vy * 0.01 - 0.05, az = -sh.vz * 0.01;
				double nx = sh.x + sh.vx + 0.5 * ax, ny = sh.y + sh.vy + 0.5 * ay, nz = sh.z + sh.vz + 0.5 * az;
				for (int q = 1; q <= 16 && sh.outcome == 0; q++) {
					double f = q / 16.0, qx = sh.x + (nx - sh.x) * f, qy = sh.y + (ny - sh.y) * f, qz = sh.z + (nz - sh.z) * f;
					for (GroundTacBench.Tgt g : tg) if (g.dist(qx, qy, qz) <= 0.0) {
						sh.outcome = 1;
						hits++;
					}
					if (sh.outcome != 0) break;
					for (int j = 0; j < n; j++) {
						if (j == sh.shooter) continue;
						GroundState gs = tanks[j].gs();
						if (Math.abs(qx - gs.x()) < 4 && Math.abs(qz - gs.z()) < 4 && qy < gs.y() + 3 && qy > gs.y() - 1) {
							sh.outcome = 3;
							friendly++;
						}
					}
					if (sh.outcome == 0 && qy < GroundTacBench.groundTrue(t, qx, qz)) sh.outcome = 2;
				}
				sh.x = nx;
				sh.y = ny;
				sh.z = nz;
				sh.vx += ax;
				sh.vy += ay;
				sh.vz += az;
			}
			for (int i = 0; i < n; i++) tanks[i].run(DT);
			for (int i = 0; i < n; i++) for (int j = i + 1; j < n; j++) {
				GroundState a = tanks[i].gs(), b = tanks[j].gs();
				double ha = GroundNavBridge.yawToNavHeading(a.yaw()), hb = GroundNavBridge.yawToNavHeading(b.yaw());
				if (GroundNavMath.boxesOverlap(a.x(), a.z(), ha, rules.halfLength, rules.halfWidth, b.x(), b.z(), hb, rules.halfLength, rules.halfWidth, 0.0)) {
					overlap++;
					if (DEBUG) System.err.printf(Locale.ROOT, "overlap t=%.2f %d(%s %s %.1f,%.1f v%.1f) %d(%s %s %.1f,%.1f v%.1f)%n", time, i, tacs[i].memory.mode, pilots[i].mode == 0 ? "" : "nav" + pilots[i].mode,
							a.x(), a.z(), a.speed(), j, tacs[j].memory.mode, "nav" + pilots[j].mode + " face" + navs[j].face + " int" + tanks[j].intent, b.x(), b.z(), b.speed());
				}
			}
		}
		for (GroundBench.Tank k : tanks) if (k.maxRoll > 60 || k.maxPitch > 60) flipped++;
		if (DEBUG) {
			for (int i = 0; i < n; i++) System.err.printf(Locale.ROOT, "pilot %d local %.1f ms search %.1f ms map %.1f ms%n", i, pilots[i].nanosLocal / 1e6, pilots[i].nanosSearch / 1e6, pilots[i].nanosMap / 1e6);
			System.err.printf(Locale.ROOT, "budget local avg %.0f max %d / %d%n", budget.localSum / (double) budget.ticks, budget.localMax, budget.localPerTick);
		}
		double perTank = 0, perTankMax = 0, tacAvg = 0;
		for (int i = 0; i < n; i++) {
			double v = tankNs[i] / 1e6 / measured;
			perTank += v / n;
			perTankMax = Math.max(perTankMax, v);
			tacAvg += tacNs[i] / 1e6 / measured / n;
		}
		double[] navSorted = Arrays.copyOf(navSumTick, measured), allSorted = Arrays.copyOf(allTick, measured);
		Arrays.sort(navSorted);
		Arrays.sort(allSorted);
		double navAvg = 0, allAvg = 0;
		for (int i = 0; i < measured; i++) {
			navAvg += navSumTick[i] / measured;
			allAvg += allTick[i] / measured;
		}
		m(sb, s, "tankMsAvg", perTank);
		m(sb, s, "tankMsMax", perTankMax);
		m(sb, s, "tacMsAvg", tacAvg);
		m(sb, s, "navSumMsAvg", navAvg);
		m(sb, s, "navSumMsP50", navSorted[measured / 2]);
		m(sb, s, "navSumMsP99", navSorted[(int) (measured * 0.99)]);
		m(sb, s, "allMsAvg", allAvg);
		m(sb, s, "allMsP99", allSorted[(int) (measured * 0.99)]);
		m(sb, s, "raysAvg", (double) rays / maxTicks);
		m(sb, s, "raysMax", raysMax);
		m(sb, s, "raysDenied", sight.raysDenied);
		m(sb, s, "raysDeniedFrac", sight.raysDenied / (double) Math.max(1, sight.raysDenied + sight.rays));
		m(sb, s, "shots", shots);
		m(sb, s, "hits", hits);
		m(sb, s, "shooters", shooters);
		double lastFirst = 0;
		for (double f : firstShot) lastFirst = Math.max(lastFirst, f);
		m(sb, s, "firstShotLast", shooters == n ? lastFirst : 999);
		double meanFirst = 0;
		int nf = 0;
		for (double f : firstShot) if (f >= 0) {
			meanFirst += f;
			nf++;
		}
		m(sb, s, "firstShotMean", nf == 0 ? 999 : meanFirst / nf);
		m(sb, s, "blockedShots", blocked);
		m(sb, s, "friendlyHits", friendly);
		m(sb, s, "overlapTicks", overlap);
		double movedMin = Double.MAX_VALUE;
		for (int i = 0; i < n; i++) movedMin = Math.min(movedMin, Math.hypot(pics[i].x - start[i][0], pics[i].z - start[i][1]));
		m(sb, s, "movedMin", movedMin);
		m(sb, s, "flip", flipped);
	}

	static boolean fighting(GroundMode m) {
		return m == GroundMode.ENGAGE || m == GroundMode.SCOOT || m == GroundMode.FLANK || m == GroundMode.CLOSE || m == GroundMode.HOLD || m == GroundMode.SEARCH;
	}
}
