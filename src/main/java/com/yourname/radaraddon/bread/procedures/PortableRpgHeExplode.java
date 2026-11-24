package com.yourname.radaraddon.bread.procedures;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import com.yourname.radaraddon.bread.rpg.BreadRpgRules;
import com.yourname.radaraddon.bread.rpg.BreadRpgTerminal;
import com.yourname.radaraddon.destruction.WeaponDestruction;

/** BREAD-B2A HE terminal: surface blast through WeaponDestruction only, living-only area damage. */
public final class PortableRpgHeExplode {
	private PortableRpgHeExplode() {}

	public static void execute(AbstractArrow rocket, BlockHitResult hit) {
		if (rocket == null || !(rocket.level() instanceof ServerLevel level)) {
			return;
		}
		Vec3 at = BreadRpgTerminal.worldCenter(level, rocket, hit);
		if (!WeaponDestruction.beginTerminal(rocket, at, BreadRpgRules.HE_POWER)) {
			return;
		}
		WeaponDestruction.highExplosive(level, rocket, at.x, at.y, at.z, BreadRpgRules.HE_POWER);
		BreadRpgTerminal.hurtLiving(level, rocket, at, BreadRpgRules.HE_RADIUS, BreadRpgRules.HE_DAMAGE);
		BreadRpgTerminal.effects(level, at);
		rocket.discard();
	}
}
