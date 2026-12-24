package com.yourname.radaraddon.bread.procedures;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import com.yourname.radaraddon.bread.rpg.BreadRpgBlockBreak;
import com.yourname.radaraddon.bread.rpg.BreadRpgRules;
import com.yourname.radaraddon.bread.rpg.BreadRpgTerminal;
import com.yourname.radaraddon.bread.rpg.InfantryArmorHit;

/**
 * BREAD-B2A HEAT terminal (review r4, 3.2a): blocks only through BreadRpgBlockBreak (line of up to 5 cells, at most 4
 * blocks / 24 resistance, ERA and slat cages stop it); living-only area damage. No WeaponDestruction, no explosion event.
 */
public final class PortableRpgHeatExplode {
	private PortableRpgHeatExplode() {}

	public static void execute(AbstractArrow rocket, BlockHitResult hit) {
		if (rocket == null || !(rocket.level() instanceof ServerLevel level)) {
			return;
		}
		Vec3 at = BreadRpgTerminal.begin(level, rocket, hit);
		if (at == null) {
			return;
		}
		int removed=rocket.getPersistentData().contains("InfantryAt92")
				? InfantryArmorHit.apply(level, rocket, hit)
				: BreadRpgBlockBreak.apply(level, hit, BreadRpgTerminal.worldDirection(rocket), true);
		if (rocket.getPersistentData().contains("InfantryAt92") && Boolean.getBoolean("radaraddon.soldier.debug")) {
			long target=rocket.getPersistentData().getLong("InfantryTarget92");
			long actual=hit==null?0:com.yourname.radaraddon.vs2.VsPhysics.shipId(
					com.yourname.radaraddon.vs2.VsPhysics.shipAt(level,hit.getBlockPos()));
			com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[InfantryAT] terminal={} target={} ship={} point={} blocks={}",
					rocket.getUUID(),target,actual,at,removed);
		}
		BreadRpgTerminal.hurtLiving(level, rocket, at, BreadRpgRules.HEAT_RADIUS, BreadRpgRules.HEAT_DAMAGE);
		BreadRpgTerminal.effects(level, at);
		rocket.discard();
	}
}
