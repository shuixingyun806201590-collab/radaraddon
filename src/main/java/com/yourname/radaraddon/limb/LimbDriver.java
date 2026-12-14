package com.yourname.radaraddon.limb;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * LIMB-5: one walker's driver (LimbDrive, by ship id): who, where the seat is (shipyard), the keys last sent and when,
 * their sequence number, where the driver looks (ship frame), and what the driver last asked (LimbDriveState). Server
 * thread only. Top-level class.
 */
public final class LimbDriver {
	public final UUID driver;
	public final ResourceKey<Level> dim;
	public final long ship;
	public BlockPos seat;
	public int keys;
	public boolean mouse, crawling;
	final LimbManeuver maneuver=new LimbManeuver();
	/** Game time of the last packet taken; its sequence number (Integer.MIN_VALUE: none yet). */
	public long lastTick = Long.MIN_VALUE;
	public int seq = Integer.MIN_VALUE;
	/** Packets taken in the tick {@link #lastTick} (at most LimbDrive#PER_TICK: a press and its release can come together). */
	public int inTick;
	/** Game time until which no action is tried (one the legs refused: not again every tick). */
	public long holdUntil = Long.MIN_VALUE;
	/** Where the driver looks, in the ship's frame (horizontal; null: not known). */
	public Vec3 look;
	public final LimbDriveState state = new LimbDriveState();

	public LimbDriver(UUID driver, ResourceKey<Level> dim, long ship, BlockPos seat) {
		this.driver = driver;
		this.dim = dim;
		this.ship = ship;
		this.seat = seat;
	}
}
