package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import javax.annotation.Nullable;

/**
 * GRP-1 / TK-021: one rope as the main thread last published it, for the physics thread of the ship that computes it.
 * {@code selfAnchor} is that ship's shipyard point; the other end is another ship's shipyard point ({@code otherShip} &gt; 0,
 * its own inducer publishes a snapshot and takes the reaction) or a fixed world point (ground, or a ship that is static /
 * frozen: infinitely heavy, no reaction). Length and reel speed for extrapolation, pull level, share count, publish time.
 * Immutable. Top-level class.
 */
public final class TetherLink {
	public final long id;
	public final long computeShip;
	public final WheelVec selfAnchor;
	public final long otherShip;
	@Nullable
	public final WheelVec otherAnchor;
	@Nullable
	public final WheelVec fixedWorld;
	public final double length;
	public final double speed;
	public final double tmax;
	public final int share;
	public final long nanos;

	public TetherLink(long id, long computeShip, WheelVec selfAnchor, long otherShip, @Nullable WheelVec otherAnchor,
			@Nullable WheelVec fixedWorld, double length, double speed, double tmax, int share, long nanos) {
		this.id = id;
		this.computeShip = computeShip;
		this.selfAnchor = selfAnchor;
		this.otherShip = otherShip;
		this.otherAnchor = otherAnchor;
		this.fixedWorld = fixedWorld;
		this.length = length;
		this.speed = speed;
		this.tmax = tmax;
		this.share = Math.max(1, share);
		this.nanos = nanos;
	}

	/** The other end is a fixed world point (no snapshot, no reaction). */
	public boolean otherFixed() {
		return otherShip <= 0;
	}
}
