package com.yourname.radaraddon.ai.acm;

import com.yourname.radaraddon.MissileFlightProfile;
import com.yourname.radaraddon.MissileFlightProfiles;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.guidance.aam.AamProfile;

/**
 * Builds {@link AcmMissileSpec}s from the live missile tables (MissileFlightProfiles / AamProfile /
 * CombatRangeConfig) once; falls back to {@link AcmMissileSpec#defaults} on any failure.
 */
public final class AcmSpecs {
	private static volatile AcmMissileSpec[] cached;

	private AcmSpecs() {
	}

	public static AcmMissileSpec[] all() {
		AcmMissileSpec[] c = cached;
		if (c != null) return c;
		AcmMissileSpec[] out = new AcmMissileSpec[AcmKinds.COUNT];
		for (int k = 0; k < AcmKinds.COUNT; k++) out[k] = AcmMissileSpec.defaults(k);
		try {
			out[AcmKinds.IR] = build(AcmKinds.IR, "closemissile1tanshe", AamKind.IR_FOX2, CombatRangeConfig.CLOSE_AAM_1_FLY);
			out[AcmKinds.SARH] = build(AcmKinds.SARH, "missile2tanshe", AamKind.SARH_FOX1, CombatRangeConfig.MEDIUM_AAM_FLY);
			out[AcmKinds.ARH_MED] = build(AcmKinds.ARH_MED, "medium_radar_a", AamKind.ARH_FOX3_MED,
					CombatRangeConfig.MEDIUM_RADAR_A_FLY);
			out[AcmKinds.ARH_MED_2] = build(AcmKinds.ARH_MED_2, "medium_radar_d_missile", AamKind.ARH_FOX3_MED_2,
					CombatRangeConfig.MEDIUM_RADAR_D_FLY);
			out[AcmKinds.ARH_FAR] = build(AcmKinds.ARH_FAR, "farmissile1tanshe", AamKind.ARH_FOX3_FAR,
					CombatRangeConfig.FAR_AAM_FLY);
		} catch (Throwable t) {
			for (int k = 0; k < AcmKinds.COUNT; k++) out[k] = AcmMissileSpec.defaults(k);
		}
		cached = out;
		return out;
	}

	private static AcmMissileSpec build(int kind, String className, AamKind aam, double maxFly) {
		MissileFlightProfile p = MissileFlightProfiles.forClass(className);
		AamProfile a = kind == AcmKinds.IR ? AamProfile.forRack(aam, 13) : AamProfile.of(aam);
		return new AcmMissileSpec(kind, p.thrustPerTick(), p.boostTicks(), p.burnTicks(), p.boostThrustMultiplier(),
				p.maxSpeed(), p.minSpeed(), p.coastDrag(), p.dragCoeff(), p.minControlSpeed(), maxFly,
				a.pitbullRange(), a.requiresIllumination(), a.seekerRange(), a.railHalfConeDeg());
	}

	/** AcmKinds code for a seen missile entity's airframe kind. */
	public static int ofAam(AamKind k) {
		if (k == AamKind.IR_FOX2 || k == AamKind.AA_IR_RADAR) return AcmKinds.IR;
		if (k == AamKind.SARH_FOX1) return AcmKinds.SARH;
		if (k == AamKind.ARH_FOX3_MED) return AcmKinds.ARH_MED;
		if (k == AamKind.ARH_FOX3_MED_2) return AcmKinds.ARH_MED_2;
		if (k == AamKind.ARH_FOX3_FAR || k == AamKind.VLS_SAM) return AcmKinds.ARH_FAR;
		return AcmKinds.NONE;
	}
}
