package com.yourname.radaraddon.cannon.naval;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;

/**
 * 巨炮方块/炮弹识别。顶层类，禁止内部类型。
 */
public final class NavalCannonIds {

	private NavalCannonIds() {}

	public static boolean isNavalBlock(@Nullable Block block) {
		return block instanceof NavalCannonTubeBlock || block instanceof NavalScrewBreechBlock;
	}

	public static boolean isNavalMunition(@Nullable Block block) {
		return block instanceof com.yourname.radaraddon.munitions.big_cannon.NavalPowderChargeBlock
				|| block instanceof com.yourname.radaraddon.munitions.big_cannon.NavalApShellBlock
				|| block instanceof com.yourname.radaraddon.munitions.big_cannon.NavalHeShellBlock
				|| block instanceof com.yourname.radaraddon.munitions.big_cannon.NavalNukeShellBlock
				|| block instanceof com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodBlock
				|| block instanceof com.yourname.radaraddon.munitions.big_cannon.NavalApShotBlock;
	}

	public static boolean isNavalBlock(@Nullable BlockState state) {
		return state != null && isNavalBlock(state.getBlock());
	}

	public static boolean isNavalContraption(@Nullable MountedBigCannonContraption cannon) {
		if (cannon == null || cannon.getBlocks() == null) {
			return false;
		}
		for (StructureTemplate.StructureBlockInfo info : cannon.getBlocks().values()) {
			if (info != null && isNavalBlock(info.state())) {
				return true;
			}
		}
		return false;
	}

	public static boolean isNavalProjectile(@Nullable Entity entity) {
		if (entity == null) {
			return false;
		}
		String n = entity.getClass().getSimpleName().toLowerCase();
		return n.startsWith("naval") && (n.contains("shell") || n.contains("shot") || n.contains("landing") || n.contains("pod"));
	}
}
