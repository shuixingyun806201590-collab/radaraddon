package com.yourname.radaraddon.sfx.hit;

/** SFX-HIT-1: mute CBC's own hit sounds (three call sites, card 3.2-10) only when ours are on and the round is one we report. */
public final class HitSfxMute {
	private HitSfxMute() {}

	public static boolean cbcHitSound(boolean enabled, boolean replaceCbcHitSounds, String entityNamespace) {
		if (!enabled || !replaceCbcHitSounds || entityNamespace == null) return false;
		return entityNamespace.equals("createbigcannons") || entityNamespace.equals("cbcmoreshells") || entityNamespace.equals("radaraddon");
	}
}
