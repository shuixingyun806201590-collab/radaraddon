package com.yourname.radaraddon.cannon.naval;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 巨炮炮身占位（NG-P0/N4，新 ID {@code radaraddon:naval_cannon_hull}，无物品、无掉落）。顶层类。
 * <p>
 * 不可见、不可选中（轮廓为空），但有整格碰撞：给玩家/实体/炮弹/VS 体素一个与模型外廓一致的 3×3 炮身。
 * 无方块状态属性：主人是截面内相邻的那个巨炮炮段（{@link NavalHullOps#ownerOf}），随 contraption 旋转也不失效。
 * 被炸掉（非移动、非我们自己清理）按比例给主人炮段 CBC 累伤：8 格全掉 = 主人被打坏。
 */
public class NavalCannonHullBlock extends Block {

	public NavalCannonHullBlock(Properties properties) {
		super(properties);
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.INVISIBLE;
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return Shapes.empty();
	}

	@Override
	public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return Shapes.block();
	}

	@Override
	public VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return Shapes.empty();
	}

	@Override
	public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
		return true;
	}

	@Override
	public float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
		return 1.0F;
	}

	@Override
	public PushReaction getPistonPushReaction(BlockState state) {
		return PushReaction.BLOCK;
	}

	@Override
	public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		super.playerWillDestroy(level, pos, state, player);
		// 拆占位 = 拆整段炮：交给主人方块的正常破坏（掉落、BE 清理、连带清环）。
		if (!level.isClientSide()) {
			BlockPos owner = NavalHullOps.ownerOf(level, pos);
			if (owner != null) {
				level.destroyBlock(owner, !player.isCreative(), player);
			}
		}
	}

	@Override
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
		super.onRemove(state, level, pos, newState, isMoving);
		if (!isMoving && !level.isClientSide() && newState.getBlock() != this && level instanceof ServerLevel sl) {
			NavalHullOps.onHullBroken(sl, pos);
		}
	}
}
