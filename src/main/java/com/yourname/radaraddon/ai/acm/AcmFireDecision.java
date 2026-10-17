package com.yourname.radaraddon.ai.acm;

/** Fire control verdict. Immutable top-level class. */
public final class AcmFireDecision {
	public final boolean fire;
	public final int kind;
	public final double range;
	public final double rmax;
	public final double rne;
	public final String reason;

	public AcmFireDecision(boolean fire, int kind, double range, double rmax, double rne, String reason) {
		this.fire = fire;
		this.kind = kind;
		this.range = range;
		this.rmax = rmax;
		this.rne = rne;
		this.reason = reason == null ? "" : reason;
	}

	public static AcmFireDecision hold(String reason) {
		return new AcmFireDecision(false, AcmKinds.NONE, Double.NaN, Double.NaN, Double.NaN, reason);
	}
}
