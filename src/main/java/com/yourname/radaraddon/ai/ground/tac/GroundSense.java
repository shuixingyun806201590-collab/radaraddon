package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4 L5 sense (pure, 5 Hz): turns this tick's candidates ({@link GroundObs}, already friend-or-foe filtered by the campaign) into the
 * vehicle's {@link GroundTrack}s with range / aircraft-height rules, confirms line of sight from the eye over the turret to the target
 * (coarse heightmap pass + rationed block ray, {@link GroundLos}), and ages the memory: a track not fixed for {@code memoryTtl} is
 * dropped (the one being searched for is kept until the search ends). Line of sight is checked for the primary target every sense tick and for the other tracks in turn (one per tick), so the
 * rays spent per vehicle stay bounded whatever the number of players in range. Shared (platoon) tracks keep their own position fix but
 * never inherit a line of sight. Top-level class; one per vehicle.
 */
public final class GroundSense {
	private final GroundTacRules rules;
	private int losRoundRobin;
	private final double[] pred = new double[3];
	/** Report: sense ticks run, rays this vehicle asked for. */
	public long senseTicks, losChecks;

	public GroundSense(GroundTacRules rules) {
		this.rules = rules;
	}

	/**
	 * One sense tick. {@code ex, ey, ez} = eye (over the turret), {@code obs[0..n)} this tick's candidates.
	 * @return true when the vehicle has at least one usable track afterwards
	 */
	public boolean tick(GroundMemory m, long now, double ex, double ey, double ez, GroundObs[] obs, int n, GroundSight sight, GroundSightBudget budget) {
		senseTicks++;
		m.lastSenseTick = now;
		// 1. fixes
		for (int i = 0; i < n; i++) {
			GroundObs o = obs[i];
			if (o == null || o.id == 0) continue;
			double dx = o.x - ex, dz = o.z - ez, d = Math.sqrt(dx * dx + dz * dz);
			double range = o.kind == GroundTrack.FOOT ? rules.footRange : o.kind == GroundTrack.HELI ? rules.heliRange : rules.hullRange;
			if (d > range) continue;
			if (o.kind == GroundTrack.HELI && o.agl > rules.heliMaxAgl) continue;
			GroundTrack t = m.track(o.id);
			if (t == null) t = m.allocate(o.id, now);
			t.kind = o.kind;
			t.x = o.x;
			t.y = o.y;
			t.z = o.z;
			t.vx = o.vx;
			t.vy = o.vy;
			t.vz = o.vz;
			t.radius = Math.max(0.3, o.radius);
			t.lastSeen = now;
			t.shared = false;
			double sp = Math.sqrt(o.vx * o.vx + o.vz * o.vz);
			if (sp < rules.stillSpeed) {
				if (t.stillSince < 0) t.stillSince = now;
			} else {
				t.stillSince = -1;
			}
		}
		// 2. ageing
		boolean any = false;
		for (GroundTrack t : m.tracks) {
			if (!t.used) continue;
			if (t.age(now) > rules.memoryTtl && !(m.mode == GroundMode.SEARCH && t.id == m.targetId)) {
				// a track being searched for is kept until the planner gives the search up
				t.clear();
				if (m.targetId == t.id) m.targetId = 0;
				continue;
			}
			// GV-13: gone in plain sight — in our own clear line of sight at its last fix, then no fix for vanishTicks with the line still
			// clear: destroyed (or out of the game's candidate list), not hiding; searching its last position wastes the next 20 s (bench
			// tac_duel_open). One that went out of sight first (behind a ridge) is still searched (tac_lost_search)
			if (t.age(now) > rules.vanishTicks && !t.shared && t.fixVisible && t.losState == GroundTrack.LOS_CLEAR) {
				t.clear();
				m.vanished++;
				if (m.targetId == t.id) m.targetId = 0;
				continue;
			}
			any = true;
		}
		// 3. line of sight: the primary every sense tick, the others one per tick in turn
		GroundTrack primary = m.target();
		if (primary != null && primary.age(now) <= rules.memoryTtl) los(primary, now, ex, ey, ez, sight, budget);
		int cnt = m.tracks.length;
		for (int k = 0; k < cnt; k++) {
			GroundTrack t = m.tracks[(losRoundRobin + k) % cnt];
			if (!t.used || t == primary || t.age(now) > rules.memoryTtl) continue;
			los(t, now, ex, ey, ez, sight, budget);
			losRoundRobin = (losRoundRobin + k + 1) % cnt;
			break;
		}
		return any;
	}

	private void los(GroundTrack t, long now, double ex, double ey, double ez, GroundSight sight, GroundSightBudget budget) {
		t.predict(now, rules.maxLead, pred);
		losChecks++;
		int v = GroundLos.check(sight, budget, ex, ey, ez, pred[0], pred[1] + Math.max(0.5, t.radius * 0.5), pred[2]);
		t.losCheckTick = now;
		if (v == GroundTrack.LOS_UNKNOWN) return;   // quota spent: keep the last verdict (its losTick ages out by itself)
		t.losState = v;
		if (v == GroundTrack.LOS_CLEAR) t.losTick = now;
		if (t.lastSeen == now) t.fixVisible = v == GroundTrack.LOS_CLEAR;
	}
}
