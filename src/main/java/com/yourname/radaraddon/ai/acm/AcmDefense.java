package com.yourname.radaraddon.ai.acm;

/**
 * Missile defense choice by estimated missile energy and type. Pure.
 * <ul>
 *   <li>Terminal (time-to-go below ~2.5 s or very close): hard BREAK across/into the missile line of sight,
 *   chaff vs radar, flares vs IR, both when unknown.</li>
 *   <li>Low energy (it cannot catch me if I run away at full speed): DRAG cold, slight descent into denser air.</li>
 *   <li>Otherwise: maneuver 39 when {@link AcmGenome#M39_USE} ≥ 0.5 (default). With
 *   {@link AcmBeamHoldParams#ENABLED} the stepper is {@link AcmBeamHold} (horizontal-velocity beam
 *   + combined decoys). {@link AcmGenome#CHAFF_ON_39} enables the decoy burst. Off switch or
 *   {@code ENABLED=false} falls back to {@link AcmM39}. Below the 39 threshold: old BEAM.</li>
 * </ul>
 */
public final class AcmDefense {
	public static final int NONE = 0;
	public static final int DRAG = 1;
	public static final int BEAM = 2;
	public static final int BREAK = 3;
	public static final int M39 = 4;

	public static final double SPEED_MAX = AcmBrain.SPEED_MAX;
	public static final double SPEED_BREAK = AcmBrain.SPEED_TURN;
	public static final double BEAM_AGL = 45.0;
	public static final double DRAG_AGL = 90.0;
	public static final double M39_USE_DEFAULT = 0.85;
	public static final double CHAFF_ON_39_DEFAULT = 0.7;
	public static final double M39_USE_THRESHOLD = 0.5;
	public static final double CHAFF_THRESHOLD = 0.5;

	private AcmDefense() {
	}

	public static String name(int mode) {
		if (mode == DRAG) return "drag";
		if (mode == BEAM) return "beam";
		if (mode == BREAK) return "break";
		if (mode == M39) return "m39";
		return "none";
	}

	public static boolean useM39(AcmGenome g) {
		return AcmGenome.value(g, AcmGenome.M39_USE, M39_USE_DEFAULT) >= M39_USE_THRESHOLD;
	}

	public static boolean chaffOn39(AcmGenome g) {
		return AcmGenome.value(g, AcmGenome.CHAFF_ON_39, CHAFF_ON_39_DEFAULT) >= CHAFF_THRESHOLD;
	}

	/**
	 * @param missileKind AcmKinds code if known from sight (NONE when only the RWR warned)
	 */
	public static AcmDefenseChoice choose(AcmSelf self, AcmThreatView v, boolean dragDefeats, int missileKind) {
		return choose(self, v, dragDefeats, missileKind, null);
	}

	public static AcmDefenseChoice choose(AcmSelf self, AcmThreatView v, boolean dragDefeats, int missileKind,
			AcmGenome g) {
		if (v == null || !v.present) return new AcmDefenseChoice(NONE, self.nx, self.ny, self.nz, AcmBrain.SPEED_CRUISE, 0);
		double bx;
		double bz;
		if (v.hasBearing()) {
			bx = v.bearingX;
			bz = v.bearingZ;
		} else {
			// Warning without bearing: treat the threat as coming from the nose quadrant and turn off it.
			bx = self.nx;
			bz = self.nz;
		}
		if (Math.hypot(bx, bz) < 1.0e-6) {
			bx = self.nx;
			bz = self.nz;
		}
		boolean ir = missileKind == AcmKinds.IR;
		boolean radar = v.radarGuided && !ir;
		if (v.terminal) {
			double[] side = AcmGeo.beamSide(bx, bz, self.nx, self.nz);
			double[] h = AcmGeo.horiz(side[0] + 0.35 * bx, side[2] + 0.35 * bz);
			double dy = AcmGeo.slopeTo(self.y, self.groundY + BEAM_AGL, 120.0, -0.2, 0.05);
			double[] d = AcmGeo.withSlope(h[0], h[2], dy);
			int decoy = radar ? AcmCommand.DECOY_CHAFF : (ir ? AcmCommand.DECOY_FLARE : AcmCommand.DECOY_BOTH);
			return new AcmDefenseChoice(BREAK, d[0], d[1], d[2], SPEED_BREAK, decoy);
		}
		if (v.visual && dragDefeats) {
			double dy = AcmGeo.slopeTo(self.y, self.groundY + DRAG_AGL, 300.0, -0.25, 0.05);
			double[] d = AcmGeo.withSlope(-bx, -bz, dy);
			return new AcmDefenseChoice(DRAG, d[0], d[1], d[2], SPEED_MAX, AcmCommand.DECOY_NONE);
		}
		double[] side = AcmGeo.beamSide(bx, bz, self.nx, self.nz);
		if (useM39(g)) {
			int decoy = AcmCommand.DECOY_NONE;
			if (chaffOn39(g) && !ir) decoy = AcmCommand.DECOY_CHAFF;
			return new AcmDefenseChoice(M39, side[0], 0.0, side[2], SPEED_MAX, decoy);
		}
		double dy = AcmGeo.slopeTo(self.y, self.groundY + BEAM_AGL, 200.0, -0.35, 0.1);
		double[] d = AcmGeo.withSlope(side[0], side[2], dy);
		return new AcmDefenseChoice(BEAM, d[0], d[1], d[2], SPEED_MAX,
				radar ? AcmCommand.DECOY_CHAFF : AcmCommand.DECOY_NONE);
	}
}
