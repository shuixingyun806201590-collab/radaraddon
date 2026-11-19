package com.yourname.radaraddon.sfx.hit;

/** SFX-HIT-1: impact material. Wire id = ordinal (protocol hitsfx 1). */
public enum HitSfxMaterial {
	STEEL, WOOD, EARTH, WATER, CONCRETE;

	public String id() { return name().toLowerCase(java.util.Locale.ROOT); }

	public static HitSfxMaterial byId(int id) {
		HitSfxMaterial[] v = values();
		return id >= 0 && id < v.length ? v[id] : null;
	}
}
