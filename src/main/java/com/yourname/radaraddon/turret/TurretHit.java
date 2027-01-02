package com.yourname.radaraddon.turret;

import com.yourname.radaraddon.crane.rig.CranePartEntity;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * PL-023 P1: one block of one active turret on a round's flight segment ({@link TurretHits}): the ring and its part, the
 * ship it stands on (null: in the world), the part-local cell and its state when found, how far along the segment
 * (0..1), the hit point and the face normal in the world. Top-level data class.
 */
public final class TurretHit {
	public Vec3 point() { return world; }
	public Vec3 normal() { return normal; }
	public BlockState state() { return state; }
	public BlockPos builtPos() { return TurretAssembler.pivot(ring.getBlockPos()).offset(cell); }
	public boolean breakBlock() { return ring.breakBlock(part, cell, world, true, 0.0); }
	final TurretRingBlockEntity ring;
	final CranePartEntity part;
	@Nullable
	final Object ship;
	final BlockPos cell;
	final BlockState state;
	final double t;
	final Vec3 world;
	final Vec3 normal;

	TurretHit(TurretRingBlockEntity ring, CranePartEntity part, @Nullable Object ship, BlockPos cell, BlockState state, double t, Vec3 world, Vec3 normal) {
		this.ring = ring;
		this.part = part;
		this.ship = ship;
		this.cell = cell;
		this.state = state;
		this.t = t;
		this.world = world;
		this.normal = normal;
	}
}
