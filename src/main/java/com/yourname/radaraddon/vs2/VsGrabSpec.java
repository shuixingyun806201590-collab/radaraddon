package com.yourname.radaraddon.vs2;

/**
 * LIMB-PHYS path B (card 2026-11-23-limb-phys-vs-grab §10): one tentacle's hold on another ship, as the main thread
 * publishes it each tick (immutable; read by VsGrabInducer on the physics thread; stale after {@link #STALE_NANOS}).
 * The claw's grip point in the holding ship's shipyard and its speed against that hull (shipyard frame, blocks/s; the
 * physics extrapolates it within the tick), the held point in the held ship's shipyard, the rope's length now (blocks;
 * pulled only past it), the force cap (N, this hold's share), when. Top-level class.
 */
public final class VsGrabSpec {
	public static final long STALE_NANOS = 2_000_000_000L;
	public final long target;
	public final double cx, cy, cz, cvx, cvy, cvz, hx, hy, hz, length, capN;
	public final long nanos;

	public VsGrabSpec(long target, double cx, double cy, double cz, double cvx, double cvy, double cvz, double hx, double hy, double hz, double length,
			double capN, long nanos) {
		this.target = target;
		this.cx = cx;
		this.cy = cy;
		this.cz = cz;
		this.cvx = cvx;
		this.cvy = cvy;
		this.cvz = cvz;
		this.hx = hx;
		this.hy = hy;
		this.hz = hz;
		this.length = length;
		this.capN = capN;
		this.nanos = nanos;
	}
}
