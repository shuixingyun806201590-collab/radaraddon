package com.yourname.radaraddon.sfx.hit;

/**
 * SFX-HIT-1: one sound event (server -> client). Top-level class (AGENTS: network field types are top-level).
 * Wire: byte kind, byte material, byte caliber, byte origin, byte count (unsigned), double x, y, z (world), float speed.
 */
public final class HitSfxEvent {
	/** Where it came from: decides the vanilla fallback when the client turned the new sounds off (card 3.2-11). */
	public static final int ORIGIN_GENERIC = 0, ORIGIN_TURRET = 1, ORIGIN_SOLDIER = 2;

	public final HitSfxKind kind;
	public final HitSfxMaterial material;
	public final HitSfxCaliber caliber;
	public final int origin;
	public final double x, y, z;
	public final float speed;
	int count;

	public HitSfxEvent(HitSfxKind kind, HitSfxMaterial material, HitSfxCaliber caliber, int origin, int count, double x, double y, double z, float speed) {
		this.kind = kind;
		this.material = material;
		this.caliber = caliber;
		this.origin = origin;
		this.count = Math.max(1, Math.min(255, count));
		this.x = x;
		this.y = y;
		this.z = z;
		this.speed = speed;
	}

	public int count() { return count; }

	public int priority() { return caliber.priority() * 10 + kind.priority(); }
}
