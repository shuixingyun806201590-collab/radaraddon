package com.yourname.radaraddon.vs2;

/**
 * VSPEED-1: what the server thread tells a ship's {@link VsOverspeedInducer} once a tick, handed over whole (never written into
 * after it is made). `ready`: the chunk columns (packed, sorted) round the hull and along its lane that VS has in physics (ticking,
 * a key of the ticket map, for bakeTicks). The hull's world footprint and its reference point when the server looked, in world
 * coordinates: the reference point is the centre of mass from the tick transform (positionInWorld), the very point the physics
 * thread reads, so the physics thread moves the footprint by how far that point has gone since (code review C1: the box centre
 * differs from the centre of mass by a constant on an uneven hull). The limiter's settings travel with it, so a config
 * reload never tears a step in two. Top-level class (crosses threads).
 */
public final class OverspeedSnapshot {
	public final long[] ready;
	public final double minX, minZ, maxX, maxZ, refX, refZ;
	public final double decel, aMax, margin;
	public final long tick;
	/** System.nanoTime() when made: a snapshot nobody renewed for {@link VsOverspeedInducer#STALE_NS} is dropped (fail-safe). */
	public final long nanos = System.nanoTime();

	public OverspeedSnapshot(long[] readySorted, double minX, double minZ, double maxX, double maxZ, double refX, double refZ,
			double decel, double aMax, double margin, long tick) {
		this.ready = readySorted;
		this.minX = minX;
		this.minZ = minZ;
		this.maxX = maxX;
		this.maxZ = maxZ;
		this.refX = refX;
		this.refZ = refZ;
		this.decel = decel;
		this.aMax = aMax;
		this.margin = margin;
		this.tick = tick;
	}

	/** All numbers finite and the footprint the right way round. */
	public boolean valid() {
		return ready != null && Double.isFinite(minX) && Double.isFinite(minZ) && Double.isFinite(maxX) && Double.isFinite(maxZ)
				&& Double.isFinite(refX) && Double.isFinite(refZ) && minX <= maxX && minZ <= maxZ
				&& decel > 0 && aMax >= decel && margin >= 0;
	}
}
