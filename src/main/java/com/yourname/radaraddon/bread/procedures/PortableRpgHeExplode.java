package com.yourname.radaraddon.bread.procedures;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import com.yourname.radaraddon.bread.rpg.BreadRpgBlockBreak;
import com.yourname.radaraddon.bread.rpg.BreadRpgRules;
import com.yourname.radaraddon.bread.rpg.BreadRpgTerminal;

/**
 * BREAD-B2A HE terminal (review r4, 3.2a): the hit cell and its 3 nearest face neighbours through BreadRpgBlockBreak
 * (at most 4 blocks / 24 resistance); living-only area damage. No WeaponDestruction, no explosion event.
 */
public final class PortableRpgHeExplode {
	private PortableRpgHeExplode() {}

	public static void execute(AbstractArrow rocket, BlockHitResult hit) {
		if (rocket == null || !(rocket.level() instanceof ServerLevel level)) {
			return;
		}
		Vec3 at = BreadRpgTerminal.begin(level, rocket, hit);
		if (at == null) {
			return;
		}
		BreadRpgBlockBreak.apply(level, hit, BreadRpgTerminal.worldDirection(rocket), false);
		BreadRpgTerminal.hurtLiving(level, rocket, at, BreadRpgRules.HE_RADIUS, BreadRpgRules.HE_DAMAGE);
		BreadRpgTerminal.effects(level, at);
		rocket.discard();
	}
}
