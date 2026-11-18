package com.yourname.radaraddon.sfx.hit;

/** SFX-HIT-1: what kind of sound an impact / pass makes. Wire id = ordinal (keep the order; protocol hitsfx 1). */
public enum HitSfxKind {
	RICOCHET, PENETRATE, NONPEN, SURFACE, FLYBY_SUB, FLYBY_SUPER;

	public boolean flyby() { return this == FLYBY_SUB || this == FLYBY_SUPER; }

	/** Larger = more important when the throttle has to drop events. */
	public int priority() {
		switch (this) {
			case PENETRATE: return 5;
			case RICOCHET: return 4;
			case NONPEN: return 3;
			case FLYBY_SUPER: return 2;
			case FLYBY_SUB: return 1;
			default: return 0;
		}
	}

	public static HitSfxKind byId(int id) {
		HitSfxKind[] v = values();
		return id >= 0 && id < v.length ? v[id] : null;
	}
}
