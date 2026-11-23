package com.yourname.radaraddon.client.vapor;

/** VAPOR-1: one judged aircraft (a VS ship with wings): its state, attitude read-out and tip trails. Plain mutable data. */
public final class VaporAircraft {
	public final long id;
	/** The VS ship object, refreshed every tick (render reads its render transform). */
	Object ship;
	WingScanEntry scan;
	final VaporState state = new VaporState();
	final VaporTrail[] trails = {new VaporTrail(), new VaporTrail()};
	/** +1: the nose is towards +chord in ship space (from the velocity), -1 the other way. */
	int nose = 1;
	boolean overworld = true, active;
	/** Not Long.MIN_VALUE: {@code now - altitudeTick} must not overflow. */
	long altitudeTick = -1_000_000L, seenTick;
	/** Ticks in a row the velocity ran more along the span axis than the chord axis (card §7: chord judged wrong). */
	int spanwiseTicks;
	double ux, uy = 1, uz, wx, wy, wz;

	VaporAircraft(long id) {
		this.id = id;
	}

	boolean visible() {
		return state.sheet > .005 || trails[0].count > 0 || trails[1].count > 0;
	}
}
