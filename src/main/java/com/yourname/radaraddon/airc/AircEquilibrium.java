package com.yourname.radaraddon.airc;

/** AIRC: how a hull sits in still water (the answer of {@link AircStability#solve}). Plain data, top-level. */
public final class AircEquilibrium {
	/** False = the hull weighs more than everything it can displace (it sinks); the other fields then describe nothing. */
	public boolean floats;
	public boolean converged;
	/** The found attitude is restoring in heave, heel and trim. */
	public boolean stable;
	/** Height of the reference point (the centre of mass) above the sea surface, m. */
	public double height;
	/** rad, about the long axis; and about the other horizontal axis. */
	public double heel, trim;
	/** kg the hull could still carry before going under: density * (envelope - water inside) - mass. */
	public double reserve;
	/** m3 displaced at the attitude. */
	public double displaced;
	public int iterations;
	/** Hydrostatic evaluations spent; {@link #exhausted} = the search stopped at its limit of them without an answer. */
	public int evaluations;
	public boolean exhausted;
	/** The hull's up is more than 80 degrees off the world's (by heel, trim or both): it lies on its side, stands on end or is upside down. */
	public boolean capsized;

	@Override
	public String toString() {
		return "eq{floats=" + floats + " converged=" + converged + " stable=" + stable + " height=" + height + " heel=" + heel + " trim=" + trim
				+ " reserve=" + reserve + " displaced=" + displaced + " it=" + iterations + " evals=" + evaluations + (exhausted ? " exhausted" : "")
				+ (capsized ? " capsized" : "") + "}";
	}
}
