package com.yourname.radaraddon.bread.hardkill;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;

/**
 * B2A-2 3.4: an APS's frame, in the same order as BreadHmgAim - as built (block coordinates) → turned by the turret it
 * rides on (TurretFrames; unchanged when not on a live turret) → VS ship → world. And the way back for a world direction.
 */
public final class BreadApsFrame {
	private BreadApsFrame() {}

	/** World position of a point given as built in the block's coordinates; null when the ship has no transform. */
	public static Vec3 worldPoint(Level level, BlockPos pos, Vec3 built) {
		var mount = ContraptionWeapons.current(level);
		if (mount != null) return mount.point(built);
		Vec3 at = TurretFrames.point(level, pos, built, 1.0F);
		Object ship = VsPhysics.shipAt(level, pos);
		return ship == null ? at : VsPhysics.pointToWorld(ship, at, false);
	}

	/** World direction of a direction given as built; null when the ship has no transform. */
	public static Vec3 worldDir(Level level, BlockPos pos, Vec3 built) {
		var mount = ContraptionWeapons.current(level);
		if (mount != null) return mount.direction(built);
		Vec3 turned = TurretFrames.direction(level, pos, built, 1.0F);
		Object ship = VsPhysics.shipAt(level, pos);
		return ship == null ? turned : VsPhysics.directionToWorld(ship, turned, false);
	}

	/** A world direction back into the block's coordinates as built (ship → turret undone); null without a frame. */
	public static Vec3 toBuilt(Level level, BlockPos pos, Vec3 world) {
		var mount = ContraptionWeapons.current(level);
		if (mount != null) return mount.directionToBuilt(world);
		Object ship = VsPhysics.shipAt(level, pos);
		Vec3 d = ship == null ? world : VsPhysics.directionToLocal(ship, world, false);
		if (d == null) return null;
		Vec3 built = TurretFrames.directionToBuilt(level, pos, d, 1.0F);
		return built == null ? d : built;
	}

	/** The structural parent ship, never a ship inferred from a contraption-local block address. */
	public static Object ship(Level level, BlockPos pos) {
		var mount = ContraptionWeapons.current(level);
		return mount == null ? VsPhysics.shipAt(level, pos) : mount.motherShip();
	}
}
