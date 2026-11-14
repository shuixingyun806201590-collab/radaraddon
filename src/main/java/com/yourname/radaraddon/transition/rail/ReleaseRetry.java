package com.yourname.radaraddon.transition.rail;

import com.yourname.radaraddon.transition.TransitionOutcome;

/**
 * CVBG-RAIL-1 §3.12 (step-③ design check H1): when an automatic release (open end, derail) fails, the end acts as a
 * buffer instead of retrying every tick - each try that reaches the ship creation burns a VS ship id and a shipyard
 * claim. A refusal (nothing changed) may be retried after {@link #COOLDOWN} ticks; a rollback (the world was touched)
 * is never retried automatically, only a player's click may try again. Pure; top-level class.
 */
public final class ReleaseRetry {

	public static final int COOLDOWN = 200;

	private long retryAt = Long.MIN_VALUE;
	private boolean manualOnly;

	/** May an automatic release be tried at game time {@code now}? */
	public boolean mayAutoTry(long now) {
		return !manualOnly && now >= retryAt;
	}

	/** An automatic release at {@code now} failed with {@code status}. */
	public void failed(long now, TransitionOutcome.Status status) {
		if (status == TransitionOutcome.Status.REFUSED) {
			retryAt = now + COOLDOWN;
		} else {
			manualOnly = true;
		}
	}

	public boolean manualOnly() {
		return manualOnly;
	}
}
