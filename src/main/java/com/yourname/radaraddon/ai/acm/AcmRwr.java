package com.yourname.radaraddon.ai.acm;

/**
 * Pure copy of what ai/AiRwrPicture gives this aircraft (the player-equivalent RWR sampler): no positions
 * except a localized emitter's ship id + coarse range band. Immutable top-level class.
 */
public final class AcmRwr {
	public static final int KIND_NONE = 0;
	public static final int KIND_SEARCH = 1;
	public static final int KIND_FCR = 2;
	public static final int BAND_NEAR = 0;
	public static final int BAND_MID = 1;
	public static final int BAND_FAR = 2;
	public static final int BAND_UNKNOWN = 3;

	public static final AcmRwr NONE = new AcmRwr(KIND_NONE, -1, Double.NaN, false, false, false, 0L, BAND_UNKNOWN,
			0L);

	public final int kind;
	public final int sector8;
	/** Degrees, atan2(z, x) convention (same as AiRwrPicture.bearingDeg); NaN if unknown. */
	public final double bearingDeg;
	public final boolean locked;
	public final boolean inboundMissile;
	public final boolean localized;
	public final long emitterShipId;
	public final int band;
	public final long tick;

	public AcmRwr(int kind, int sector8, double bearingDeg, boolean locked, boolean inboundMissile,
			boolean localized, long emitterShipId, int band, long tick) {
		this.kind = kind;
		this.sector8 = sector8;
		this.bearingDeg = bearingDeg;
		this.locked = locked;
		this.inboundMissile = inboundMissile;
		this.localized = localized;
		this.emitterShipId = emitterShipId;
		this.band = band;
		this.tick = tick;
	}

	/** Bearing in degrees: exact if given, else sector centre, else NaN. */
	public double bearing() {
		if (Double.isFinite(bearingDeg)) return bearingDeg;
		return sector8 >= 0 ? sector8 * 45.0 : Double.NaN;
	}

	public boolean fcrLock() {
		return kind == KIND_FCR && locked;
	}

	public static double bandRange(int band) {
		if (band == BAND_NEAR) return 1000.0;
		if (band == BAND_MID) return 3500.0;
		if (band == BAND_FAR) return 6500.0;
		return Double.NaN;
	}

	public static double bandSigma(int band) {
		if (band == BAND_NEAR) return 700.0;
		if (band == BAND_MID) return 1500.0;
		return 3000.0;
	}
}
