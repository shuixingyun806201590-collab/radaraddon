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
	 * (LimbAdapt#turnRate), changing at most {@link LimbAdapt#TURN_SLEW} from the last tick.
	 */
	public void turn(double cmd, double target, double heading) {
		asked = cmd != 0.0 && Double.isFinite(cmd);
		double want = LimbAdapt.turnRate(cmd, target, heading);
		omega += Math.max(-LimbAdapt.TURN_SLEW, Math.min(LimbAdapt.TURN_SLEW, want - omega));
	}

	/**
	 * Turning: this leg's signed stride and hip yaw at {@link #omega} - the walk's speed and the turn fitted to the farthest
	 * hip's stride cap first (LimbAdapt#fit: every leg gets the same), then this hip's share (LimbAdapt#steer).
	 */
	public void steer(LimbGaitParams g) {
		if (!(g.speed > 0.0 && g.strideMax > 0.0 && g.cycleTicks > 0.0 && Double.isFinite(g.cycleTicks))) {
			g.yaw = 0.0;   // no walk speed / stride cap known (an R1 gait): the plan's stride, straight
			return;
		}
		double uMax = g.strideMax / (g.duty * g.cycleTicks / 20.0);
		double[] f = LimbAdapt.fit(g.speed, omega, g.reachAlong, g.reachSide, uMax, asked);
		// the turn rate stays what the legs make (no wind-up past it: a turn asked faster than the walk allows stops when asked)
		omega = f[1];
		// the foot's place turns the body (R3: out from under the hip)
		double[] s = LimbAdapt.steer(f[0], f[1], footAlong(g), g.side, g.duty, g.cycleTicks, g.strideMax);
		g.stride = s[0];
		g.yaw = s[1];
	}

	/**
	 * Where this leg will land, from its hip, in the walk frame {forward, right} (blocks; the body's own motion until then
	 * is the caller's to add): half a stride along its path.
	 */
	/** R3: the foot's place along the walk from the hips' centroid: its hip's, out from under it (+ forward). */
	public static double footAlong(LimbGaitParams g) {
		return g.along + (g.dir < 0 ? -1.0 : 1.0) * (Double.isFinite(g.out) ? g.out : 0.0);
	}

	/**
	 * R3: where the foot stands out from under the hip, in the walk frame {forward, right} (blocks): along the leg's
	 * facing turned by the hip yaw as the targets turn it ({@code ramp}); not scaled by the ramp (it stands out standing too).
	 */
	public static double[] outAt(LimbGaitParams g, double ramp) {
		double a = Math.toRadians(g.yaw * ramp), o = (g.dir < 0 ? -1.0 : 1.0) * (Double.isFinite(g.out) ? g.out : 0.0);
		return new double[] {o * Math.cos(a), o * Math.sin(a)};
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
		if (!inSwing) {
			double want = LimbAdapt.height(hNom, gr.ref, gr.plane, gr.deep, gr.now, leg, gr.below, Double.NaN);
			if (Double.isFinite(height)) {
				double step = LimbAdapt.STANCE_RATE / 20.0;
				want = height + Math.max(-step, Math.min(step, want - height));
			}
			height = LimbAdapt.stand(want, gr.reachNow, leg);
			lastStanceHeight = height;
			lastStanceReach = gr.reachNow;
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
			}
			boolean landKnown = Double.isFinite(gr.land);
			height = LimbAdapt.height(hNom, gr.ref, gr.plane, gr.deep, landKnown ? gr.land : gr.now, leg, gr.below,
					landKnown ? gr.reachLand : gr.reachNow);
			double from = Double.isFinite(heightFrom) ? heightFrom : height;
			double[] l = LimbAdapt.lift(baseLift, from, height, reachFrom, gr.reachLand, gr.path, leg);
			lift = l[0];
			liftPower = l[1];
		}
		// the centre of mass over the feet: a body following a slope up has its feet ahead of it (LimbAdapt#lean)
		double want = LimbAdapt.lean(hNom, gr.slope);
		lean += Math.max(-LimbAdapt.LEAN_RATE / 20.0, Math.min(LimbAdapt.LEAN_RATE / 20.0, want - lean));
		swing = inSwing;
		apply(g);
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
	}

	/** Forget the terrain (flat again: standing still, a new walk). */
	public void reset() {
		height = heightFrom = lift = Double.NaN;
		liftPower = LimbGait.LIFT_POWER;
		shift = shiftFrom = lean = 0.0;
		asked = false;
		lastStanceHeight = Double.NaN;
		swing = false;
		lastStanceReach = reachFrom = Double.NaN;
		omega = 0.0;
	}
}
