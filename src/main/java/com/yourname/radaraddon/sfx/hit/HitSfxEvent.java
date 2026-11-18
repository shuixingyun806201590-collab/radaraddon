package com.yourname.radaraddon.sfx.hit;

/**
 * SFX-HIT-1: one sound event (server -> client). Top-level class (AGENTS: network field types are top-level).
 * VFX-HIT-1 adds the geometry the visuals need: a ship anchor (TK-015 rule 1: shipId + shipyard point, 0 = not on a ship),
 * the incoming direction and the world-space face normal (unit, zero = unknown).
 * Wire (protocol 2, {@link HitSfxBatchPacket}): byte kind, material, caliber, origin, count; ship anchor (ShipAnchorCodec:
 * varlong shipId, double world x, y, z, then shipyard x, y, z when on a ship); float speed; 3 bytes direction, 3 bytes normal.
 */
public final class HitSfxEvent {
	/** Where it came from: decides the vanilla fallback when the client turned the new sounds off (card 3.2-11). */
	public static final int ORIGIN_GENERIC = 0, ORIGIN_TURRET = 1, ORIGIN_SOLDIER = 2;

	public final HitSfxKind kind;
	public final HitSfxMaterial material;
	public final HitSfxCaliber caliber;
	public final int origin;
	/** World point (the ship anchor's fallback). */
	public final double x, y, z;
	public final float speed;
	/** Ship anchor: 0 = not on a ship; else the shipyard point (lx, ly, lz). */
	public final long shipId;
	public final double lx, ly, lz;
	/** Incoming direction and face normal (world, unit; zero = unknown). */
	public final float dx, dy, dz, nx, ny, nz;
	int count;

	public HitSfxEvent(HitSfxKind kind, HitSfxMaterial material, HitSfxCaliber caliber, int origin, int count, double x, double y, double z, float speed) {
		this(kind, material, caliber, origin, count, x, y, z, speed, 0L, 0, 0, 0, 0f, 0f, 0f, 0f, 0f, 0f);
	}

	public HitSfxEvent(HitSfxKind kind, HitSfxMaterial material, HitSfxCaliber caliber, int origin, int count, double x, double y, double z, float speed,
	                   long shipId, double lx, double ly, double lz, float dx, float dy, float dz, float nx, float ny, float nz) {
		this.kind = kind;
		this.material = material;
		this.caliber = caliber;
		this.origin = origin;
		this.count = Math.max(1, Math.min(255, count));
		this.x = x;
		this.y = y;
		this.z = z;
		this.speed = speed;
		this.shipId = shipId;
		this.lx = lx;
		this.ly = ly;
		this.lz = lz;
		this.dx = finite(dx);
		this.dy = finite(dy);
		this.dz = finite(dz);
		this.nx = finite(nx);
		this.ny = finite(ny);
		this.nz = finite(nz);
	}

	private static float finite(float v) {
		return Float.isFinite(v) ? v : 0f;
	}

	public int count() { return count; }

	public int priority() { return caliber.priority() * 10 + kind.priority(); }

	public double[] dir() { return new double[]{dx, dy, dz}; }

	public double[] normal() { return new double[]{nx, ny, nz}; }
}
