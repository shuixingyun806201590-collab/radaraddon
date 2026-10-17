package com.yourname.radaraddon.ai.acm;

/**
 * ACM shared contract: the most urgent inbound missile as this aircraft can know it
 * (RWR missile warning or a visually seen motor plume). Immutable top-level class.
 */
public final class AcmThreatView {
	public static final AcmThreatView NONE = new AcmThreatView(false, Double.NaN, Double.NaN, Double.NaN,
			Double.NaN, Double.NaN, false, false, false);

	public final boolean present;
	/** Unit vector from me to the missile, NaN when unknown. */
	public final double bearingX;
	public final double bearingY;
	public final double bearingZ;
	/** Blocks, NaN when unknown (RWR only). */
	public final double range;
	/** Ticks, NaN when unknown; +Infinity when the missile cannot reach me on the current geometry. */
	public final double timeToGo;
	public final boolean radarGuided;
	public final boolean terminal;
	public final boolean visual;

	public AcmThreatView(boolean present, double bearingX, double bearingY, double bearingZ, double range,
			double timeToGo, boolean radarGuided, boolean terminal, boolean visual) {
		this.present = present;
		this.bearingX = bearingX;
		this.bearingY = bearingY;
		this.bearingZ = bearingZ;
		this.range = range;
		this.timeToGo = timeToGo;
		this.radarGuided = radarGuided;
		this.terminal = terminal;
		this.visual = visual;
	}

	public boolean hasBearing() {
		return Double.isFinite(bearingX) && Double.isFinite(bearingY) && Double.isFinite(bearingZ);
	}
}
