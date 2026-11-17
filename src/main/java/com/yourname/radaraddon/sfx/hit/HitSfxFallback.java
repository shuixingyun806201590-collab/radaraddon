package com.yourname.radaraddon.sfx.hit;

/**
 * SFX-HIT-1 card 3.2-11: with the new sounds turned off on a client, events whose old sound the server no longer plays
 * get it back here (same vanilla sound, volume, pitch as before). Everything else plays nothing (CBC's own sounds return
 * because the mute also needs {@code enabled}).
 */
public final class HitSfxFallback {
	private HitSfxFallback() {}

	public static HitSfxFallbackSound of(int origin, HitSfxKind kind) {
		if (origin == HitSfxEvent.ORIGIN_TURRET) {
			if (kind == HitSfxKind.RICOCHET) return new HitSfxFallbackSound("minecraft:block.anvil.land", 3.0f, 1.7f);
			if (kind == HitSfxKind.PENETRATE || kind == HitSfxKind.NONPEN) return new HitSfxFallbackSound("minecraft:block.anvil.land", 4.0f, 0.55f);
		}
		if (origin == HitSfxEvent.ORIGIN_SOLDIER && kind.flyby()) return new HitSfxFallbackSound("radaraddon:musket_fly_by", 1.0f, 1.0f);
		return null;
	}
}
