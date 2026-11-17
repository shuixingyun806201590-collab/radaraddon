package com.yourname.radaraddon.sfx.hit;

/** SFX-HIT-1: distance layer chosen per listener; NONE = out of earshot. */
public enum HitSfxLayer {
	NEAR, MID, FAR, NONE;

	public String id() { return name().toLowerCase(java.util.Locale.ROOT); }
}
