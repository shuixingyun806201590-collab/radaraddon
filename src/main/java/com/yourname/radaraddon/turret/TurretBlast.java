package com.yourname.radaraddon.turret;

import com.yourname.radaraddon.destruction.WeaponDestruction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * PL-023 §10: the turret's ammunition going off is one blast of the existing destruction service (blocks by its rules,
 * living damage with it) at a world point - nothing of its own. Top-level class.
 */
public final class TurretBlast {
	private TurretBlast() {}

	public static void at(ServerLevel level, Vec3 world, double power) {
		WeaponDestruction.withEntityDamage(level, null, world.x, world.y, world.z, power);
	}
}
