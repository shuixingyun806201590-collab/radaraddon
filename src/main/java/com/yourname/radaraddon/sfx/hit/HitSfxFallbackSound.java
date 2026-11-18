package com.yourname.radaraddon.sfx.hit;

/** SFX-HIT-1: a vanilla fallback sound (id, volume, pitch); top-level because the client tick uses it. */
public final class HitSfxFallbackSound {
	public final String id;
	public final float volume, pitch;

	public HitSfxFallbackSound(String id, float volume, float pitch) {
		this.id = id;
		this.volume = volume;
		this.pitch = pitch;
	}
}
