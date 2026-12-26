package com.yourname.radaraddon.limb;

/**
 * LIMB-3 R2: one walking leg's control, one tick at a time, in a fixed order (the base block entity on the server and
 * the offline walker run exactly this): {@link #steer} (turn → this leg's stride and hip yaw), {@link #phaseOf} (stance
 * or swing, how long until it lands), {@link #landing} (where it will land: the caller samples the ground there and
 * along the way, in the world), {@link #terrain} (ground → height, lift, the height a swing comes down from). The server
 * keeps the results ({@link #omega}, {@link #height}, {@link #heightFrom}, {@link #lift}) and sends them to the client,
 * which applies them without sampling anything (see {@link #apply}).
 * <p>
 * Pure (no game classes). Top-level class.
 */
public final class LimbLegControl {
	/** Turn rate (deg/s) this tick (the heading hold's output, LimbAdapt#turnRate). */
	/** R3: a turn is asked (LimbAdapt#fit may turn as tight as SPIN; the client: as the server's turn rate shows). */
	public boolean asked;
	public double omega;
	/** This tick's leg height, the height the current swing comes down from, the swing's lift (NaN = the plan's). */
	public double height = Double.NaN, heightFrom = Double.NaN, lift = Double.NaN;
	/** The swing's lift profile (LimbAdapt#lift). */
	public double liftPower = LimbGait.LIFT_POWER;
	/** The foothold's shift along the path (LimbAdapt#foothold) and the last stance's. */
	public double shift, shiftFrom;
	/** Every foot's lean along the walk (LimbAdapt#lean), changing at most LimbAdapt#LEAN_RATE. */
	public double lean;
	/** R3c: every foot's move along the walk against the body's pitch (LimbPose#lean); the pitch (slope, LimbGaitParams#pitch). */
	public double pitchLean, pitch;
	/** R3c: the hip yaw last tick (LimbAdapt#YAW_RATE; NaN = none yet). */
	private double yawWas = Double.NaN;
	/** R3d: the walk's farthest foot from the hips' centroid (blocks), as the last {@link #steer} saw it; NaN unknown. */
	private double reach = Double.NaN;
	/**
	 * R3d: an asked turn released, its rate not yet back to the heading hold's: the fit still allows the asked turn's
	 * rate (offline a 1.5 m/s octopod let go of a 15 deg/s turn: cut to the hold's 3 deg/s in a tick, the hips yawed back
	 * and the feet slid 9.3 m/s; winding down 2.8).
	 */
	private boolean unwinding;
	/** R3c, a jump (server): the body came down after the push (FALL_SHARE of the take-off speed); this foot touched since. */
	private boolean jumpFell, jumpTouched;
	/** Swing phase after which the foothold no longer moves (the foot is on its way down). */
	public static final double HOLD_FREEZE = 0.5;
	private boolean swing;
	/** The reach to its ground at the last stance tick (LimbGround#reachNow) and the swing's, latched at lift-off. */
	private double lastStanceReach = Double.NaN, reachFrom = Double.NaN;
	private double lastStanceHeight = Double.NaN;

	/** {cycle position 0..1, 1 = in swing / 0 = stance, seconds until the swing lands (0 in stance)} {@code ticks} into the walk. */
	public static double[] phaseOf(LimbGaitParams g, double ticks) {
		if (!(Double.isFinite(g.cycleTicks) && g.cycleTicks > 0)) {
			return new double[] {0.0, 0.0, 0.0};
		}
		double c = Math.max(0.0, ticks) / g.cycleTicks + g.phase;
		c -= Math.floor(c);
		boolean sw = c >= g.duty;
		return new double[] {c, sw ? 1.0 : 0.0, sw ? (1.0 - c) * g.cycleTicks / 20.0 : 0.0};
	}

	/**
	 * The turn rate this tick: {@code cmd} deg/s asked, held toward the {@code target} heading from {@code heading}
	 * (LimbAdapt#turnRate), changing at most {@link LimbAdapt#TURN_SLEW} from the last tick (R3d: less on a longer walker,
	 * LimbAdapt#turnSlew).
	 */
	public void turn(double cmd, double target, double heading) {
		asked = cmd != 0.0 && Double.isFinite(cmd);
		double want = LimbAdapt.turnRate(cmd, target, heading), slew = LimbAdapt.turnSlew(reach);
		omega += Math.max(-slew, Math.min(slew, want - omega));
		// R3d: a released turn winds down at the slew (not cut at once to what the heading hold may turn, LimbAdapt#fit)
		unwinding = asked || unwinding && Math.abs(omega - want) > 1.0e-9;
	}

