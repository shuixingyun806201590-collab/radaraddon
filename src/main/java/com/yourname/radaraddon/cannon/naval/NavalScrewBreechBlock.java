package com.yourname.radaraddon.cannon.naval;

import com.simibubi.create.AllShapes;
import com.simibubi.create.foundation.utility.VoxelShaper;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.screw_breech.ScrewBreechBlock;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.screw_breech.ScrewBreechBlockEntity;
import rbasamoyai.createbigcannons.index.CBCBigCannonMaterials;

/**
 * 巨炮螺闩。材质走 CBC 钢，可与钢制身管组炮；螺锁模型用我们自己的 PartialModel。
 */
public class NavalScrewBreechBlock extends ScrewBreechBlock {

	private static final VoxelShaper SHAPES = new AllShapes.Builder(
			Shapes.or(NavalCannonShapes.BREECH, NavalCannonShapes.BREECH_LOCK)).forDirectional();

	public NavalScrewBreechBlock(BlockBehaviour.Properties properties) {
		super(properties, CBCBigCannonMaterials.STEEL);
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPES.get(state.getValue(FACING));
	}

	/** NG-P0/N4：碰撞 1 格，外廓由占位承担。 */
	@Override
	public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return Shapes.block();
	}

	@Override
	public PushReaction getPistonPushReaction(BlockState state) {
		return PushReaction.NORMAL;
	}

	@Override
	public boolean isImmovable(BlockState state) {
		return false;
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
	public BlockEntityType<? extends ScrewBreechBlockEntity> getBlockEntityType() {
		return RadarAddonMod.NAVAL_SCREW_BREECH_BE.get();
	}
}
