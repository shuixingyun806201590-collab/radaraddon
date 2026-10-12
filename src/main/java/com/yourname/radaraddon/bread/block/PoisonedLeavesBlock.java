package com.yourname.radaraddon.bread.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/** 毒化树叶。只换外观，不随机刻扩散。 */
public class PoisonedLeavesBlock extends Block {
	public PoisonedLeavesBlock() {
		super(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GREEN).sound(SoundType.GRASS)
				.strength(0.2f).noOcclusion().isSuffocating((s, g, p) -> false).isViewBlocking((s, g, p) -> false));
	}
}
