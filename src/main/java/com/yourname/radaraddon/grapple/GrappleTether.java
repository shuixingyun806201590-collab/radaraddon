package com.yourname.radaraddon.grapple;

import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * GRP-1: one grapple rope as the server's main thread keeps it (main thread only, never saved - ropes do not outlive a
 * restart, user decision 4). End A is the cannon's end, end B the hook's; each is a ship id plus its shipyard point, or
 * ship 0 plus a world point (ground). Winch state, which ship computes it now, cached world points of fixed ship ends,
 * and timing for {@code /radar_grapple list}. Top-level class.
 */
public final class GrappleTether {
	public final long id;
	public final String dimension;
	public final long shipA;
	/** Cannon end: re-read from the cannon's muzzle every tick for a cannon rope (the gun aims). */
	public WheelVec localA;
	public final long shipB;
	public final WheelVec localB;
	public final String kind;
	public double length;
	public double speed;
	public double tmax;
	public double distance;
	/** Ship whose physics computes the rope now (0: nobody / handover gap). */
	public long computeShip;
	@Nullable
	public WheelVec worldA, worldB;
	public boolean wasFixedA, wasFixedB;
	public boolean log;
	/** Main-thread cost (ns) and the physics step's cost (µs) seen in reports: sums, counts, maxima (warm = after the rope's first 20 ticks: class loading / JIT). */
	public long mainNsSum, mainNsMax, mainNsMaxWarm, mainCount, mainOver200us;
	public double physUsSum, physUsMax;
	public long physCount, lastReportNanos;
	/** Cannon rope (B-a): the cannon entity, its muzzle in its own frame, the hook entity, the block it struck, its level. */
	@Nullable
	public UUID cannonUuid, hookUuid;
	@Nullable
	public Vec3 muzzleLocal;
	@Nullable
	public BlockPos hookBlock;
	@Nullable
	public ServerLevel level;

	void attachCannon(UUID cannon, Vec3 muzzle, UUID hook, BlockPos block, ServerLevel lvl) {
		this.cannonUuid = cannon;
		this.muzzleLocal = muzzle;
		this.hookUuid = hook;
		this.hookBlock = block;
		this.level = lvl;
	}

	public GrappleTether(long id, String dimension, long shipA, WheelVec localA, long shipB, WheelVec localB, double length,
			double tmax, String kind) {
		this.id = id;
		this.dimension = dimension;
		this.shipA = shipA;
		this.localA = localA;
		this.shipB = shipB;
		this.localB = localB;
		this.length = length;
		this.distance = length;
		this.tmax = tmax;
		this.kind = kind;
	}

	public boolean touches(long ship) {
		return ship > 0 && (shipA == ship || shipB == ship);
	}
}
