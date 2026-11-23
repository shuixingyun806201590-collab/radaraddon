package com.yourname.radaraddon.limb;

/**
 * LIMB-IK2 P1-A (plan §3 P1-A 「解不开时报告 BLOCKED/UNREACHABLE，停止/让步，而不是穿模、抖动或无穷重试」): one tentacle's
 * aim watched tick by tick. Held back by blocks and still more than {@link #BLOCKED_RES} off for {@link #BLOCKED_TICKS}:
 * BLOCKED - the joints are held where they are (no pushing on, no jitter) until the target moves {@link #MOVE} or a new
 * order comes. The target past the arm's reach for {@link #UNREACH_TICKS}: UNREACHABLE - told once; the arm keeps
 * stretching toward it (the nearest it gets). Pure; top-level class.
 */
public final class LimbTentacleStuck {
	public static final int OK = 0, BLOCKED = 1, UNREACHABLE = 2;
	public static final int BLOCKED_TICKS = 60, UNREACH_TICKS = 20;
	public static final double BLOCKED_RES = 1.0, MOVE = 1.0;

	private int state, blocked, unreach;
	private double[] at;
	private double res = Double.NaN;

	public int state() {
		return state;
	}

	public double residual() {
		return res;
	}

	public void reset() {
		state = OK;
		blocked = 0;
		unreach = 0;
		at = null;
	}

	/** This tick's target {@code t}: true while BLOCKED on (about) it - the joints are to stay as they are. */
	public boolean frozen(double[] t) {
		if (state != OK && at != null && dist(t, at) >= MOVE) {
			reset();
		}
		return state == BLOCKED;
	}

	/**
	 * After this tick's solve: target {@code t}, the residual, the first pivot, the arm's reach, whether a block held a
	 * joint back last tick. Returns the lang key to tell the driver on a change of state (else null).
	 */
	public String tick(double[] t, double residual, double[] firstPivot, double reach, boolean held) {
		boolean far = Double.isFinite(reach) && dist(t, firstPivot) > reach + 0.5 && residual > 0.5;
		unreach = far ? unreach + 1 : 0;
		blocked = held && residual > BLOCKED_RES ? blocked + 1 : Math.max(0, blocked - 2);
		if (state == OK && unreach >= UNREACH_TICKS) {
			state = UNREACHABLE;
			at = t.clone();
			return "unreachable";
		}
		if (state == OK && blocked >= BLOCKED_TICKS) {
			state = BLOCKED;
			at = t.clone();
			res = residual;
			return "blocked";
		}
		return null;
	}

	private static double dist(double[] a, double[] b) {
		return Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]));
	}
}
