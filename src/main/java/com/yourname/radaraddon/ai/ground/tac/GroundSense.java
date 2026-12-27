package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4 L5 sense (pure, 5 Hz): turns this tick's candidates ({@link GroundObs}, already friend-or-foe filtered by the campaign) into the
 * vehicle's {@link GroundTrack}s with range / aircraft-height rules, confirms line of sight from the eye over the turret to the target
 * (coarse heightmap pass + rationed block ray, {@link GroundLos}), and ages the memory: a track not fixed for {@code memoryTtl} is
 * dropped (the one being searched for is kept until the search ends). Shared (platoon) tracks keep their own position fix but never
 * inherit a line of sight.
 * <p>
 * GV-14 vision ({@code rules.vision}, user 11-03 "给他做视觉系统，难度只做最高"): a candidate is no longer known just for being in range.
 * The crew <b>sees</b> it — inside the gunner's sight (along the turret), the commander's look or the driver's episcope (along the hull),
 * line of sight clear, awareness built up by range, size, motion, concealment and a shot's flash — or <b>hears</b> it (a gun, an engine,
 * a runner close by, a report): a heard fix is approximate and never lays the gun, the crew turns to look. A target it has seen is tracked
 * while the line stays clear (smoke only: tracked on, not seen — the thermal sight keeps it; the GV-11 smoke-fire rule fires at it).
 * Line-of-sight checks per sense tick are capped ({@code visionRays}: tracked targets first, then the best spotting chances).
 * {@link #look} sets where the commander looks and the turret scans. Top-level class; one per vehicle.
 */
public final class GroundSense {
	private final GroundTacRules rules;
	private int losRoundRobin;
	private final double[] pred = new double[3];
	/** Report: sense ticks run, rays this vehicle asked for. */
	public long senseTicks, losChecks;
	// GV-14 per-tick scratch (one entry per candidate)
	private static final int MAX = 32;
	private final int[] cIdx = new int[MAX], cLos = new int[MAX];
	private final double[] cGain = new double[MAX], cPrio = new double[MAX], cDist = new double[MAX];
	private final GroundTrack[] cTrk = new GroundTrack[MAX];
	private final boolean[] cTracking = new boolean[MAX];

	public GroundSense(GroundTacRules rules) {
		this.rules = rules;
	}

	/** Without headings (unit checks): vision treats every bearing as inside the commander's look. */
	public boolean tick(GroundMemory m, long now, double ex, double ey, double ez, GroundObs[] obs, int n, GroundSight sight, GroundSightBudget budget) {
		return tick(m, now, ex, ey, ez, Double.NaN, Double.NaN, obs, n, sight, budget);
	}

	/**
	 * One sense tick. {@code ex, ey, ez} = eye (over the turret), {@code hullHeading} / {@code gunHeading} (nav convention; NaN unknown),
	 * {@code obs[0..n)} this tick's candidates.
	 * @return true when the vehicle has at least one usable track afterwards
	 */
	public boolean tick(GroundMemory m, long now, double ex, double ey, double ez, double hullHeading, double gunHeading, GroundObs[] obs, int n, GroundSight sight,
			GroundSightBudget budget) {
		senseTicks++;
		m.lastSenseTick = now;
		// GV-18: how fast a tracked gun fires (its report / flash within hearGun): the planner breaks contact early only against one that
		// out-fires us
		for (int i = 0; i < n; i++) {
			GroundObs o = obs[i];
			if (o == null || o.id == 0 || o.firedTick == Long.MIN_VALUE) continue;
			GroundTrack t = m.track(o.id);
			if (t == null || o.firedTick == t.lastFiredTick || Math.hypot(o.x - ex, o.z - ez) > rules.hearGun) continue;
			if (t.lastFiredTick != Long.MIN_VALUE) {
				long gap = o.firedTick - t.lastFiredTick;
				if (t.fireGap < 0 || gap < t.fireGap) t.fireGap = gap;   // the quickest pair: a gun that waits for a sight picture fires slower
			}
			t.lastFiredTick = o.firedTick;
		}
		if (rules.vision) {
			vision(m, now, ex, ey, ez, hullHeading, gunHeading, obs, n, sight, budget);
		} else {
			// 1. fixes: every candidate in range (GV-4)
			for (int i = 0; i < n; i++) {
				GroundObs o = obs[i];
				if (o == null || o.id == 0) continue;
				if (!inRange(o, ex, ez)) continue;
				GroundTrack t = m.track(o.id);
				if (t == null) t = m.allocate(o.id, now);
				fix(t, o, now);
				t.seenTick = now;
			}
		}
		// 2. ageing
		boolean any = false;
		for (GroundTrack t : m.tracks) {
			if (!t.used) continue;
			if (t.age(now) > t.ttl(rules) && !(m.mode == GroundMode.SEARCH && t.id == m.targetId)) {
				// a track being searched for is kept until the planner gives the search up
				t.clear();
				if (m.targetId == t.id) m.targetId = 0;
				continue;
			}
			// GV-13: gone in plain sight — in our own clear line of sight at its last fix, then no fix for vanishTicks with the line still
			// clear: destroyed (or out of the game's candidate list), not hiding; searching its last position wastes the next 20 s (bench
			// tac_duel_open). One that went out of sight first (behind a ridge) is still searched (tac_lost_search)
			// GV-14 (vision): every own fix is a visual one, so "in sight at its last fix" says nothing — a target that walked over a crest was
			// last fixed in sight too (bench tac_lost_search: dropped instead of searched). Gone in plain sight = it was (about) standing still
			boolean stoodStill = !rules.vision || t.speed() < rules.vanishSpeed;
			// GV-18: or its last own fix (seen or tracked through smoke, not heard) came within shotKillTicks after our round — the hull was
			// backing out behind its own screen (bench tac_duel_open: destroyed while we broke contact, tracked through the smoke, the line
			// gone 1 s later; it came back from cover to search the wreck)
			boolean afterOurShot = m.lastShotTick != Long.MIN_VALUE && t.lastSeen >= m.lastShotTick && t.lastSeen - m.lastShotTick <= rules.shotKillTicks;
			// GV-21: not when the terrain now stands between us and its last spot - we backed into reload cover after the round (bench 11-12
			// tac_duel_urban: 4 m behind the corner the target counted as destroyed, the tank went on patrol after one round)
			// GV-21 P3: "terrain" - a line blocked by smoke (ours, or the screen it backed into) reads LOS_BLOCKED too, and a hull destroyed in the
			// smoke was then searched by the gun that killed it (bench grp3v3_urban_s4: three hulls searched the wreck 48 s); the terrain alone
			// tells whether we backed out of its sight
			// (a gun whose next round comes within shotKillTicks only: the IFV's autocannon fires all the time, "after our round" says nothing, and
			// a hull out of sight behind its own screen counted as destroyed - world encounters bridge_ifv lost 3 of 4)
			boolean blockedNow = t.losState == GroundTrack.LOS_BLOCKED;
			if (blockedNow && rules.reloadTicks > rules.shotKillTicks && afterOurShot && !t.heard && !t.shared && stoodStill && t.age(now) > rules.vanishTicks) {
				blockedNow = terrainBlocked(t, now, ex, ey, ez, sight, budget);
			}
			boolean gone = t.fixVisible && t.losState == GroundTrack.LOS_CLEAR || afterOurShot && !t.heard && !blockedNow;
			if (t.age(now) > rules.vanishTicks && !t.shared && gone && stoodStill) {
				m.killedId = t.id;   // GV-21 P3: for the platoon net (read before the clear)
				m.killedTick = now;
				t.clear();
				m.vanished++;
				if (m.targetId == t.id) m.targetId = 0;
				continue;
			}
			any = true;
		}
		// 3. line of sight to where the tracks are believed to be: the primary every sense tick, the others one per tick in turn (GV-14: not
		// the ones the vision pass just checked against the candidate itself; a heard / lost track's line is to the believed spot — "can I
		// see where it should be" drives the firing-position search, it never makes the track visible)
		GroundTrack primary = m.target();
		if (primary != null && primary.age(now) <= primary.ttl(rules) && !checkedNow(primary, now)) los(primary, now, ex, ey, ez, sight, budget);
		int cnt = m.tracks.length;
		for (int k = 0; k < cnt; k++) {
			GroundTrack t = m.tracks[(losRoundRobin + k) % cnt];
			if (!t.used || t == primary || t.age(now) > t.ttl(rules) || checkedNow(t, now)) continue;
			los(t, now, ex, ey, ez, sight, budget);
			losRoundRobin = (losRoundRobin + k + 1) % cnt;
			break;
		}
		return any;
	}

	private boolean checkedNow(GroundTrack t, long now) {
		return rules.vision && t.losCheckTick == now;
	}

	private boolean inRange(GroundObs o, double ex, double ez) {
		double dx = o.x - ex, dz = o.z - ez, d = Math.sqrt(dx * dx + dz * dz);
		double range = o.kind == GroundTrack.FOOT ? rules.footRange : o.kind == GroundTrack.HELI ? rules.heliRange : rules.hullRange;
		if (d > range) return false;
		return !(o.kind == GroundTrack.HELI && o.agl > rules.heliMaxAgl);
	}

	/** A position fix from the candidate itself (GV-4 feed / GV-14 sight or smoke track). */
	private void fix(GroundTrack t, GroundObs o, long now) {
		t.kind = o.kind;
		t.binding = o.binding;
		t.x = o.x;
		t.y = o.y;
		t.z = o.z;
		t.vx = o.vx;
		t.vy = o.vy;
		t.vz = o.vz;
		t.radius = Math.max(0.3, o.radius);
		t.lastSeen = now;
		t.shared = false;
		t.heard = false;
		double sp = Math.sqrt(o.vx * o.vx + o.vz * o.vz);
		if (sp < rules.stillSpeed) {
			if (t.stillSince < 0) t.stillSince = now;
		} else {
			t.stillSince = -1;
		}
	}

	// ------------------------------------------------------------------ GV-14 vision

	private void vision(GroundMemory m, long now, double ex, double ey, double ez, double hullH, double gunH, GroundObs[] obs, int n, GroundSight sight,
			GroundSightBudget budget) {
		double dts = rules.sensePeriod / 20.0;
		GroundTrack primary = m.target();
		int nc = 0;
		// A. classify every candidate in range
		for (int i = 0; i < n && nc < MAX; i++) {
			GroundObs o = obs[i];
			if (o == null || o.id == 0 || !inRange(o, ex, ez)) continue;
			double dx = o.x - ex, dz = o.z - ez, d = Math.sqrt(dx * dx + dz * dz);
			GroundTrack t = m.track(o.id);
			if (t != null) t.obsTick = now;
			// tracking: our own sensor fix (sight, or the thermal sight through smoke) a moment ago, of a target seen within a smoke's life
			boolean tracking = t != null && !t.shared && !t.heard && t.seenTick != Long.MIN_VALUE && now - t.lastSeen <= rules.trackHold
					&& now - t.seenTick <= rules.smokeFireAge;
			cIdx[nc] = i;
			cTrk[nc] = t;
			cTracking[nc] = tracking;
			cDist[nc] = d;
			cLos[nc] = GroundTrack.LOS_UNKNOWN;
			if (tracking) {
				cGain[nc] = 0.0;
				// the primary every tick, the others longest-unchecked first
				cPrio[nc] = t == primary ? 1.0e9 : 1.0e6 + Math.min(1.0e5, now - t.losCheckTick);
			} else {
				double g = gain(o, d, Math.atan2(dx, dz), hullH, gunH, m.cmdLook, t, now);
				cGain[nc] = g;
				cPrio[nc] = g > 0.0 ? g : -1.0;
			}
			nc++;
		}
		// B. line-of-sight checks, best first, at most visionRays
		for (int k = 0; k < rules.visionRays; k++) {
			int best = -1;
			for (int c = 0; c < nc; c++) if (cPrio[c] >= 0.0 && cLos[c] == GroundTrack.LOS_UNKNOWN && (best < 0 || cPrio[c] > cPrio[best])) best = c;
			if (best < 0) break;
			GroundObs o = obs[cIdx[best]];
			losChecks++;
			int v = GroundLos.check(sight, budget, ex, ey, ez, o.x, aimY(o), o.z);
			cLos[best] = v == GroundTrack.LOS_UNKNOWN ? -2 : v;   // −2: asked, quota spent
			if (!cTracking[best]) m.spotChecks++;
		}
		// C. apply
		for (int c = 0; c < nc; c++) {
			GroundObs o = obs[cIdx[c]];
			GroundTrack t = cTrk[c];
			int v = cLos[c];
			boolean fixed = false;
			if (cTracking[c]) {
				if (v == GroundTrack.LOS_CLEAR || v != GroundTrack.LOS_BLOCKED && t.losState == GroundTrack.LOS_CLEAR && now - t.losCheckTick <= rules.trackHold) {
					seen(t, o, now, v == GroundTrack.LOS_CLEAR);
					fixed = true;
				} else if (v == GroundTrack.LOS_BLOCKED) {
					t.losState = GroundTrack.LOS_BLOCKED;
					t.losCheckTick = now;
					// smoke only between us (terrain open): the thermal sight keeps the track, nobody "sees" it
					double ty = aimY(o);
					if (sight.screened(ex, ey, ez, o.x, ty, o.z) && GroundLos.clearAbove(sight, ex, ey, ez, o.x, ty, o.z, 0.0)) {
						fix(t, o, now);
						t.fixVisible = false;
						m.thermalFixes++;
						fixed = true;
					}
				}
			} else {
				int s = m.awSlot(o.id, cGain[c] > 0.0);
				if (s >= 0) {
					if (v == GroundTrack.LOS_CLEAR) {
						m.aw[s] += cGain[c] * dts;
						m.awTick[s] = now;
						if (m.aw[s] >= 1.0) {
							m.aw[s] = 0.0;
							m.awId[s] = 0;
							if (t == null) t = m.allocate(o.id, now);
							seen(t, o, now, true);
							m.spotted++;
							fixed = true;
						}
					} else if (v == GroundTrack.LOS_BLOCKED || cGain[c] <= 0.0) {
						// out of view or behind something this tick: awareness fades (not merely left unchecked for want of rays)
						m.aw[s] = Math.max(0.0, m.aw[s] - rules.awareDecay * dts);
						m.awTick[s] = now;
					}
				}
			}
			if (fixed) continue;
			// hearing / reports: a fix where the sound came from, unless the track has a better one from the last moments
			double err = heardErr(o, cDist[c], now);
			if (err >= 0.0 && (t == null || t.age(now) > rules.losHold || t.heard || t.shared)) {
				if (t == null) t = m.allocate(o.id, now);
				heard(t, o, now, err, sight);
				m.heardFixes++;
			}
		}
	}

	/** Where the ray aims at a candidate (the same point the GV-4 check used: centre + half its radius, at least 0.5 m). */
	private static double aimY(GroundObs o) {
		return o.y + Math.max(0.5, o.radius * 0.5);
	}

	private void seen(GroundTrack t, GroundObs o, long now, boolean checked) {
		fix(t, o, now);
		t.seenTick = now;
		t.fixVisible = true;
		t.losState = GroundTrack.LOS_CLEAR;
		t.losTick = now;
		if (checked) t.losCheckTick = now;
	}

	private void heard(GroundTrack t, GroundObs o, long now, double err, GroundSight sight) {
		// the error is fixed for 5 s at a time (a sound does not wander every tick), deterministic (bench reproducible)
		long h = o.id * 0x9E3779B97F4A7C15L + (now / 100) * 0xC2B2AE3D27D4EB4FL;
		h ^= h >>> 29;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 32;
		double a = (h & 0xFFFF) / 65536.0 * 2.0 * Math.PI, f = 0.5 + 0.5 * ((h >>> 16) & 0xFFFF) / 65536.0;
		t.kind = o.kind;
		t.binding = o.binding;
		// never inside a house / on a roof: shrink the error until the spot is on the source's own ground level (bench tac_urban_crush:
		// a report 6 m off landed in a block and the approach searched the roofs for 20 s)
		double ox = Math.sin(a) * err * f, oz = Math.cos(a) * err * f, g0 = sight.ground(o.x, o.z);
		for (int k = 0; k <= 3; k++) {
			double s = 1.0 - k / 3.0, hx = o.x + ox * s, hz = o.z + oz * s, g = sight.ground(hx, hz);
			if (k == 3 || Double.isNaN(g0) || !Double.isNaN(g) && Math.abs(g - g0) <= 1.5) {
				t.x = hx;
				t.z = hz;
				break;
			}
		}
		t.y = o.y;
		t.vx = 0.0;
		t.vy = 0.0;
		t.vz = 0.0;
		t.radius = Math.max(0.3, o.radius);
		t.lastSeen = now;
		t.heard = true;
		t.shared = false;
		t.fixVisible = false;
		t.stillSince = -1;
		t.obsTick = now;   // its candidate is in the feed: the predicted-position check (step 3) must not judge the made-up spot
	}

	/** Error of a heard / reported fix this tick (m), or −1 when the candidate makes no sound this vehicle hears. */
	double heardErr(GroundObs o, double d, long now) {
		if (o.reportErr > 0.0) return o.reportErr;
		double sp = Math.sqrt(o.vx * o.vx + o.vz * o.vz);
		boolean fired = o.firedTick != Long.MIN_VALUE && now - o.firedTick <= rules.flashTicks;
		boolean heard = fired && d <= rules.hearGun;
		if (o.kind == GroundTrack.FOOT) {
			heard |= sp > rules.moveFast && d <= rules.hearSprint || sp > rules.moveWalk && d <= rules.hearWalk;
		} else {
			heard |= sp > rules.moveWalk ? d <= rules.hearEngine : d <= rules.hearIdle;
		}
		return heard ? Math.min(rules.hearErrMax, rules.hearErr * d) : -1.0;
	}

	/** Awareness gained per second while the line is clear (0 = in nobody's view). */
	double gain(GroundObs o, double d, double bearing, double hullH, double gunH, double cmdLook, GroundTrack cue, long now) {
		double view = 0.0;
		if (Double.isNaN(hullH) && Double.isNaN(gunH)) {
			view = rules.cmdGain;   // no headings (unit checks): all round
		} else {
			if (!Double.isNaN(gunH) && Math.abs(GroundPlanner.wrap(bearing - gunH)) <= rules.gunnerFov) view = rules.gunnerGain;
			if (!Double.isNaN(cmdLook) && Math.abs(GroundPlanner.wrap(bearing - cmdLook)) <= rules.cmdFov) view = Math.max(view, rules.cmdGain);
			if (!Double.isNaN(hullH) && Math.abs(GroundPlanner.wrap(bearing - hullH)) <= rules.driverFov) view = Math.max(view, rules.driverGain);
		}
		if (d <= rules.nearAware) view = Math.max(view, rules.cmdGain);
		if (view <= 0.0) return 0.0;
		double size = o.kind == GroundTrack.FOOT ? rules.sizeFoot : rules.sizeHull;
		double sp = Math.sqrt(o.vx * o.vx + o.vz * o.vz);
		double motion = sp > rules.moveFast ? rules.gainFast : sp > rules.moveWalk ? rules.gainWalk : 1.0;
		double conceal = Math.max(0.02, Math.min(1.0, o.conceal));
		double flash = o.firedTick != Long.MIN_VALUE && now - o.firedTick <= rules.flashTicks ? rules.flashGain : 1.0;
		double cueF = 1.0;
		if (cue != null && cue.used) {
			cue.predict(now, rules.maxLead, pred);
			if (Math.hypot(pred[0] - o.x, pred[2] - o.z) <= rules.cueRadius) cueF = rules.cueGain;
		}
		double q = d / rules.spotHalf;
		return view * size * motion * conceal * flash * cueF / (1.0 + q * q);
	}

	/**
	 * GV-14: where the commander looks and the turret scans this sense tick (into {@code m.cmdLook} / {@code m.scanBearing}). A target
	 * not in sight (heard, reported, shared, lost): both look at it. A target in sight: the turret is on it, the commander watches round it.
	 * No target: sectors round the threat axis — a recent hit's bearing, the last track, the way the hull drives, or out from home.
	 */
	public void look(GroundMemory m, GroundPicture p, long now) {
		if (!rules.vision) {
			m.cmdLook = Double.NaN;
			m.scanBearing = Double.NaN;
			return;
		}
		if (m.scanTick == Long.MIN_VALUE || now - m.scanTick >= rules.scanDwell) {
			m.scanIdx++;
			m.scanTick = now;
		}
		GroundTrack t = m.target();
		if (t != null) {
			t.predict(now, rules.maxLead, pred);
			double bt = Math.atan2(pred[0] - p.x, pred[2] - p.z);
			if (t.visible(now, rules.losHold) && !t.shared) {
				m.scanBearing = bt;
				m.cmdLook = GroundPlanner.wrap(bt + rules.engageScan[Math.floorMod(m.scanIdx, rules.engageScan.length)]);
			} else {
				m.scanBearing = bt;
				m.cmdLook = bt;
			}
			return;
		}
		double axis;
		GroundTrack last = null;
		for (GroundTrack k : m.tracks) if (k.used && (last == null || k.lastSeen > last.lastSeen)) last = k;
		if (p.hitTick != Long.MIN_VALUE && now - p.hitTick <= rules.underFireTicks * 2L && !Double.isNaN(p.hitBearing)) {
			axis = p.hitBearing;
		} else if (last != null) {
			axis = Math.atan2(last.x - p.x, last.z - p.z);
		} else if (!Double.isNaN(p.marchX) || Math.abs(p.speed) > 1.0) {
			axis = p.heading;
		} else {
			double dx = p.x - p.homeX, dz = p.z - p.homeZ;
			axis = dx * dx + dz * dz > 15.0 * 15.0 ? Math.atan2(dx, dz) : p.heading;
		}
		int len = rules.scanOffsets.length;
		m.scanBearing = GroundPlanner.wrap(axis + rules.scanOffsets[Math.floorMod(m.scanIdx, len)]);
		m.cmdLook = GroundPlanner.wrap(axis + rules.scanOffsets[Math.floorMod(m.scanIdx + 1, len)]);
	}

	/** GV-21 P3: the terrain alone (no smoke) stands between the eye and where the track was last; a spent ray quota counts as blocked. */
	private boolean terrainBlocked(GroundTrack t, long now, double ex, double ey, double ez, GroundSight sight, GroundSightBudget budget) {
		int v = GroundLos.check(sight.terrainOnly(), budget, ex, ey, ez, t.x, t.y + Math.max(0.5, t.radius * 0.5), t.z);
		return v != GroundTrack.LOS_CLEAR;
	}

	private void los(GroundTrack t, long now, double ex, double ey, double ez, GroundSight sight, GroundSightBudget budget) {
		t.predict(now, rules.maxLead, pred);
		losChecks++;
		int v = GroundLos.check(sight, budget, ex, ey, ez, pred[0], pred[1] + Math.max(0.5, t.radius * 0.5), pred[2]);
		t.losCheckTick = now;
		if (v == GroundTrack.LOS_UNKNOWN) return;   // quota spent: keep the last verdict (its losTick ages out by itself)
		t.losState = v;
		if (v == GroundTrack.LOS_CLEAR) t.losTick = now;
		if (t.lastSeen == now && !t.heard) t.fixVisible = v == GroundTrack.LOS_CLEAR;   // GV-14: a heard spot was never "in plain sight"
	}
}
