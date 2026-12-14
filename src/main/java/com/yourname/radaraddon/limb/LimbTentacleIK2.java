package com.yourname.radaraddon.limb;

/**
 * LIMB-IK2 P0-A (plan 2026-11-23 §3 P0-A; user 11-23 「我们的机械触手这些需要继续升级」): one tentacle's tick solve with
 * second-order posture goals ({@link LimbIkPosture}) and, where the warm start is stuck, candidate solutions weighed and
 * taken over steadily - instead of LimbTentacleIK#solveTick handing the joints a straight-limb restart in one tick.
 * <ul>
 *   <li>Each tick: the warm solve from the asked joints, with the posture goals.</li>
 *   <li>Warm more than {@link LimbTentacleIK#RESTART_ERR} off: candidates from the straight limb and from the comfortable
 *       pose too; each scored residual + {@link #W_JUMP} × its largest joint change / 90°; one better than the warm by
 *       {@link LimbTentacleIK#RESTART_GAIN} becomes the guide (the 6.93-block fold of real client 11-18 is still left).</li>
 *   <li>A guide is solved on each tick (it follows the target) and the asked joints go toward it at most
 *       {@link #TRANSITION_DEG} a tick each (no change-over in one tick), until within {@link #ARRIVE_DEG}; dropped when the warm
 *       solve alone does as well.</li>
 * </ul>
 * The joints' own motion (speed, acceleration) is the follower's (LimbJointProfile). Pure, one per tentacle (not saved);
 * top-level class.
 */
public final class LimbTentacleIK2 {
	/** Score: blocks of residual one 90-degree change of a joint is worth. */
	public static final double W_JUMP = 0.5;
	/** The most an asked joint moves toward the guide a tick (degrees); arrived within ARRIVE_DEG. */
	public static final double TRANSITION_DEG = 9.0, ARRIVE_DEG = 1.0;

	/** Ticks over which the posture shaping fades once the target holds still (it stops reshaping a reached pose). */
	public static final int SETTLE_TICKS = 40;
	/** The target held still: within this of the last tick's (blocks). */
	public static final double STILL = 0.05;

	private double[] guide;
	private double[] lastTarget;
	private int still;
	/** Diagnostics: candidates taken as guides, and the last tick's largest asked-joint change (degrees). */
	private int switches;
	private double lastJump;

	/** Guides taken so far (diagnostics). */
	public int switches() {
		return switches;
	}

	/** The largest change of an asked joint on the last call (degrees; diagnostics). */
	public double lastJump() {
		return lastJump;
	}

	/** A guide is being taken over now. */
	public boolean guiding() {
		return guide != null;
	}

	/** Forget the guide (a new order, a reset of the joints). */
	public void reset() {
		guide = null;
		lastTarget = null;
		still = 0;
	}

	/** All tasks share the measured-pose tracking and joint profile. A loaded contact may
	 * not switch branches while tracking. For a new contact, try the warm pose first,
	 * then recover from a fold only when it leaves a large position error. */
	public double motion(int facing, int[][] h, double[] rest, double[] pose, double[] target, double[] axis,
			double[][][] cells, LimbTentacleSolid solid, double[] comfort, double[][] others,
			boolean constrained, boolean measured, boolean blocked, boolean avoid) {
		if (!constrained && !measured) {
			return solveTick(facing, h, rest, pose, target, axis, cells, solid, comfort, others);
		}
		guide = null;
		LimbIkPosture post = !constrained && avoid ? follow(facing, h, comfort, pose, target, others) : null;
		int rounds = blocked ? LimbTentacleIK.ROUNDS_NEAR : measured ? LimbTentacleWay.ROUNDS : LimbTentacleIK.ROUNDS;
		double error = LimbTentacleIK.solve(facing, h, rest, pose, target, axis, cells, solid, rounds, post);
		if (measured || !(error > LimbTentacleIK.RESTART_ERR)) return error;
		double[] retry = new double[pose.length];
		double candidate = LimbTentacleIK.solve(facing, h, rest, retry, target, axis, cells, solid, rounds, null);
		if (candidate + LimbTentacleIK.RESTART_GAIN >= error || !Double.isFinite(candidate)) return error;
		System.arraycopy(retry, 0, pose, 0, pose.length);
		return candidate;
	}

	/**
	 * One tick: {@code values} (asked joints, in place) toward {@code target} / {@code approach} with the posture goals
	 * round {@code comfort}; part points {@code cells} out of {@code solid} (either null: none). Returns the residual of
	 * the joints asked now (blocks).
	 */
	public double solveTick(int f2, int[][] h, double[] gripRest, double[] values, double[] target, double[] approach, double[][][] cells,
			LimbTentacleSolid solid, double[] comfort) {
		return solveTick(f2, h, gripRest, values, target, approach, cells, solid, comfort, null);
	}

