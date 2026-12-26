package com.yourname.radaraddon.limb;

/**
 * LIMB-3 R2: one leg's gait for {@link LimbGait#targets(LimbGaitParams, double, double, LimbLeg, int)} - what the walk
 * plan gives the leg (pattern, duty, cycle, ramp, phase, direction, stride, lift, height) and what the walker's control
 * sets every tick (hip yaw and a signed stride for turning, the height to come down from in a swing on uneven ground).
 * Plain mutable fields (tick data, one per leg). Pure (no game classes). Top-level class.
 */
public final class LimbGaitParams {
	public int pattern = LimbGait.STAND;
	/** Share of the cycle a foot is down. */
	public double duty = LimbGait.duty(LimbGait.TROT);
	/** Ticks per cycle (infinite = standing). */
	public double cycleTicks = Double.POSITIVE_INFINITY;
	/** Ticks the stride takes to grow from nothing after the start / to shrink to nothing after a stop. */
	public double rampTicks = Double.POSITIVE_INFINITY;
	/** Cycle offset of this leg, +1 facing the walking direction / −1 facing back. */
	public double phase;
	public int dir = 1;
	/** Signed angle between the walk and this leg's forward line after accounting for dir. */
	private double mountTurn, mountCos = 1.0, mountSin;

	void setMountTurn(double degrees) {
		if (degrees == mountTurn) return;
		mountTurn = degrees;
		double a = Math.toRadians(degrees);
		mountCos = Math.cos(a);
		mountSin = Math.sin(a);
	}

	double mountTurn() { return mountTurn; }
	double mountCos() { return mountCos; }
	double mountSin() { return mountSin; }
	/** Stride (blocks; negative = the foot runs the other way), lift and stand height (hip to foot centre) of this leg. */
	public double stride, lift, height;
	/** Hip yaw (degrees, + right): the foot's path turned this much from the walking direction (turning). */
	public double yaw;
	/** Height the swing comes down from (the leg's height at lift-off; NaN = {@link #height}): uneven ground. */
	public double heightFrom = Double.NaN;
	/** The swing's lift profile (LimbGait#LIFT_POWER / LIFT_POWER_OBSTACLE). */
	public double liftPower = LimbGait.LIFT_POWER;
	/** The foothold moved along the foot's path (blocks, + forward; LimbAdapt#foothold), the last stance's (the swing's start). */
	public double shift, shiftFrom;
	/** Every foot moved this far along the walk (blocks, + forward): keeps the centre of mass over the feet on a slope. */
	public double lean;
	/** Turning (the plan's): body speed (m/s), this hip from the hips' centroid (walk frame), the farthest hip, stride cap. */
	public double speed, along, side, reachAlong, reachSide, strideMax;
	/**
	 * R3 (user 11-17 「前肢总是好像跪在台阶或者地上」): the foot stands this far out from under the hip along the leg's
	 * facing (blocks, every pattern, standing too: LimbLeg#standOut), and the walk's foot-link posture (LimbLeg#joints:
	 * 1 upright, 0 knee and ankle bent alike) - standing is upright; a walk goes to this over its ramp.
	 */
	public double out, upright = 1.0;
	/** R3: the standing posture (LimbLeg#joints; 1 upright): before a walk's start, after its stop, the stand. */
	public double uprightStand = 1.0;
	/**
	 * R3c: every foot moved this far along the walk (blocks, + forward) so it stays where it stands while the body pitches
	 * (LimbPose#lean) - standing too, not scaled by the walk's ramp.
	 */
	public double pitchLean;
	/**
	 * R3c: the body's pitch (slope per block forward, + nose up): the feet's path tilts with it so it runs along the ground
	 * (a foot further forward reaches further down when the nose is up) - walking (standing the foot does not move along).
	 */
	public double pitch;
	/**
	 * R3f (user 11-17 「原地转向 大概要是15秒左右就能转360°」): a turn on the spot - the most it turns (deg/s, the plan's;
	 * 0 = a walk, not a turn on the spot) and this tick's rate (deg/s, + right; LimbLegControl#steer): every foot runs along
	 * its arc about the centre of mass ({@link #spinAlong}; LimbGait#spinFoot).
	 */
	public double spinMax, spin;
	/** R3f: how much further out than {@link #out} the foot stands turning on the spot (blocks; it steps there, LimbGait#spinFoot). */
	public double spinOut;
	/**
	 * R3f: what the body turns about on the spot - its centre of mass - from the hips' centroid (walk frame, blocks): a
	 * player's walker need not carry its mass in the middle of its legs (offline the legs on the front half turning about
	 * their hips' centroid carried the mass round a 2.5-block circle).
	 */
	public double spinAlong, spinSide;
	/**
	 * R3i (user 11-18 「尽量站着 如果不能保持平衡就趴下」): standing, the foot held off its stand point (blocks, in its own
	 * frame: along its facing, to its right - the hip's yaw) - the body moved over the feet a lost leg left
	 * (LimbWalkPlan#standShift). 0 / 0: where the stand puts it.
	 */
	public double holdAlong, holdSide;
	/**
	 * LIMB-5 (user 11-18 「那现在能否让驾驶员去操作了」): the driver's throttle, 0..1 - the stride at this share
	 * (LimbLegControl#steer: the targets and the ground sampled where the feet land alike), the cadence and the lift as
	 * planned: at 0 the feet step in place and hold the body (offline, the whole ramp scaled - the lift too - the trot
	 * rocked onto a diagonal pair and coasted 0.4 m/s for seconds). The speed changes without a new plan or a jump in the
	 * legs' phase (LimbDriveMath#throttleAt). 1 for a walk asked by command.
	 */
	public double throttle = 1.0;

	public LimbGaitParams copy() {
		LimbGaitParams c = new LimbGaitParams();
		c.pattern = pattern;
		c.duty = duty;
		c.cycleTicks = cycleTicks;
		c.rampTicks = rampTicks;
		c.phase = phase;
		c.dir = dir;
		c.setMountTurn(mountTurn);
		c.stride = stride;
		c.lift = lift;
		c.height = height;
		c.yaw = yaw;
		c.heightFrom = heightFrom;
		c.liftPower = liftPower;
		c.shift = shift;
		c.shiftFrom = shiftFrom;
		c.lean = lean;
		c.speed = speed;
		c.along = along;
		c.side = side;
		c.reachAlong = reachAlong;
		c.reachSide = reachSide;
		c.strideMax = strideMax;
		c.out = out;
		c.upright = upright;
		c.uprightStand = uprightStand;
		c.pitchLean = pitchLean;
		c.pitch = pitch;
		c.spinMax = spinMax;
		c.spin = spin;
		c.spinOut = spinOut;
		c.spinAlong = spinAlong;
		c.spinSide = spinSide;
		c.holdAlong = holdAlong;
		c.holdSide = holdSide;
		c.throttle = throttle;
		return c;
	}
}
