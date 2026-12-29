package com.yourname.radaraddon.ai.acm;

/**
 * Envelope-based fire control. Pure.
 * <ul>
 *   <li>Radar missiles need an own radar lock on the target, a tight track and the target near the nose
 *   (rack axis); IR needs the target in sight inside the rail seeker cone and seeker range.</li>
 *   <li>range &le; Rne: fire. Rne &lt; range &le; Rmax: fire when the aggression covers the margin
 *   ((range - Rne) / (Rmax - Rne) &le; aggression). range &gt; Rmax: never.</li>
 *   <li>At most {@link AcmShotBook#MAX_IN_AIR_PER_TARGET} in the air per target, launches at least
 *   {@link AcmShotBook#MIN_SPACING} ticks apart.</li>
 * </ul>
 * Launching itself always goes through the real racks (AcmRacks -> DsFireGate.fireSlot).
 */
public final class AcmFireControl {
	public static final double DEFAULT_AGGRESSION = 0.5;
	public static final double RADAR_CONE_DEG = 20.0;
	public static final double IR_CONE_DEG = 30.0;
	public static final double RADAR_MIN = 300.0;
	public static final double IR_MIN = 85.0;
	public static final double RADAR_TRACK_SIGMA = 60.0;

	private AcmFireControl() {
	}

	public static AcmFireDecision decide(AcmFireInput in, AcmWez wez, AcmShotBook book, AcmMissileSpec[] specs) {
		if (in == null || wez == null || book == null) return AcmFireDecision.hold("no input");
		if (in.target == 0L || !Double.isFinite(in.range)) return AcmFireDecision.hold("no target");
		if (!in.loadout.anyAam()) return AcmFireDecision.hold("no aam racks");
		if (book.inAir(in.target, in.now) >= AcmShotBook.MAX_IN_AIR_PER_TARGET) return AcmFireDecision.hold("two in air");
		if (!book.spacingOk(in.now)) return AcmFireDecision.hold("spacing");
		double aggression = Double.isFinite(in.aggression) ? AcmGeo.clamp(in.aggression, 0.0, 1.0) : DEFAULT_AGGRESSION;
		AcmFireDecision best = null;
		double bestRatio = Double.POSITIVE_INFINITY;
		String why = "no weapon";
		for (int k = 1; k < AcmKinds.COUNT; k++) {
			if (in.loadout.count(k) <= 0) continue;
			AcmMissileSpec spec = specs != null && k < specs.length && specs[k] != null ? specs[k] : AcmMissileSpec.defaults(k);
			if (k == AcmKinds.IR && in.loadout.closeSpec != null) spec = in.loadout.closeSpec;
			if (AcmKinds.radar(k)) {
				if (!in.radarLocked) {
					why = "no radar lock";
					continue;
				}
				if (!(in.uncertainty <= RADAR_TRACK_SIGMA)) {
					why = "track poor";
					continue;
				}
				if (in.offNoseDeg > RADAR_CONE_DEG) {
					why = "off nose";
					continue;
				}
				if (in.range < RADAR_MIN) {
					why = "too close";
					continue;
				}
			} else {
				if (!in.visual) {
					why = "no visual";
					continue;
				}
				if (in.offNoseDeg > (in.loadout.closeSpec == null ? IR_CONE_DEG : spec.railConeDeg)) {
					why = "off nose";
					continue;
				}
				if (in.range > spec.seekerRange) {
					why = "seeker range";
					continue;
				}
				if (in.range < IR_MIN) {
					why = "too close";
					continue;
				}
			}
			if (!wez.has(k)) {
				why = "no wez";
				continue;
			}
			double rmax = wez.rmax(k, in.ownSpeed, in.altDiff, in.aspectDeg, in.tgtSpeed);
			double rne = Math.min(rmax, wez.rne(k, in.ownSpeed, in.altDiff, in.aspectDeg, in.tgtSpeed));
			if (!(in.range <= rmax)) {
				why = "beyond rmax";
				continue;
			}
			if (in.range > rne) {
				double margin = rmax > rne ? (in.range - rne) / (rmax - rne) : 1.0;
				if (margin > aggression) {
					why = "outside rne";
					continue;
				}
			}
			double ratio = rne > 1.0 ? in.range / rne : in.range;
			if (best == null || ratio < bestRatio) {
				best = new AcmFireDecision(true, k, in.range, rmax, rne, in.range <= rne ? "inside rne" : "aggressive");
				bestRatio = ratio;
			}
		}
		return best != null ? best : AcmFireDecision.hold(why);
	}

	/** Weight of the pilot persona's aggression around the server-wide /radar_acm aggression. */
	public static final double PERSONA_WEIGHT = 0.6;
	public static final double AGGRESSION_MIN = 0.05;
	public static final double AGGRESSION_MAX = 0.95;

	/**
	 * Per-pilot Rne..Rmax willingness: server aggression shifted by the persona (AcmPersona.aggression 0..1,
	 * 0.5 neutral). Monotonic in both; a neutral pilot keeps exactly the server value. Clamped so even the
	 * boldest pilot never fires at the Rmax edge and even the most careful one still takes inside-Rne shots.
	 */
	public static double personaAggression(double serverAggression, double personaAggression) {
		double s = Double.isFinite(serverAggression) ? AcmGeo.clamp(serverAggression, 0.0, 1.0) : DEFAULT_AGGRESSION;
		double p = Double.isFinite(personaAggression) ? AcmGeo.clamp(personaAggression, 0.0, 1.0) : 0.5;
		return AcmGeo.clamp(s + PERSONA_WEIGHT * (p - 0.5), AGGRESSION_MIN, AGGRESSION_MAX);
	}

	/** Target aspect: angle between the target's velocity and the line from target to shooter. */
	public static double aspectDeg(AcmContact t, double sx, double sy, double sz) {
		double sp = t.speed();
		if (sp < 1.0e-3) return 0.0;
		double[] u = AcmGeo.norm(sx - t.x, sy - t.y, sz - t.z);
		double c = (t.vx * u[0] + t.vy * u[1] + t.vz * u[2]) / sp;
		return Math.toDegrees(Math.acos(AcmGeo.clamp(c, -1.0, 1.0)));
	}
}
