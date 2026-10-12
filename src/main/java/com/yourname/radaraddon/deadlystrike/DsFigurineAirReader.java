package com.yourname.radaraddon.deadlystrike;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.Nullable;

/**
 * 外形查询用的空世界。{@code getShape} 不会落到真世界，也不会新建方块实体。
 */
public final class DsFigurineAirReader implements BlockGetter {

	public static final DsFigurineAirReader IT = new DsFigurineAirReader();

	private DsFigurineAirReader() {
	}

	@Nullable
	@Override
	public BlockEntity getBlockEntity(BlockPos pos) {
		return null;
	}

	@Override
	public BlockState getBlockState(BlockPos pos) {
		return Blocks.AIR.defaultBlockState();
	}

	@Override
	public FluidState getFluidState(BlockPos pos) {
		return Fluids.EMPTY.defaultFluidState();
	}

	@Override
	public int getHeight() {
		return 384;
	}

	@Override
	public int getMinBuildHeight() {
		return -64;
	}
}
