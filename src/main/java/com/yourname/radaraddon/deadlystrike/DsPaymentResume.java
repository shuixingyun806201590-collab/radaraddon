package com.yourname.radaraddon.deadlystrike;

/**
 * Bind continuation verdict from the spawn ledger. Top-level so the payment tick can name it.
 */
public final class DsPaymentResume {
	public static final int SKIP = 0;
	public static final int SETTLE = 1;
	public static final int REFUND = 2;
	public static final int WAIT = 3;

	private DsPaymentResume() {
	}

	/** Offline players are skipped this round. READY settles; FAILED/ABSENT refunds the same as a same-call miss. */
	public static int of(String spawnPhase, boolean playerOnline) {
		if (!playerOnline) {
			return SKIP;
		}
		if ("READY".equals(spawnPhase)) {
			return SETTLE;
		}
		if ("FAILED".equals(spawnPhase) || "ABSENT".equals(spawnPhase)) {
			return REFUND;
		}
		return WAIT;
	}

	/** A hull that exists or is still spawning must not be refunded by an operator. */
	public static boolean blocksAdminRefund(String spawnPhase) {
		return "READY".equals(spawnPhase) || "PENDING".equals(spawnPhase);
	}
}
