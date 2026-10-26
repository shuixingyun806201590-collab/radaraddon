package com.yourname.radaraddon.ai.acm;

/**
 * Point-mass numbers the brain needs about one missile kind. Units: blocks, blocks/tick, ticks.
 * In game {@code AcmSpecs} builds these from MissileFlightProfiles / AamProfile / CombatRangeConfig; the
 * {@link #defaults(int)} copy exists for unit tests and as a safe fallback (tools/ai/test_acm_a1a2.py checks
 * it against the Java source so the two cannot drift silently).
 */
public final class AcmMissileSpec {
	public final int kind;
	public final double thrust;
	public final int boostTicks;
	public final int burnTicks;
	public final double boostMul;
	public final double maxSpeed;
	public final double minSpeed;
	public final double coastDrag;
	public final double dragCoeff;
	public final double minControlSpeed;
	/** Flight envelope (MissileBurnout.envelope), blocks. */
	public final double maxFly;
	/** Active seeker turn-on distance to target; 0 = none (IR / SARH). */
	public final double pitbullRange;
	public final boolean illumination;
	public final double seekerRange;
	public final double railConeDeg;

	public AcmMissileSpec(int kind, double thrust, int boostTicks, int burnTicks, double boostMul, double maxSpeed,
			double minSpeed, double coastDrag, double dragCoeff, double minControlSpeed, double maxFly,
			double pitbullRange, boolean illumination, double seekerRange, double railConeDeg) {
		this.kind = kind;
		this.thrust = thrust;
		this.boostTicks = boostTicks;
		this.burnTicks = burnTicks;
		this.boostMul = boostMul;
		this.maxSpeed = maxSpeed;
		this.minSpeed = minSpeed;
		this.coastDrag = coastDrag;
		this.dragCoeff = dragCoeff;
		this.minControlSpeed = minControlSpeed;
		this.maxFly = maxFly;
		this.pitbullRange = pitbullRange;
		this.illumination = illumination;
		this.seekerRange = seekerRange;
		this.railConeDeg = railConeDeg;
	}

	public boolean radar() {
		return AcmKinds.radar(kind);
	}

	public double thrustAt(int age) {
		if (burnTicks <= 0 || age >= burnTicks) return 0.0;
		double mul = age < Math.max(0, boostTicks) ? Math.max(1.0, boostMul) : 1.0;
		return Math.max(0.0, thrust) * mul;
	}

	public static double balance(double thrust, double maxSpeed) {
		return maxSpeed <= 1.0e-6 ? 0.0 : Math.max(0.0, thrust) / (maxSpeed * maxSpeed);
	}

	/** Copy of the source numbers (integrate@e2e467dc). See class comment. */
	public static AcmMissileSpec defaults(int kind) {
		if (kind == AcmKinds.IR) {
			return new AcmMissileSpec(kind, 0.08, 35, 320, 1.40, 6.60, 1.40, 0.990, balance(0.08, 6.60), 1.05,
					2500.0, 0.0, false, 600.0, 45.0); // CLOSE_AAM_FLY (IR-1, 10-26)
		}
		if (kind == AcmKinds.SARH) {
			return new AcmMissileSpec(kind, 0.08, 45, 650, 1.30, 5.25, 1.50, 0.993, balance(0.08, 5.25), 1.15,
					5000.0, 0.0, true, 5000.0, 62.0);
		}
		if (kind == AcmKinds.ARH_MED) {
			return new AcmMissileSpec(kind, 0.08, 45, 650, 1.30, 5.25, 1.50, 0.993, balance(0.08, 5.25), 1.15,
					5000.0, 5000.0 * 0.55, false, 5000.0, 62.0);
		}
		if (kind == AcmKinds.ARH_FAR) {
			return new AcmMissileSpec(kind, 0.16, 50, 900, 1.20, 5.70, 1.55, 0.994, balance(0.16, 5.70), 1.20,
					8000.0, 5000.0, false, 8000.0, 58.0);
		}
		return new AcmMissileSpec(AcmKinds.NONE, 0.05, 40, 700, 1.20, 4.0, 1.0, 0.9992, balance(0.05, 4.0), 0.9,
				4000.0, 0.0, false, 500.0, 45.0);
	}
}
