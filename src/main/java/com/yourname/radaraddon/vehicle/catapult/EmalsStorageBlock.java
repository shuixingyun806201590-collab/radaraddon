package com.yourname.radaraddon.vehicle.catapult;

import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 弹射器储能飞轮（EM-1 P2 新 ID {@code emals_storage}）：盘式交流发电机，Create 转速充能，每台 121 MJ。顶层类。
 * <p>
 * 轴沿 AXIS 两端贯通（可串轴）；贴着弹射控制台或贴着另一台已接上的飞轮（最多 {@link CatapultTuning#MAX_STORES} 台）。
 * 空手右键循环充能档（应力 SU/RPM，档越高充得越快、吃应力越多）。
 */
public class EmalsStorageBlock extends RotatedPillarKineticBlock implements IBE<EmalsStorageBlockEntity> {

	public EmalsStorageBlock(Properties properties) {
		super(properties);
	}

	@Override
	public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
		return face.getAxis() == state.getValue(AXIS);
	}

	@Override
	public Direction.Axis getRotationAxis(BlockState state) {
		return state.getValue(AXIS);
	}

	@Override
	public VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
		return Shapes.empty();
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
		if (!player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
		if (level.isClientSide) return InteractionResult.SUCCESS;
		return onBlockEntityUse(level, pos, be -> {
			be.cycleCharge(player);
			return InteractionResult.SUCCESS;
		});
	}

	@Override
	public Class<EmalsStorageBlockEntity> getBlockEntityClass() {
		return EmalsStorageBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends EmalsStorageBlockEntity> getBlockEntityType() {
		return RadarAddonMod.EMALS_STORAGE_BE.get();
	}
}
