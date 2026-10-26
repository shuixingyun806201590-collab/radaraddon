package com.yourname.radaraddon.cannon.naval;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlockEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonTubeBlock;
import rbasamoyai.createbigcannons.crafting.casting.CannonCastShape;
import rbasamoyai.createbigcannons.index.CBCBigCannonMaterials;

/**
 * CBC 钢制大口径身管/药室，模型在 radaraddon 命名空间。顶层类，避免 Forge CNF。
 * NG-P0/N4：外观盒照旧（模型不改），碰撞收回 1 格；模型外廓由截面 3×3 占位 {@link NavalCannonHullBlock} 承担。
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
				NavalCannonShapes.BARREL, Shapes.block());
	}

	public static NavalCannonTubeBlock builtUpBarrel(BlockBehaviour.Properties properties) {
		return new NavalCannonTubeBlock(properties, () -> CannonCastShape.SMALL,
				NavalCannonShapes.BUILT_UP_BARREL, Shapes.block());
	}

	public static NavalCannonTubeBlock builtUpChamber(BlockBehaviour.Properties properties) {
		return new NavalCannonTubeBlock(properties, () -> CannonCastShape.LARGE,
				NavalCannonShapes.CHAMBER, Shapes.block());
	}

	@Override
	public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
		super.onPlace(state, level, pos, oldState, isMoving);
		if (!level.isClientSide && oldState.getBlock() != this) {
			BigCannonBlock.onPlace(level, pos);
			NavalCannonJoin.afterPlace(level, pos);
			if (!isMoving) {
				NavalHullOps.placeRing(level, pos, state);
			}
		}
	}

	/** NG-P0/N4：截面 3×3 放不下就拒绝放置并提示。 */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockState state = super.getStateForPlacement(context);
		Direction.Axis axis = NavalHullOps.axisOf(state);
		if (state == null || axis == null) {
			return state;
		}
		BlockPos block = NavalHullOps.blocked(context.getLevel(), context.getClickedPos(), axis);
		if (block != null) {
			if (!context.getLevel().isClientSide()) {
				NavalHullOps.tellBlocked(context.getPlayer(), block);
			}
			return null;
		}
		return state;
	}

	@Override
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
		super.onRemove(state, level, pos, newState, isMoving);
		if (!isMoving && !level.isClientSide() && newState.getBlock() != state.getBlock()) {
			NavalHullOps.clearRing(level, pos, state);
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
