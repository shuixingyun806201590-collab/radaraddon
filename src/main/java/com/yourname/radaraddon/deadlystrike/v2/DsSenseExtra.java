package com.yourname.radaraddon.deadlystrike.v2;

/** Per-tick extras the VM can read without querying the world. Not saved. */
public final class DsSenseExtra {
	public static final DsSenseExtra NONE = new DsSenseExtra(Double.NaN, false, false, Double.NaN, false);

	/** Signed degrees from nose to the RWR cue. NaN when there is no cue. */
	public final double rwrRelDeg;
	public final boolean envelopeOk;
	public final boolean minesEmpty;
	/** Line id the unit is currently on, or NaN. */
	public final double mineLine;
	public final boolean fanBearingOk;

	public DsSenseExtra(double rwrRelDeg, boolean envelopeOk, boolean minesEmpty, double mineLine, boolean fanBearingOk) {
		this.rwrRelDeg = rwrRelDeg;
		this.envelopeOk = envelopeOk;
		this.minesEmpty = minesEmpty;
		this.mineLine = mineLine;
		this.fanBearingOk = fanBearingOk;
	}
}
