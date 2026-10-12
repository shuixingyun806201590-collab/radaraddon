package com.yourname.radaraddon.munitions.big_cannon;

import com.simibubi.create.AllShapes;
import com.simibubi.create.foundation.utility.VoxelShaper;
import com.yourname.radaraddon.cannon.naval.NavalCannonShapes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import rbasamoyai.createbigcannons.munitions.big_cannon.propellant.PowderChargeBlock;

/**
 * 巨炮药包：碰撞对齐加粗模型。顶层类。
 */
public class NavalPowderChargeBlock extends PowderChargeBlock {

	private static final VoxelShaper SHAPES = new AllShapes.Builder(NavalCannonShapes.POWDER).forAxis();

	public NavalPowderChargeBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPES.get(state.getValue(RotatedPillarBlock.AXIS));
	}
}
