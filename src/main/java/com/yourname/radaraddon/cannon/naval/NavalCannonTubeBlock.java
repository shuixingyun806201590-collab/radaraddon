package com.yourname.radaraddon.cannon.naval;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlockEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonTubeBlock;
import rbasamoyai.createbigcannons.crafting.casting.CannonCastShape;
import rbasamoyai.createbigcannons.index.CBCBigCannonMaterials;

/**
 * CBC 钢制大口径身管/药室，模型在 radaraddon 命名空间。顶层类，避免 Forge CNF。
 */
public class NavalCannonTubeBlock extends BigCannonTubeBlock {

	public NavalCannonTubeBlock(BlockBehaviour.Properties properties,
			java.util.function.Supplier<CannonCastShape> shape, VoxelShape visual) {
		super(properties, CBCBigCannonMaterials.STEEL, shape, visual);
	}

	public NavalCannonTubeBlock(BlockBehaviour.Properties properties,
			java.util.function.Supplier<CannonCastShape> shape, VoxelShape visual, VoxelShape collision) {
		super(properties, CBCBigCannonMaterials.STEEL, shape, visual, collision);
	}

	public static NavalCannonTubeBlock barrel(BlockBehaviour.Properties properties) {
		return new NavalCannonTubeBlock(properties, () -> CannonCastShape.VERY_SMALL,
				NavalCannonShapes.BARREL, NavalCannonShapes.BARREL);
	}

	public static NavalCannonTubeBlock builtUpBarrel(BlockBehaviour.Properties properties) {
		return new NavalCannonTubeBlock(properties, () -> CannonCastShape.SMALL,
				NavalCannonShapes.BUILT_UP_BARREL, NavalCannonShapes.BUILT_UP_BARREL);
	}

	public static NavalCannonTubeBlock builtUpChamber(BlockBehaviour.Properties properties) {
		return new NavalCannonTubeBlock(properties, () -> CannonCastShape.LARGE,
				NavalCannonShapes.CHAMBER, NavalCannonShapes.CHAMBER);
	}

	@Override
	public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
		super.onPlace(state, level, pos, oldState, isMoving);
		if (!level.isClientSide && oldState.getBlock() != this) {
			BigCannonBlock.onPlace(level, pos);
			NavalCannonJoin.afterPlace(level, pos);
		}
	}

	@Override
	public boolean canWeldSide(Level level, Direction dir, BlockState state, BlockState otherState, BlockPos pos) {
		if (!NavalCannonJoin.allows(state.getBlock(), otherState.getBlock())) {
			return false;
		}
		return super.canWeldSide(level, dir, state, otherState, pos);
	}

	@Override
	public BlockEntityType<? extends BigCannonBlockEntity> getBlockEntityType() {
		return RadarAddonMod.NAVAL_CANNON_BE.get();
	}
}