	/**
	 * Turning: this leg's signed stride and hip yaw at {@link #omega} - the walk's speed and the turn fitted to the farthest
	 * hip's stride cap first (LimbAdapt#fit: every leg gets the same), then this hip's share (LimbAdapt#steer).
	 */
	public void steer(LimbGaitParams g) {
		if (g.spinMax > 0.0) {
			// R3f: a turn on the spot - no walk speed, the turn rate within what the plan's arcs allow (LimbGait#spinFoot)
			reach = Math.hypot(g.reachAlong, g.reachSide);
			omega = Math.max(-g.spinMax, Math.min(g.spinMax, omega));
			g.spin = omega;
			g.stride = 0.0;
			g.yaw = 0.0;
			yawWas = 0.0;
			return;
		}
		// LIMB-5: a driver's throttle - the stride and the turn's hip yaw at its share, the cadence and lift as planned (at 0
		// stepping in place); here, before the targets and the ground sampled where the feet land (#landingHeld), so both see it
		double thr = LimbGait.throttle(g);
		if (!(g.speed > 0.0 && g.strideMax > 0.0 && g.cycleTicks > 0.0 && Double.isFinite(g.cycleTicks))) {
			g.yaw = 0.0;   // no walk speed / stride cap known (an R1 gait): the plan's stride, straight
			g.stride *= thr;
			yawWas = 0.0;
			return;
		}
		double uMax = g.strideMax / (g.duty * g.cycleTicks / 20.0);
		reach = Math.hypot(g.reachAlong, g.reachSide);
		double[] f = LimbAdapt.fit(g.speed, omega, g.reachAlong, g.reachSide, uMax, asked || unwinding);
		// the turn rate stays what the legs make (no wind-up past it: a turn asked faster than the walk allows stops when asked)
		omega = f[1];
		// the foot's place turns the body (R3: out from under the hip)
		// R3c: from where the foot is (out from the hip, against the pitch), the yaw turning at most LimbAdapt#YAW_RATE
		double side = g.side + (g.dir < 0 ? -1.0 : 1.0) * (Double.isFinite(g.out) ? g.out : 0.0) * g.mountSin();
		double[] s = LimbAdapt.steer(f[0], f[1], footAlong(g) + (Double.isFinite(pitchLean) ? pitchLean : 0.0), side, g.duty, g.cycleTicks,
				g.strideMax, yawWas);
		g.stride = s[0] * thr;
		g.yaw = s[1] * thr;   // LIMB-5: the turn's hip yaw too (at no stride, a yaw alone shuffled the body round, offline 0.3-0.95 m/s)
		yawWas = s[1];
	}

	/**
	 * Where this leg will land, from its hip, in the walk frame {forward, right} (blocks; the body's own motion until then
	 * is the caller's to add): half a stride along its path.
	 */
	/** R3: the foot's place along the walk from the hips' centroid: its hip's, out from under it (+ forward). */
	public static double footAlong(LimbGaitParams g) {
		return g.along + (g.dir < 0 ? -1.0 : 1.0) * (Double.isFinite(g.out) ? g.out : 0.0) * g.mountCos();
	}

	/**
	 * R3: where the foot stands out from under the hip, in the walk frame {forward, right} (blocks): along the leg's
	 * facing turned by the hip yaw as the targets turn it ({@code ramp}) - R3e: as far as it turns with the hip
	 * ({@link LimbGait#TURN_OUT_FREE} of the leg's size), the rest along the facing (the turn's path runs through it,
	 * LimbGait#turnAbout); not scaled by the ramp (it stands out standing too).
	 */
	public static double[] outAt(LimbGaitParams g, double ramp, LimbLeg leg) {
		return outAt(g, ramp, leg, 0.0);
	}

	/**
	 * R3f: as {@link #outAt(LimbGaitParams, double, LimbLeg)}, the swing landing {@code secondsLeft} from now: turning on the
	 * spot, where the foot comes down on its arc in the body's frame now (LimbGait#spinLanding).
	 */
	public static double[] outAt(LimbGaitParams g, double ramp, LimbLeg leg, double secondsLeft) {
		if (g.spinMax > 0.0) {
			double[] l = LimbGait.spinLanding(g, ramp, secondsLeft);
			return new double[] {l[0], l[1]};
		}
		double s = g.dir < 0 ? -1.0 : 1.0, out = Double.isFinite(g.out) ? g.out : 0.0, a = Math.toRadians(g.yaw * ramp);
		if (g.mountTurn() != 0.0) return new double[] {s * out * g.mountCos(), s * out * g.mountSin()};
		double free = leg == null ? out : Math.min(out, LimbGait.TURN_OUT_FREE * leg.size()), far = out - free;
		return new double[] {s * (far + free * Math.cos(a)), s * free * Math.sin(a)};
	}

