package com.yourname.radaraddon.refuel;

/**
 * AR-1: moving fluid from the pod's buffer to the probe's in one tick so that none is made or lost. The amount is what
 * both sides say they can do (simulated), then drain, then fill what was drained, then put any difference back in the
 * pod; what the pod will not take back is reported as stranded for the caller to hold and retry, with an error logged -
 * never dropped. The fuel never sits "in the hose". Any fluid. Top-level class; no game classes.
 */
public final class RefuelTransfer {
	private RefuelTransfer() {}

	/** mB a tick (2 buckets a second) and each side's buffer (mB). */
	public static final int RATE = 100, BUFFER = 4000;

	/** {@code min(rate, podSimDrain, probeSimFill)}, never negative. */
	public static int amount(int podSimDrain, int probeSimFill, int rate) {
		return Math.max(0, Math.min(rate, Math.min(podSimDrain, probeSimFill)));
	}

	/** One tick's transfer: {@code {filled, returned, stranded}} (mB). */
	public static int[] settle(RefuelTank pod, RefuelTank probe, int rate) {
		int n = amount(pod.simDrain(rate), probe.simFill(rate), rate);
		if (n <= 0) {
			return new int[] {0, 0, 0};
		}
		int drained = clamp(pod.drain(n), n);
		int filled = drained > 0 ? clamp(probe.fill(drained), drained) : 0;
		int back = drained - filled;
		int returned = back > 0 ? clamp(pod.fill(back), back) : 0;
		return new int[] {filled, returned, back - returned};
	}

	private static int clamp(int got, int asked) {
		return Math.max(0, Math.min(asked, got));
	}
}
