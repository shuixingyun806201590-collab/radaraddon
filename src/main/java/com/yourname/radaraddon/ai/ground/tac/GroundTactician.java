package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4: one AI tank's sense + tactics facade (pure), ticked every game tick by the game side ({@code GroundTacUnit}) or the bench:
 * <ol>
 * <li>every {@code sensePeriod} ticks (phase by vehicle id): {@link GroundSense#tick} on this tick's candidates, platoon share
 * ({@link GroundPlatoonNet#report} / {@link GroundPlatoonNet#merge}), then {@link GroundPlanner#plan};</li>
 * <li>every tick: the order is applied — gun on the predicted target (or travel lock), {@code fire()} when the order permits and the gunnery
 * is ready (shots counted per firing position), goTo / halt / face / cap to the nav port when they changed.</li>
 * </ol>
 * Wall-clock of both parts is accumulated in {@link #nanos} (PL-007 budget: ≤ 0.15 ms per vehicle per tick on average). Top-level class.
 */
public final class GroundTactician {
	public final int id;
	public final GroundTacRules rules;
	/** GV-21: the coaxial MG's bursts and belt. */
	public final GroundCoax coax;
	public final GroundMemory memory;
	public final GroundSense sense;
	public final GroundPlanner planner;
	public final GroundOrder order = new GroundOrder();
	/** Optional live IFF veto. A platoon report or a retained sight fix can outlive a change of allegiance. */
	public java.util.function.Predicate<GroundTrack> hullFireAllowed;
	private final double[] aim = new double[3], scanAim = new double[3], still = new double[3];
	private double faceSent = Double.NaN, capSent = Double.NaN, backSent = Double.NaN;
	/** Report: wall-clock (ns) and ticks of the sense + tactics work; shots, shots refused by the lane rule, shots without own line of sight. */
	public long nanos, ticks, shots, laneRefusals;
	/** GV-15 report: missiles launched. */
	public long missiles;
	/** GV-11 report: smoke screens actually thrown. */
	public long smokes;

	public GroundTactician(int id, GroundTacRules rules) {
		this.id = id;
		this.rules = rules;
		this.memory = new GroundMemory(rules.maxTracks);
		this.sense = new GroundSense(rules);
		this.planner = new GroundPlanner(rules);
		this.coax = new GroundCoax(rules);
	}

	/**
	 * One game tick.
	 * @param p      this tick's picture (own state; the tactician reads the gun fields from {@code gun} itself)
	 * @param obs    candidates (already friend-or-foe filtered), {@code nObs} of them; only read on sense ticks
	 * @param net    platoon share (null when alone); {@code member} this vehicle's index in it
	 * @return true when the planner ran this tick
	 */
	public boolean tick(GroundPicture p, GroundObs[] obs, int nObs, GroundSight sight, GroundSightBudget budget, GroundDrivable drv, GroundRoadGraph roads,
			GroundPlatoonNet net, int member, GroundGunPort gun, GroundNavPort nav) {
		return tick(p, obs, nObs, sight, budget, drv, roads, net, member, gun, nav, GroundCrewPort.NONE);
	}

	/** Same with the GV-11 crew (health, hits, smoke, track repair). */
	public boolean tick(GroundPicture p, GroundObs[] obs, int nObs, GroundSight sight, GroundSightBudget budget, GroundDrivable drv, GroundRoadGraph roads,
			GroundPlatoonNet net, int member, GroundGunPort gun, GroundNavPort nav, GroundCrewPort crew) {
		long t0 = System.nanoTime();
		p.hp = crew.hp();
		p.hitTick = crew.lastHitTick();
		p.hitBearing = crew.hitBearing();
		p.canRepair = crew.canRepair();
		long now = p.t;
		ticks++;
		p.gunReady = gun.ready();
		p.gunLimited = gun.limited();
		double[] mz = gun.muzzleWorld();
		if (mz != null) System.arraycopy(mz, 0, p.muzzle, 0, 3);
		else p.muzzle[1] = Double.NaN;
		p.ammo = gun.ammo();
		p.aimError = gun.aimError();
		p.navArrived = nav.arrived();
		p.navFailed = nav.failed();
		p.navDriving = nav.driving();
		boolean planned = false;
		if (now - memory.lastSenseTick >= rules.sensePeriod && Math.floorMod(now + id, rules.sensePeriod) == 0 || memory.lastSenseTick == Long.MIN_VALUE) {
			double eyeY = GroundLos.ownGround(sight, p.x, p.y, p.z) + rules.eyeHeight;   // GV-16: under a tree the eye is not over the canopy
			// GV-14: the crew sees along the turret (gunner), the commander's look and the hull (driver)
			sense.tick(memory, now, p.x, eyeY, p.z, p.heading, gun.heading(), obs, nObs, sight, budget);
			if (net != null) {
				net.position(member, p.x, p.z);
				if (rules.shareKills && memory.killedTick != Long.MIN_VALUE && now - memory.killedTick <= rules.sensePeriod) net.killed(memory.killedId, memory.killedTick);
				net.report(member, memory, now, rules.memoryTtl);
				net.merge(member, memory, now, rules.memoryTtl);
				if (rules.shareKills) memory.killsShared += net.forgetKilled(memory, now, rules.killedTtl);   // GV-21 P3
			}
			planner.plan(p, memory, order, sight, drv, roads, net, member);
			if (net != null) net.report(member, memory, now, rules.memoryTtl);   // the mode just chosen (engaging whom) for the flank rule
			sense.look(memory, p, now);   // GV-14: where the commander looks / the turret scans until the next sense tick
			planned = true;
			// GV-11 crew orders, before the movement (a danger disc changes the route the goTo plans)
			if (order.smoke && !Double.isNaN(order.smokeHeading)) {
				if (crew.smoke(order.smokeHeading)) smokes++;
			}
			if (order.repairDone) crew.repaired();
			if (!Double.isNaN(order.avoidX)) nav.avoid(order.avoidX, order.avoidZ, order.avoidR, order.avoidCost, order.avoidTtl);
			if (!(Double.isNaN(order.backX) && Double.isNaN(backSent))) {
				nav.back(order.backX, order.backZ, order.backSpeed);
				backSent = order.backX;
			}
			// movement orders are applied on planning ticks only (goTo re-plans the route)
			if (order.halt) nav.halt();
			if (order.newGoal && !Double.isNaN(order.goalX)) nav.goTo(order.goalX, order.goalZ);
			if (!sameAngle(order.faceHeading, faceSent)) {
				nav.face(order.faceHeading);
				faceSent = order.faceHeading;
			}
			if (!(Double.isNaN(order.speedCap) && Double.isNaN(capSent)) && order.speedCap != capSent) {
				nav.cap(order.speedCap);
				capSent = order.speedCap;
			}
		}
		// every tick: the gun
		GroundTrack t = memory.target();
		if (t != null && order.aimId == t.id && t.age(now) <= t.ttl(rules)
				&& (t.kind == GroundTrack.FOOT || hullFireAllowed == null || hullFireAllowed.test(t))) {
			t.predict(now, rules.maxLead, aim);
			if (order.suppress) {   // GV-21: HE at the cover of its last fix (not where it would have walked on to)
				aim[0] = memory.suppressX;
				aim[1] = memory.suppressY;
				aim[2] = memory.suppressZ;
			}
			order.aimVel[0] = t.vx;
			order.aimVel[1] = t.vy;
			order.aimVel[2] = t.vz;
			if (order.missile && gun.missileReady() || gun.missileBusy()) {
				// GV-15: the barrel belongs to the missile job (straight at the hull, lock, launch, guide); no gun round meanwhile
				if (gun.missile(aim, t.radius, t.id)) {
					missiles++;
					memory.lastShotTick = now;
				}
			} else {
				gun.aimAt(aim, order.aimVel, t.radius);
				if (rules.heVsPersons) gun.loadHe(t.kind == GroundTrack.FOOT);   // GV-21: HE for persons and their cover, AP for hulls
				// GV-21: the round only on a line confirmed in the last fireLosAge ticks - the held sight (losHold) outlived it while the hull
				// backed into reload cover (bench 11-12 wenc_capital: two rounds into the corner)
				boolean lineNow = rules.fireLosAge <= 0 || t.losState == GroundTrack.LOS_CLEAR && t.losTick != Long.MIN_VALUE && now - t.losTick <= rules.fireLosAge;
				if (order.fire && lineNow && gun.ready()) {
					if (planner.laneClear(p, aim[0], aim[2])) {
						if (gun.fire()) {
							shots++;
							memory.shots++;
							memory.shotsAtPos++;
							memory.lastShotTick = now;
							t.shots++;
							if (order.suppress) {   // GV-21: a round into a just-hidden person's cover
								memory.suppressCount++;
								memory.suppressShots++;
								memory.lastSuppressTick = now;
							}
						}
					} else {
						laneRefusals++;
					}
				}
				// GV-21 coax: on the target while the main gun is laid on it (it points the MG); a burst at a time
				boolean coaxWant = order.coax && t.visible(now, rules.losHold) && !t.shared && planner.laneClear(p, aim[0], aim[2]);
				if (coax.trigger(now, coaxWant, gun.aimError()) && gun.coax(aim, order.aimVel, t.radius, rules.coaxSigma, rules.coaxDamage, rules.coaxRange)) memory.coaxRounds++;
			}
		} else if (gun.missileBusy()) {
			gun.missile(null, 0.0, 0L);   // GV-15: a missile in flight is guided to its end whatever the planner does now
		} else if (rules.vision && !Double.isNaN(memory.scanBearing)) {
			// GV-14: nothing to shoot at: the turret scans its sector (the gunner's sight is the crew's best eye)
			double b = memory.scanBearing;
			scanAim[0] = p.x + Math.sin(b) * rules.scanRange;
			scanAim[2] = p.z + Math.cos(b) * rules.scanRange;
			double sg = sight.ground(scanAim[0], scanAim[2]);
			scanAim[1] = (Double.isNaN(sg) ? p.y : sg) + 1.5;
			gun.aimAt(scanAim, still, 1.5);
		} else {
			gun.hold();
		}
		nanos += System.nanoTime() - t0;
		return planned;
	}

	private static boolean sameAngle(double a, double b) {
		if (Double.isNaN(a) && Double.isNaN(b)) return true;
		if (Double.isNaN(a) || Double.isNaN(b)) return false;
		return Math.abs(GroundPlanner.wrap(a - b)) < 1.0e-9;
	}

	/** Average wall-clock per tick (ms). */
	public double msPerTick() {
		return ticks == 0 ? 0.0 : nanos / 1.0e6 / ticks;
	}
}
