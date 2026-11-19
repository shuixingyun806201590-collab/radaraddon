package com.yourname.radaraddon.sfx.hit;

/**
 * SFX-HIT-1 single slot (server thread only, never spans ticks): code running inside one CBC
 * {@code calculateBlockPenetration} call says how that hit is reported; the call-site redirect clears it before the call
 * and takes it after (card 3.2-1). DEFAULT = by outcome x material; SKIP = no sound; FORCE = this kind (non-steel still SURFACE).
 */
public final class HitSfxCallTag {
	public static final int DEFAULT = 0, SKIP = 1, FORCE = 2;

	private static int state = DEFAULT;
	private static HitSfxKind forced;

	private HitSfxCallTag() {}

	public static void clear() {
		state = DEFAULT;
		forced = null;
	}

	public static void skip() {
		state = SKIP;
		forced = null;
	}

	public static void force(HitSfxKind kind) {
		if (kind == null) return;
		state = FORCE;
		forced = kind;
	}

	public static int state() { return state; }

	public static HitSfxKind forced() { return forced; }

	/** The kind to report for this call, or null for no sound; clears the slot. */
	public static HitSfxKind take(HitSfxOutcome outcome, HitSfxMaterial material) {
		try {
			if (state == SKIP) return null;
			if (state == FORCE && forced != null) return material == HitSfxMaterial.STEEL ? forced : HitSfxKind.SURFACE;
			return HitSfxRules.kind(outcome, material);
		} finally {
			clear();
		}
	}
}
