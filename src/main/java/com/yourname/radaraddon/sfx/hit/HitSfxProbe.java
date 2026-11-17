package com.yourname.radaraddon.sfx.hit;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;

/** SFX-HIT-1: Minecraft side of {@link HitSfxRules#material}: block state -> features. Reads only loaded blocks. */
public final class HitSfxProbe {
	private HitSfxProbe() {}

	private static final TagKey<Block> CBC_SPARK = TagKey.create(Registries.BLOCK, new ResourceLocation("createbigcannons", "spark_effect_on_impact"));

	/** Material of a hit block, or null when the position is not loaded (then nothing is reported). */
	public static HitSfxMaterial material(Level level, BlockPos pos, BlockState known) {
		if (level == null || pos == null) return null;
		BlockState state = known;
		if (state == null) {
			if (!level.isLoaded(pos)) return null;
			state = level.getBlockState(pos);
		}
		return material(state);
	}

	public static HitSfxMaterial material(BlockState state) {
		if (state == null) return HitSfxMaterial.CONCRETE;
		boolean water = state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock && state.getFluidState().is(FluidTags.WATER);
		return HitSfxRules.material(soundKey(state.getSoundType()), water, state.is(CBC_SPARK), state.is(BlockTags.LOGS) || state.is(BlockTags.PLANKS));
	}

	/** Name of the vanilla {@link SoundType} constant the rules know (compared by identity; "OTHER" for modded types). */
	public static String soundKey(SoundType t) {
		if (t == SoundType.METAL) return "METAL";
		if (t == SoundType.ANVIL) return "ANVIL";
		if (t == SoundType.NETHERITE_BLOCK) return "NETHERITE_BLOCK";
		if (t == SoundType.COPPER) return "COPPER";
		if (t == SoundType.CHAIN) return "CHAIN";
		if (t == SoundType.LANTERN) return "LANTERN";
		if (t == SoundType.LODESTONE) return "LODESTONE";
		if (t == SoundType.WOOD) return "WOOD";
		if (t == SoundType.BAMBOO_WOOD) return "BAMBOO_WOOD";
		if (t == SoundType.CHERRY_WOOD) return "CHERRY_WOOD";
		if (t == SoundType.NETHER_WOOD) return "NETHER_WOOD";
		if (t == SoundType.STEM) return "STEM";
		if (t == SoundType.SCAFFOLDING) return "SCAFFOLDING";
		if (t == SoundType.BAMBOO) return "BAMBOO";
		if (t == SoundType.LADDER) return "LADDER";
		if (t == SoundType.GRASS) return "GRASS";
		if (t == SoundType.GRAVEL) return "GRAVEL";
		if (t == SoundType.SAND) return "SAND";
		if (t == SoundType.ROOTED_DIRT) return "ROOTED_DIRT";
		if (t == SoundType.MUD) return "MUD";
		if (t == SoundType.PACKED_MUD) return "PACKED_MUD";
		if (t == SoundType.MUDDY_MANGROVE_ROOTS) return "MUDDY_MANGROVE_ROOTS";
		if (t == SoundType.MANGROVE_ROOTS) return "MANGROVE_ROOTS";
		if (t == SoundType.SNOW) return "SNOW";
		if (t == SoundType.POWDER_SNOW) return "POWDER_SNOW";
		if (t == SoundType.MOSS) return "MOSS";
		if (t == SoundType.MOSS_CARPET) return "MOSS_CARPET";
		if (t == SoundType.WET_GRASS) return "WET_GRASS";
		if (t == SoundType.SOUL_SAND) return "SOUL_SAND";
		if (t == SoundType.SOUL_SOIL) return "SOUL_SOIL";
		if (t == SoundType.CROP) return "CROP";
		if (t == SoundType.HARD_CROP) return "HARD_CROP";
		if (t == SoundType.VINE) return "VINE";
		if (t == SoundType.AZALEA) return "AZALEA";
		if (t == SoundType.SWEET_BERRY_BUSH) return "SWEET_BERRY_BUSH";
		return "OTHER";
	}
}
