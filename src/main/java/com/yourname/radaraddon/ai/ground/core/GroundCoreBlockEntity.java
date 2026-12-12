package com.yourname.radaraddon.ai.ground.core;

import com.yourname.radaraddon.ai.ground.GroundPilots;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 地面 AI 核心的方块实体（GV-1）：向 {@link GroundCores} 报到 / 注销；服务端每 tick 让 {@link GroundPilots} 跑本船驾驶员并写驱动覆盖。
 * 可选 DriveModel NBT 保存卡车测试车型；旧核心仍自动识别履带/轮胎。被拆（不是区块卸载）→ AI 放手、本船驻车（{@code GroundDriveOverride.park}）。顶层类。
 */
public class GroundCoreBlockEntity extends BlockEntity {
	private boolean unloading;
	private String driveModel="";

	public GroundCoreBlockEntity(BlockPos pos, BlockState state) {
		super(GroundCoreRegistry.CORE_BE.get(), pos, state);
	}

	/** 服务端 tick（{@link GroundCoreTicker}）。 */
	void serverTick() {
		if (level == null || level.isClientSide || !VsPhysics.isLiveLevel(level)) return;
		GroundPilots.coreTick(level, worldPosition, facing(), driveModel);
	}

	@Override
	public void load(net.minecraft.nbt.CompoundTag tag) {
		super.load(tag);
		driveModel = tag.getString("DriveModel");
	}

	@Override
	protected void saveAdditional(net.minecraft.nbt.CompoundTag tag) {
		super.saveAdditional(tag);
		if (!driveModel.isEmpty()) tag.putString("DriveModel", driveModel);
	}

	private Direction facing() {
		BlockState s = getBlockState();
		return s.hasProperty(HorizontalDirectionalBlock.FACING) ? s.getValue(HorizontalDirectionalBlock.FACING) : Direction.NORTH;
	}

	@Override
	public void onLoad() {
		super.onLoad();
		unloading = false;
		if (level != null && !level.isClientSide) GroundCores.loaded(level, worldPosition);
	}

	@Override
	public void setRemoved() {
		if (level != null && !level.isClientSide) {
			GroundCores.removed(level, worldPosition);
			// 区块卸载也会走到这里：只有真被拆 / 打掉才让 AI 放手并驻车
			if (!unloading && VsPhysics.isLiveLevel(level)) GroundPilots.coreBroken(level, worldPosition, facing());
		}
		super.setRemoved();
	}

	@Override
	public void onChunkUnloaded() {
		unloading = true;
		if (level != null && !level.isClientSide) {
			GroundCores.removed(level, worldPosition);
			GroundPilots.coreUnloaded(level, worldPosition);
		}
		super.onChunkUnloaded();
	}
}
