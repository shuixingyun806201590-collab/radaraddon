package com.yourname.radaraddon.vs2;

/**
 * VSPEED-1: what the server thread tells a ship's {@link VsOverspeedInducer} once a tick, handed over whole (never written into
 * after it is made). `ready`: the chunk columns (packed, sorted) round the hull and along its lane that VS has in physics (ticking,
 * a key of the ticket map, for bakeTicks). The hull's world footprint and centre when the server looked, in world coordinates;
 * the physics thread moves the footprint by how far the centre has gone since. The limiter's settings travel with it, so a config
 * reload never tears a step in two. Top-level class (crosses threads).
 */
public final class OverspeedSnapshot {
	public final long[] ready;
	public final double minX, minZ, maxX, maxZ, centreX, centreZ;
	public final double decel, aMax, margin;
	public final long tick;
	/** System.nanoTime() when made: a snapshot nobody renewed for {@link VsOverspeedInducer#STALE_NS} is dropped (fail-safe). */
	public final long nanos = System.nanoTime();

	public OverspeedSnapshot(long[] readySorted, double minX, double minZ, double maxX, double maxZ, double centreX, double centreZ,
			double decel, double aMax, double margin, long tick) {
		this.ready = readySorted;
		this.minX = minX;
		this.minZ = minZ;
		this.maxX = maxX;
		this.maxZ = maxZ;
		this.centreX = centreX;
		this.centreZ = centreZ;
		this.decel = decel;
		this.aMax = aMax;
		this.margin = margin;
		this.tick = tick;
	}

	/** All numbers finite and the footprint the right way round. */
	public boolean valid() {
		return ready != null && Double.isFinite(minX) && Double.isFinite(minZ) && Double.isFinite(maxX) && Double.isFinite(maxZ)
				&& Double.isFinite(centreX) && Double.isFinite(centreZ) && minX <= maxX && minZ <= maxZ
				&& decel > 0 && aMax >= decel && margin >= 0;
	}
}