	public static double[] landing(LimbGaitParams g) {
		double a = Math.toRadians(g.yaw), half = 0.5 * g.stride;
		return new double[] {half * Math.cos(a), half * Math.sin(a)};
	}

	/**
	 * R2: where this leg will land with its foothold ({@link #shift}) - {@link #landing} moved along the path - and the
	 * unit direction of the path: {forward, right, path forward, path right} (the caller samples LimbGround#hold along it).
	 */
	public double[] landingHeld(LimbGaitParams g) {
		return landingHeld(g, 1.0, 0.0);
	}

	/**
	 * R3f: as {@link #landingHeld(LimbGaitParams)}; turning on the spot ({@code ramp} into it, landing {@code secondsLeft}
	 * from now) the foothold moves the landing along the foot's arc there (the caller adds outAt and scales these by the
	 * ramp, as a walk's).
	 */
	public double[] landingHeld(LimbGaitParams g, double ramp, double secondsLeft) {
		if (g.spinMax > 0.0) {
			double[] l = LimbGait.spinLanding(g, ramp, secondsLeft);
			double sh = Double.isFinite(shift) ? shift : 0.0;
			return new double[] {sh * l[2], sh * l[3], l[2], l[3]};
		}
		double a = Math.toRadians(g.yaw), half = 0.5 * g.stride + (Double.isFinite(shift) ? shift : 0.0);
		return new double[] {half * Math.cos(a), half * Math.sin(a), Math.cos(a), Math.sin(a)};
	}

	/**
	 * Uneven ground ({@code gr}, world y; NaN = unknown, flat is assumed): sets {@link #height} (stance: over the ground
	 * it stands on; swing: over where it lands; LimbAdapt#height), {@link #heightFrom} (the last stance height, latched at
	 * lift-off) and {@link #lift} (LimbAdapt#lift); writes them into {@code g}. {@code hNom} / {@code baseLift}: the
	 * plan's height / lift.
	 */
	public void terrain(LimbGaitParams g, boolean inSwing, LimbGround gr, double hNom, double baseLift, LimbLeg leg) {
		terrain(g, inSwing, 0.0, gr, hNom, baseLift, leg);
	}

	/** As above; {@code swingPhase} 0..1 through the swing (the foothold is chosen in its first half). */
	public void terrain(LimbGaitParams g, boolean inSwing, double swingPhase, LimbGround gr, double hNom, double baseLift, LimbLeg leg) {
		double reachNow = gr.reachNow, reachLand = gr.reachLand;
		if (!inSwing) {
			double want = LimbAdapt.height(hNom, gr.ref, gr.plane, gr.planeHip, gr.deep, gr.now, leg, gr.below, Double.NaN);
			if (Double.isFinite(height)) {
				double step = LimbAdapt.STANCE_RATE / 20.0;
				want = height + Math.max(-step, Math.min(step, want - height));
			}
			height = LimbAdapt.stand(want, reachNow, gr.reachBand, leg);   // R3c: a pitch move's band wider (LimbPose#REACH_BAND)
			lastStanceHeight = height;
			lastStanceReach = reachNow;
			lift = baseLift;
			liftPower = LimbGait.LIFT_POWER;
		} else {
			if (!swing) {
				heightFrom = Double.isFinite(lastStanceHeight) ? lastStanceHeight : hNom;
				reachFrom = lastStanceReach;
				shiftFrom = shift;
			}
			if (swingPhase < HOLD_FREEZE) {
				shift = LimbAdapt.foothold(gr.hold, gr.now);
				if (g.spinMax > 0.0) {
					// R3f: turning on the spot, along the foot's arc (landingHeld), its whole sole on one height
					shift = LimbAdapt.foothold(gr.hold, gr.now, LimbAdapt.SPIN_HOLD_STEPS);
				}
			}
			boolean landKnown = Double.isFinite(gr.land);
			height = LimbAdapt.height(hNom, gr.ref, gr.plane, gr.planeHip, gr.deep, landKnown ? gr.land : gr.now, leg, gr.below,
					landKnown ? reachLand : reachNow);
			double from = Double.isFinite(heightFrom) ? heightFrom : height;
			double[] l = LimbAdapt.lift(baseLift, from, height, reachFrom, reachLand, gr.path, leg);
			lift = l[0];
			liftPower = l[1];
		}
		// the centre of mass over the feet: a body following a slope up has its feet ahead of it (LimbAdapt#lean)
		double want = LimbAdapt.lean(hNom, gr.slope);
		lean += Math.max(-LimbAdapt.LEAN_RATE / 20.0, Math.min(LimbAdapt.LEAN_RATE / 20.0, want - lean));
		// R3c: the feet stay where they stand while the body pitches (the pitch itself is eased, LimbPose#pitch) - each leg
		// by its own height (real client: by the nominal one the shortened front legs' feet were pushed on, the hind legs'
		// held back, and the body slid 0.45 over two pitch moves)
		pitchLean = LimbPose.lean(Double.isFinite(height) ? height : hNom, gr.pitch);
		pitch = Double.isFinite(gr.pitch) ? gr.pitch : 0.0;
		swing = inSwing;
		apply(g);
	}

