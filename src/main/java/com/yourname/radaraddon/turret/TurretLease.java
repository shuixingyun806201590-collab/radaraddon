package com.yourname.radaraddon.turret;

/**
 * PL-023: one writer per turret (TK-018 #6). Whoever commands the ring states who they are; a hand (a player laying the
 * gun themselves) always takes it, the crew gunner beats the AI, and a holder who stops writing loses it after
 * {@link #TIMEOUT} game ticks. Not saved (a lease never outlives a restart). Pure Java. Top-level class.
 */
public final class TurretLease {
	public static final int FREE = 0, AI = 1, CREW = 2, HAND = 3;
	/** Game ticks without a write after which the holder is forgotten. */
	public static final int TIMEOUT = 40;

	private int holder = FREE;
	private long lastWrite = Long.MIN_VALUE;

	/** Who holds the turret at {@code now} (FREE once the holder went quiet). */
	public int holder(long now) {
		if (holder != FREE && (now < lastWrite || now - lastWrite > TIMEOUT)) {
			holder = FREE;
		}
		return holder;
	}

	/** {@code who} wants to write at {@code now}: true and the lease is theirs, false when a higher writer holds it. */
	public boolean claim(int who, long now) {
		if (who <= FREE || who > HAND) {
			return false;
		}
		if (who < holder(now)) {
			return false;
		}
		holder = who;
		lastWrite = now;
		return true;
	}

	/** {@code who} lets go (only the holder can). */
	public void release(int who) {
		if (holder == who) {
			holder = FREE;
		}
	}
}
