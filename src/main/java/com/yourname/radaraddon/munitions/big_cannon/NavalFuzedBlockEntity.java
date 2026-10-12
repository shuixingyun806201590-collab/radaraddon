package com.yourname.radaraddon.munitions.big_cannon;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBlockEntity;

/**
 * 巨炮 HE/AP 榴弹的引信槽。CBC 自带 {@code FUZED_BLOCK} 只挂原版弹，
 * 我们不能塞进去，所以用独立顶层 BE（禁止内部类）。
 */
public class NavalFuzedBlockEntity extends FuzedBlockEntity {

	public NavalFuzedBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}
}
