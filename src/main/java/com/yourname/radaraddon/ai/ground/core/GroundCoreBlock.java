package com.yourname.radaraddon.ai.ground.core;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;

/**
 * {@code radaraddon:ground_ai_core}（GV-1，PL-007：与 {@code ship_ai_core} 同法的单方块 AI 控制）：地面 AI 车（履带 / 车轮 VS 船）上放一个，
 * FACING = 车头（放置时朝玩家视线方向，同舰船核心）。方块实体每 tick 跑这辆车的驾驶员（{@code GroundPilots}），写驱动覆盖；
 * 打掉核心 = AI 放手、车刹停（驻车到有人接上 Create 转速 / 红石）。只给战役 AI 蓝图用（GV-3 生成的蓝图引用这个 id）。顶层类。
 */
public class GroundCoreBlock extends HorizontalDirectionalBlock implements EntityBlock {
	public GroundCoreBlock() {
		super(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GREEN).strength(5f, 12f).sound(SoundType.METAL));
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
		b.add(FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
	}

	@Override
	public BlockState rotate(BlockState s, Rotation r) {
		return s.setValue(FACING, r.rotate(s.getValue(FACING)));
	}

	@Override
	public BlockState mirror(BlockState s, Mirror m) {
		return s.rotate(m.getRotation(s.getValue(FACING)));
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, java.util.List<Component> tip, TooltipFlag flag) {
		tip.add(Component.translatable("block.radaraddon.ground_ai_core.tooltip"));
	}

	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new GroundCoreBlockEntity(pos, state);
	}

	/** 只在服务端 tick（顶层类 {@link GroundCoreTicker}，无 lambda）。 */
	@Nullable
	@Override
	@SuppressWarnings("unchecked")
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		if (level.isClientSide || type != GroundCoreRegistry.CORE_BE.get()) return null;
		return (BlockEntityTicker<T>) GroundCoreTicker.INSTANCE;
	}
}
