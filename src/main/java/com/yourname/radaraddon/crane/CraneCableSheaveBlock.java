package com.yourname.radaraddon.crane;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Crane cable sheave (PL-011 "拉索滑轮", user 11-03): one on top of a mast, one at the boom's front; inside a turret
 * structure the boom's sheave links itself to the nearest sheave on a level above it and a steel cable is drawn
 * between them (CraneCableMath, client CraneCableRenderer). Purely visual: the boom luff hinge still turns the boom.
 * It sits upright; FACING is the cable's direction, the drum's axle lies across it. No block entity. Must stay a top-level class.
 */
public class CraneCableSheaveBlock extends Block {

	/** The cable's direction: the drum's axle lies across it (user 11-03: the drum was turned sideways). */
	public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
	/** Small centred box, any facing (the sheave is narrower than a block). */
	private static final VoxelShape SHAPE = Block.box(2, 2, 2, 14, 14, 14);

	public CraneCableSheaveBlock() {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.METAL)
				.strength(2.5F, 10.0F)
				.sound(SoundType.METAL)
				.noOcclusion());
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	public static boolean isSheave(@Nullable BlockState state) {
		return state != null && state.getBlock() instanceof CraneCableSheaveBlock;
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		// place it looking along where the cable will run (toward the boom / the mast)
		return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, net.minecraft.core.BlockPos pos, CollisionContext ctx) {
		return SHAPE;
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	public BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
		tooltip.add(Component.translatable("radaraddon.crane_cable_sheave.tooltip").withStyle(ChatFormatting.GRAY));
	}
}
