package com.yourname.radaraddon.crane.rig;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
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
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * GAN-1 (PL-015 gantry crane, user 11-05: "按照这个吊机的设计思路设计龙门吊"): the trolley block (龙门吊小车座). Placed on
 * the top or under the bottom of a girder ({@link #SIDE}: the face toward the girder - DOWN rides on it, UP hangs under
 * it); once the crane is assembled it and everything glued on its other side (boom head, hook, cab) travel along
 * {@link #FACING} on the girder, both ways, as far as the girder goes (CraneRigLayout TROLLEY). Driven with the slide (the
 * crane base's left face, the drive block's boom channel); positive toward FACING. No block entity. Top-level class.
 */
public class CraneTrolleyBlock extends Block implements IWrenchable {
	public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
	public static final DirectionProperty SIDE = BlockStateProperties.VERTICAL_DIRECTION;

	public CraneTrolleyBlock() {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.METAL)
				.strength(3.0F, 12.0F)
				.sound(SoundType.METAL)
				.noOcclusion()
				.isRedstoneConductor((s, g, p) -> false)
				.isSuffocating((s, g, p) -> false)
				.isViewBlocking((s, g, p) -> false));
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SIDE, Direction.DOWN));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, SIDE);
	}

	public static boolean isTrolley(@Nullable BlockState state) {
		return state != null && state.getBlock() instanceof CraneTrolleyBlock;
	}

	@Nullable
	public static Direction facingOf(@Nullable BlockState state) {
		return isTrolley(state) ? state.getValue(FACING) : null;
	}

	@Nullable
	public static Direction sideOf(@Nullable BlockState state) {
		return isTrolley(state) ? state.getValue(SIDE) : null;
	}

	/** Under a block (its bottom face clicked): hangs from it; otherwise rides on what is below. Travels where the player looks. */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		Direction side = ctx.getClickedFace() == Direction.DOWN ? Direction.UP : Direction.DOWN;
		return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection()).setValue(SIDE, side);
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	public BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	/** Wrench: the travel direction a quarter clockwise. */
	@Override
	public InteractionResult onWrenched(BlockState state, UseOnContext context) {
		Level level = context.getLevel();
		if (!level.isClientSide()) {
			level.setBlock(context.getClickedPos(), state.setValue(FACING, state.getValue(FACING).getClockWise()), 3);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
		tooltip.add(Component.translatable("radaraddon.crane_trolley.tooltip").withStyle(ChatFormatting.GRAY));
	}
}