	/** R3c: a jump begins (server, every leg the same tick): nothing fell or touched yet. */
	public void jumpStart() {
		jumpFell = jumpTouched = false;
	}

	/**
	 * R3c, server: a jumping leg's height this tick - {@code h}, its height when the jump was asked plus LimbPose#jumpOffset.
	 * After the push ({@code landing}): never longer than last tick's, nor more than LimbPose#PRESS_LAND past where its
	 * foot would rest on its ground ({@code reach}, LimbGround#reachNow): the leg gives way as the body comes down on it -
	 * its share of the body's weight at most LimbFootContact#PEAK times, the foot never driven past
	 * LimbFootContact#MAX_DEPTH into the ground. {@code vy}: the body's vertical velocity (m/s), {@code fall}: the speed
	 * (m/s, > 0) at which it counts as coming down. Returns true when the landing is over for this leg (it touched after the
	 * body came down, and the body comes down no faster than LimbPose#SETTLE_VY): the stand takes over from this height.
	 */
	public boolean jump(LimbGaitParams g, double h, boolean landing, double reach, double vy, double fall, LimbLeg leg) {
		double hh = h;
		if (landing) {
			if (Double.isFinite(vy) && vy < -fall) {
				jumpFell = true;
			}
			if (Double.isFinite(height)) {
				hh = Math.min(hh, height);
			}
			double lead = Double.isFinite(vy) ? Math.min(0.0, vy) * LimbPose.LAND_LEAD : 0.0;
			if (Double.isFinite(reach) && reach + LimbPose.PRESS_LAND + lead < hh) {
				hh = reach + LimbPose.PRESS_LAND + lead;
				jumpTouched |= jumpFell;
			}
		}
		height = Math.max(LimbAdapt.hMin(leg), Math.min(LimbAdapt.hMax(leg), hh));
		lastStanceHeight = height;
		lastStanceReach = reach;
		heightFrom = Double.NaN;
		swing = false;
		apply(g);
		return landing && jumpFell && jumpTouched && Double.isFinite(vy) && vy >= -LimbPose.SETTLE_VY;
	}

	/**
	 * R3g: lying down (LimbPose#lieHeight) - the height set straight to {@code h}, within the leg's band; the ground is not
	 * followed (left to it, the legs held their height under a tipping body and pushed it over).
	 */
	public void lower(LimbGaitParams g, double h, double reach, LimbLeg leg) {
		jump(g, h, false, reach, Double.NaN, 0.0, leg);
	}

	/** Puts the kept control into {@code g} (the client: from the server's last values). */
	public void apply(LimbGaitParams g) {
		if (Double.isFinite(height)) {
			g.height = height;
		}
		g.heightFrom = heightFrom;
		if (Double.isFinite(lift)) {
			g.lift = lift;
		}
		g.liftPower = liftPower > 0.0 ? liftPower : LimbGait.LIFT_POWER;
		g.shift = Double.isFinite(shift) ? shift : 0.0;
		g.shiftFrom = Double.isFinite(shiftFrom) ? shiftFrom : g.shift;
		g.lean = Double.isFinite(lean) ? lean : 0.0;
		g.pitchLean = Double.isFinite(pitchLean) ? pitchLean : 0.0;
		g.pitch = Double.isFinite(pitch) ? pitch : 0.0;
	}

	/** Forget the terrain (flat again: standing still, a new walk). */
	public void reset() {
		height = heightFrom = lift = Double.NaN;
		liftPower = LimbGait.LIFT_POWER;
		shift = shiftFrom = lean = 0.0;
		pitchLean = pitch = 0.0;
		yawWas = Double.NaN;
		jumpFell = jumpTouched = false;
		asked = unwinding = false;
		lastStanceHeight = Double.NaN;
		swing = false;
		lastStanceReach = reachFrom = Double.NaN;
		omega = 0.0;
	}
}
