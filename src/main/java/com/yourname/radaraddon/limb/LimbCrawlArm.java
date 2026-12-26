package com.yourname.radaraddon.limb;

/**
 * LIMB-12: one arm of a crawling hull (LimbCrawlPlan): fixed - its base relative to the centre of mass in the hull's
 * frame, the way it points out of its base (hull frame, unit), its reach - and the plan's state for it. Top-level class.
 */
public final class LimbCrawlArm {
	public final double[] rel, face;
	public final double reach;
	public int state = LimbCrawlPlan.FREE;
	/** The hold (world) and its face's outward normal, while reaching or gripping. */
	public double[] hold, normal;
	public int ticks;
	/** The last hold it reached for and never shut on (world; null none): not picked again (real client run 3). */
	public double[] missed;

	/** Gait timing in server ticks. The gait owns the waypoint, never a joint angle or a physics anchor. */
	public static final int RELEASE = 3, SWING = 10, PULL = 4;
	public static final double LIFT = 1.2, CROUCH = .09;
	int retry;
	private final double[] tip = new double[3], start = new double[3], retract = new double[3], waypoint = new double[3];
	private boolean measured, fromGrip;
	private double height;

	/** An arm pointing out from the centre (the offline cases' arms). */
	public LimbCrawlArm(double[] rel, double reach) {
		this(rel, rel, reach);
	}

	public LimbCrawlArm(double[] rel, double[] face, double reach) {
		this.rel = rel.clone();
		double l = Math.sqrt(face[0] * face[0] + face[1] * face[1] + face[2] * face[2]);
		this.face = l < 1.0e-9 ? new double[] {0, -1, 0} : new double[] {face[0] / l, face[1] / l, face[2] / l};
		this.reach = reach;
	}

	public boolean ground() {
		return normal != null && normal[1] > 0.5;
	}

	/** The actual claw, not last tick's requested waypoint. */
	void measure(double x, double y, double z) {
		measured = Double.isFinite(x + y + z);
		tip[0] = x;
		tip[1] = y;
		tip[2] = z;
	}

	void reachFor(double[] hit, double[] base, LimbCrawlProbe probe) {
		fromGrip = state == LimbCrawlPlan.GRIPPING;
		for (int j = 0; j < 3; j++) {
			start[j] = measured ? tip[j] : fromGrip ? hold[j] : base[j];
			retract[j] = fromGrip ? .34 * normal[j] : .08 * (base[j] - start[j]);
		}
		// A ceiling grip first pulls clear downward. A step lifts early so the claw clears its riser.
		height = fromGrip && normal[1] < -.5 || hit[4] < -.5 ? -.65 : Math.min(LIFT, reach * .19);
		double[] axis = height < 0 ? DOWN : UP;
		double[] obstruction = probe.cast(start, axis, Math.abs(height) + .35);
		if (obstruction != null) {
			height = Math.copySign(Math.min(Math.abs(height), Math.max(0, Math.abs(start[1] - obstruction[1]) - .35)), height);
		}
		hold = new double[] {hit[0], hit[1], hit[2]};
		normal = new double[] {hit[3], hit[4], hit[5]};
		state = LimbCrawlPlan.REACHING;
		ticks = retry = 0;
	}

	private static final double[] DOWN = {0, -1, 0}, UP = {0, 1, 0};

	public boolean extending() {
		return state == LimbCrawlPlan.REACHING && ticks < RELEASE + SWING;
	}

	/** A reusable grip-centre waypoint. The final approach uses the exact surface normal offset of TASK_GRIP. */
	public double[] swingPoint(double offset) {
		double leave = ease(Math.min(1, (ticks + 1.0) / RELEASE));
		double u = Math.max(0, Math.min(1, (ticks - RELEASE + 1.0) / SWING));
		double along = ease(u);
		for (int j = 0; j < 3; j++) {
			double a = start[j] + leave * retract[j], b = hold[j] + offset * normal[j];
			double t = j != 1 ? along : b > a ? ease(Math.min(1, 1.7 * u)) : ease(Math.max(0, 1.7 * u - .7));
			waypoint[j] = a + (b - a) * t;
		}
		waypoint[1] += 4 * u * (1 - u) * height;
		return waypoint;
	}

	double crouch() {
		if (!fromGrip || state != LimbCrawlPlan.REACHING || ticks >= RELEASE * 2) return 0;
		return CROUCH * Math.sin(Math.PI * (ticks + 1) / (2.0 * RELEASE));
	}

	static double ease(double t) {
		return t * t * (3 - 2 * t);
	}
}
