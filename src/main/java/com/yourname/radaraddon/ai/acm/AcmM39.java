package com.yourname.radaraddon.ai.acm;

/**
 * Maneuver 39 as an ACM defense sequence (same chain as {@code DsGraphProgram.maneuver39Chain}):
 * inbound → optional chaff → 90° beam → dive 20 m / 80 t → climb 20 m / 80 t → loop while inbound.
 * Stateful per aircraft; owned by {@link AcmBrain}. Top-level, no inner types.
 */
public final class AcmM39 {
	public static final int PHASE_BEAM = 0;
	public static final int PHASE_DIVE = 1;
	public static final int PHASE_CLIMB = 2;
	public static final long BEAM_TICKS = 40L;
	public static final long VERT_TICKS = 80L;
	public static final double VERT_M = 20.0;
	/** Horizontal |nose · threat| below this counts as notched (~75°). */
	public static final double BEAM_DOT = 0.25;

	private int phase = PHASE_BEAM;
	private long phaseStart = Long.MIN_VALUE;
	private double cycleY = Double.NaN;
	private boolean chaffPending;
	private int lastLoggedPhase = -1;

	public void reset() {
		phase = PHASE_BEAM;
		phaseStart = Long.MIN_VALUE;
		cycleY = Double.NaN;
		chaffPending = false;
		lastLoggedPhase = -1;
	}

	public int phase() {
		return phase;
	}

	public boolean phaseChanged() {
		return lastLoggedPhase != phase;
	}

	public void markLogged() {
		lastLoggedPhase = phase;
	}

	public static String phaseName(int p) {
		if (p == PHASE_DIVE) return "dive";
		if (p == PHASE_CLIMB) return "climb";
		return "beam";
	}

	public AcmDefenseChoice step(AcmSelf self, AcmThreatView v, int decoyPolicy) {
		if (phaseStart == Long.MIN_VALUE) {
			phase = PHASE_BEAM;
			phaseStart = self.tick;
			cycleY = self.y;
			chaffPending = decoyPolicy != AcmCommand.DECOY_NONE;
		}
		advance(self, v);
		double bx;
		double bz;
		if (v != null && v.hasBearing()) {
			bx = v.bearingX;
			bz = v.bearingZ;
		} else {
			bx = self.nx;
			bz = self.nz;
		}
		double[] side = AcmGeo.beamSide(bx, bz, self.nx, self.nz);
		double wantY = cycleY;
		if (phase == PHASE_DIVE) wantY = cycleY - VERT_M;
		wantY = Math.max(wantY, self.groundY + AcmDefense.BEAM_AGL);
		double over = phase == PHASE_BEAM ? 200.0 : VERT_TICKS * Math.max(1.0, self.speed);
		double lo = -0.15;
		double hi = 0.15;
		if (phase == PHASE_DIVE) {
			lo = -0.4;
			hi = 0.05;
		} else if (phase == PHASE_CLIMB) {
			lo = -0.05;
			hi = 0.4;
		}
		double dy = AcmGeo.slopeTo(self.y, wantY, over, lo, hi);
		double[] d = AcmGeo.withSlope(side[0], side[2], dy);
		int decoy = AcmCommand.DECOY_NONE;
		if (chaffPending) {
			decoy = decoyPolicy;
			chaffPending = false;
		}
		return new AcmDefenseChoice(AcmDefense.M39, d[0], d[1], d[2], AcmDefense.SPEED_MAX, decoy);
	}

	private void advance(AcmSelf self, AcmThreatView v) {
		long age = self.tick - phaseStart;
		if (phase == PHASE_BEAM) {
			boolean notched = false;
			if (v != null && v.hasBearing()) {
				double[] n = AcmGeo.horiz(self.nx, self.nz);
				double[] b = AcmGeo.horiz(v.bearingX, v.bearingZ);
				double dot = Math.abs(n[0] * b[0] + n[2] * b[2]);
				notched = dot <= BEAM_DOT;
			}
			if (notched || age >= BEAM_TICKS) {
				phase = PHASE_DIVE;
				phaseStart = self.tick;
			}
		} else if (phase == PHASE_DIVE) {
			if (age >= VERT_TICKS || self.y <= cycleY - VERT_M + 1.0) {
				phase = PHASE_CLIMB;
				phaseStart = self.tick;
			}
		} else if (phase == PHASE_CLIMB && (age >= VERT_TICKS || self.y >= cycleY - 1.0)) {
			phase = PHASE_BEAM;
			phaseStart = self.tick;
			cycleY = self.y;
			chaffPending = true;
		}
	}
}
