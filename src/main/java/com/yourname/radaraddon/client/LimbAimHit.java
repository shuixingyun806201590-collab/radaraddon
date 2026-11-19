package com.yourname.radaraddon.client;

import net.minecraft.world.phys.Vec3;

/**
 * LIMB-10 / 11 (client): what the crosshair is on for a tentacle order - its kind (LimbTentacleWheel AIM_*), the point,
 * the block (BlockPos#asLong; 0 none), its face (Direction 3D value; -1 none), the living thing (entity id; -1 none).
 * Immutable. Top-level class.
 */
public final class LimbAimHit {
	public final int aim, face, entity;
	public final Vec3 hit;
	public final long block;

	public LimbAimHit(int aim, Vec3 hit, long block, int face, int entity) {
		this.aim = aim;
		this.hit = hit;
		this.block = block;
		this.face = face;
		this.entity = entity;
	}
}
