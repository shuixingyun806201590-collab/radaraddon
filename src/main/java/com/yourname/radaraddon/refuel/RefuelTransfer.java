package com.yourname.radaraddon.refuel;

/**
 * AR-1: moving fluid from the pod's buffer to the probe's in one tick so that none is made or lost. The amount is what
 * both sides say they can do (simulated), then drain, then fill what was drained, then put any difference back in the
 * pod; what the pod will not take back is reported as stranded for the caller to hold and retry, with an error logged -
 * never dropped. The tanks' own reports are used as they are (a tank that gives or takes more than asked is not clipped
 * away silently - the ledger follows what really moved, and the excess comes back as {@code overrun} for the caller to
 * log). The fuel never sits "in the hose". Any fluid. Top-level class; no game classes.
 */
public final class RefuelTransfer {
	private RefuelTransfer() {}

	/** mB a tick (2 buckets a second) and each side's buffer (mB). */
	public static final int RATE = 100, BUFFER = 4000;

	/** {@code min(rate, podSimDrain, probeSimFill)}, never negative. */
	public static int amount(int podSimDrain, int probeSimFill, int rate) {
		return Math.max(0, Math.min(rate, Math.min(podSimDrain, probeSimFill)));
	}

	/**
	 * One tick's transfer: {@code {filled, returned, stranded, overrun}} (mB). {@code stranded} is drained but neither in the
	 * probe nor back in the pod (the caller holds it and retries); {@code overrun} is how far the tanks broke their word
	 * (more than asked, or a negative answer) - not zero means log an error. With honest tanks pod + probe + stranded never
	 * changes.
	 */
	public static int[] settle(RefuelTank pod, RefuelTank probe, int rate) {
		int n = amount(pod.simDrain(rate), probe.simFill(rate), rate);
		if (n <= 0) {
			return new int[] {0, 0, 0, 0};
		}
		int drained = pod.drain(n);
		int filled = drained > 0 ? probe.fill(drained) : 0;
		int back = drained - filled;
		int returned = back > 0 ? pod.fill(back) : 0;
		int overrun = excess(drained, n) + excess(filled, Math.max(0, drained)) + excess(returned, Math.max(0, back));
		return new int[] {filled, returned, back - returned, overrun};
	}

	/** How far an answer falls outside 0..asked. */
	private static int excess(int got, int asked) {
		return got < 0 ? -got : Math.max(0, got - asked);
	}
}
