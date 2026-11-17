package com.yourname.radaraddon.sfx.hit;

/** SFX-HIT-1: CBC's kinematic outcome, mirrored without the CBC type (BOUNCE / PENETRATE / STOP). */
public enum HitSfxOutcome {
	BOUNCE, PENETRATE, STOP;

	/** CBC {@code KinematicOutcome#name()} -> ours; unknown -> STOP. */
	public static HitSfxOutcome of(String cbcName) {
		if ("BOUNCE".equals(cbcName)) return BOUNCE;
		if ("PENETRATE".equals(cbcName)) return PENETRATE;
		return STOP;
	}
}