	/** P1-A: as above, the arm also kept off itself and off {@code others} (other arms' points in this limb's frame; null: none). */
	public double solveTick(int f2, int[][] h, double[] gripRest, double[] values, double[] target, double[] approach, double[][][] cells,
			LimbTentacleSolid solid, double[] comfort, double[][] others) {
		this.others = others;
		int n2 = values.length;
		double[] before = values.clone();
		boolean held = lastTarget != null && Math.abs(target[0] - lastTarget[0]) < STILL && Math.abs(target[1] - lastTarget[1]) < STILL
				&& Math.abs(target[2] - lastTarget[2]) < STILL;
		still = held ? still + 1 : 0;
		lastTarget = target.clone();
		fade = Math.max(0.0, 1.0 - still / (double) SETTLE_TICKS);
		// a target holding still (the arm reached it, the posture settling): half the rounds - the work done ticks before stands
		int rounds = held && guide == null ? LimbTentacleIK.ROUNDS / 2 : LimbTentacleIK.ROUNDS;
		double rw = LimbTentacleIK.solve(f2, h, gripRest, values, target, approach, cells, solid, rounds, posture(f2, h, comfort, before, target));
		if (guide != null && guide.length != n2) {
			guide = null;
		}
		if (guide != null) {
			double rg = LimbTentacleIK.solve(f2, h, gripRest, guide, target, approach, cells, solid, LimbTentacleIK.ROUNDS, posture(f2, h, comfort, guide.clone(), target));
			if (!(rg + LimbTentacleIK.RESTART_GAIN < rw)) {
				guide = null;   // the warm solve does as well now: it leads
			}
		} else if (rw > LimbTentacleIK.RESTART_ERR) {
			double best = score(rw, values, before);
			double[] pick = null;
			for (int c = 0; c < 2; c++) {
				double[] v = c == 0 ? new double[n2] : comfortStart(comfort, n2);
				double r = LimbTentacleIK.solve(f2, h, gripRest, v, target, approach, cells, solid, LimbTentacleIK.ROUNDS, posture(f2, h, comfort, v.clone(), target));
				double sc = score(r, v, before);
				if (r + LimbTentacleIK.RESTART_GAIN < rw && sc + LimbTentacleIK.RESTART_GAIN < best) {
					best = sc;
					pick = v;
				}
			}
			if (pick != null) {
				guide = pick;
				switches++;
			}
		}
		if (guide != null) {
			// toward the guide from the joints asked before, at most TRANSITION_DEG each
			double far = 0.0;
			for (int k = 0; k < n2; k++) {
				double d = guide[k] - before[k];
				values[k] = before[k] + Math.max(-TRANSITION_DEG, Math.min(TRANSITION_DEG, d));
				far = Math.max(far, Math.abs(d));
			}
			if (far <= ARRIVE_DEG) {
				System.arraycopy(guide, 0, values, 0, n2);
				guide = null;
			}
		}
		double jump = 0.0;
		for (int k = 0; k < n2; k++) {
			jump = Math.max(jump, Math.abs(values[k] - before[k]));
		}
		lastJump = jump;
		double[] tip = LimbTentacleIK.forward(f2, h, values, gripRest, null, null);
		return Math.sqrt(sq(tip[0] - target[0]) + sq(tip[1] - target[1]) + sq(tip[2] - target[2]));
	}

	private double fade = 1.0;
	private double[][] others;
	/** The arm's length (pivot to pivot, blocks) for the hinges it was measured on. */
	private double length;
	private int[][] lengthOf;

	private LimbIkPosture posture(int f2, int[][] h, double[] comfort, double[] start, double[] target) {
		if (length <= 0.0 || lengthOf != h) {
			lengthOf = h;
			length = 0.0;
			for (int j = 0; j + 1 < h.length; j++) {
				double[] a = LimbKinematics.pivot(f2, h[j]), b = LimbKinematics.pivot(f2, h[j + 1]);
				length += Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]));
			}
			length += 1.0;   // the last segment to the grip point, about
		}
		return new LimbIkPosture(comfort, start).line(LimbKinematics.pivot(f2, h[0]), target).near(length).scaled(fade).space(others);
	}

	/**
	 * P1-A/B: the posture for a solve made elsewhere (LimbTentacle's reach / follow from the real joints): the target's
	 * stillness tracked as in {@link #solveTick}, the arm kept off itself and {@code others}.
	 */
	public LimbIkPosture follow(int f2, int[][] h, double[] comfort, double[] values, double[] target, double[][] others) {
		boolean held = lastTarget != null && Math.abs(target[0] - lastTarget[0]) < STILL && Math.abs(target[1] - lastTarget[1]) < STILL
				&& Math.abs(target[2] - lastTarget[2]) < STILL;
		still = held ? still + 1 : 0;
		lastTarget = target.clone();
		fade = Math.max(0.0, 1.0 - still / (double) SETTLE_TICKS);
		this.others = others;
		return posture(f2, h, comfort, values.clone(), target);
	}

	private static double[] comfortStart(double[] comfort, int n2) {
		double[] v = new double[n2];
		for (int k = 0; k < n2 && comfort != null && k < comfort.length; k++) {
			v[k] = Double.isFinite(comfort[k]) ? comfort[k] : 0.0;
		}
		return v;
	}

	private static double score(double residual, double[] v, double[] from) {
		double most = 0.0;
		for (int k = 0; k < v.length; k++) {
			most = Math.max(most, Math.abs(v[k] - from[k]));
		}
		return residual + W_JUMP * most / 90.0;
	}

	private static double sq(double x) {
		return x * x;
	}
}
