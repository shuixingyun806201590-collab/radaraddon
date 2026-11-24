package com.yourname.radaraddon.bread.procedures;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import com.yourname.radaraddon.bread.rpg.BreadRpgRules;
import com.yourname.radaraddon.bread.rpg.BreadRpgTerminal;
import com.yourname.radaraddon.destruction.WeaponDestruction;
import com.yourname.radaraddon.destruction.WeaponDestructionService;

/**
 * BREAD-B2A HEAT terminal. ERA takes the jet (that one cell goes, nothing behind it); a slat cage catches it (weak
 * surface blast); anything else gets a directed blast along the flight line. Never the vanilla level.explode.
 */
public final class PortableRpgHeatExplode {
	public static final TagKey<Block> ERA = TagKey.create(Registries.BLOCK, new ResourceLocation("radaraddon", "era"));
	public static final TagKey<Block> FENCE_ARMOR = TagKey.create(Registries.BLOCK, new ResourceLocation("radaraddon", "fencearmor"));

	private PortableRpgHeatExplode() {}

	public static void execute(AbstractArrow rocket, BlockHitResult hit) {
		if (rocket == null || !(rocket.level() instanceof ServerLevel level)) {
			return;
		}
		Vec3 at = BreadRpgTerminal.worldCenter(level, rocket, hit);
		if (!WeaponDestruction.beginTerminal(rocket, at, BreadRpgRules.HEAT_POWER)) {
			return;
		}
		BlockPos cell = hit != null ? hit.getBlockPos() : null;
		BlockState state = cell != null ? level.getBlockState(cell) : null;
		if (state != null && state.is(ERA)) {
			WeaponDestructionService.damageCell(level, cell, BreadRpgRules.ERA_DOSE, true);
		} else if (state != null && state.is(FENCE_ARMOR)) {
			WeaponDestruction.highExplosive(level, rocket, at.x, at.y, at.z, BreadRpgRules.HEAT_CAGE_POWER);
		} else {
			WeaponDestruction.directed(level, rocket, at, BreadRpgTerminal.worldDirection(rocket), BreadRpgRules.HEAT_POWER);
		}
		BreadRpgTerminal.hurtLiving(level, rocket, at, BreadRpgRules.HEAT_RADIUS, BreadRpgRules.HEAT_DAMAGE);
		BreadRpgTerminal.effects(level, at);
		rocket.discard();
	}
}
