package com.yourname.radaraddon.sfx.hit;

/** SFX-HIT-1: calibre class. SMALL = rifles / machine guns, MEDIUM = autocannon (<= 40 mm), LARGE = big cannon / naval / tank. Wire id = ordinal. */
public enum HitSfxCaliber {
	SMALL, MEDIUM, LARGE;

	public String id() { return name().toLowerCase(java.util.Locale.ROOT); }

	public int priority() { return ordinal(); }

	public static HitSfxCaliber byId(int id) {
		HitSfxCaliber[] v = values();
		return id >= 0 && id < v.length ? v[id] : null;
	}
}
