package com.yourname.radaraddon.crane;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Boom luff hinge (PL-011 "变幅铰座", user 11-03): raises / lowers a boom in the vertical plane. Inside a turret
 * structure it is a hub like a wall-mounted turret: the blocks glued to its FACING side become the next level and turn
 * about that horizontal axis (OrdinanceTelNestOps KIND_LUFF). Unlike a turret it is never driven by the aim - only by
 * its GUI, CC and the seat's luff keys. FACING is horizontal (placed toward where the player looks; the wrench turns
 * it). Must stay a top-level class.
 */
public class BoomLuffHingeBlock extends Block implements EntityBlock, IWrenchable {

	public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

	public BoomLuffHingeBlock() {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.METAL)
				.strength(3.0F, 12.0F)
				.sound(SoundType.METAL)
				.noOcclusion()
				.isRedstoneConductor((s, g, p) -> false)
				.isSuffocating((s, g, p) -> false)
				.isViewBlocking((s, g, p) -> false));
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	public static boolean isHinge(@Nullable BlockState state) {
		return state != null && state.getBlock() instanceof BoomLuffHingeBlock;
	}

	@Nullable
	public static Direction facingOf(@Nullable BlockState state) {
		return isHinge(state) ? state.getValue(FACING) : null;
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	public BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	/** Wrench: turn a quarter clockwise (the hinge axis stays horizontal). */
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
		tooltip.add(Component.translatable("radaraddon.boom_luff_hinge.tooltip").withStyle(ChatFormatting.GRAY));
	}

	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new TelescopicBoomBlockEntity(RadarAddonMod.BOOM_LUFF_HINGE_BE.get(), pos, state);
	}
}
