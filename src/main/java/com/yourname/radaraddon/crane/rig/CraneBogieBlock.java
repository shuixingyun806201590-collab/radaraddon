package com.yourname.radaraddon.crane.rig;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * GAN-A v3 travel bogie (龙门吊行走台车; user 11-06 "这轮子都没建模好啊" with dock-crane references): the wheeled foot of a
 * gantry leg on the heavy rail - two flanged wheels rolling along {@link #AXIS}, an end carriage and a seat for the leg.
 * Looks only: it is glued into the gantry like any other block and travels with it (no block entity, no logic of its own;
 * the travel limits stay the rail's, CraneBaseBlockEntity). Placed on a rail it takes the rail's axis. Top-level class.
 */
public class CraneBogieBlock extends Block {
	public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;

	public CraneBogieBlock() {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.COLOR_YELLOW)
				.strength(3.0F, 10.0F)
				.sound(SoundType.METAL)
				// not a full cube: neighbours' faces must not be culled against it (GAN-A v2 rail lesson)
				.noOcclusion()
				.isRedstoneConductor((s, g, p) -> false)
				.isSuffocating((s, g, p) -> false)
				.isViewBlocking((s, g, p) -> false));
		registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.Z));
	}

	/** The model's shape along z (wheels + end carriage, gear motor, pedestal, seat plate); along x the same turned 90°. */
	private static final double[][] BOXES = {{3, 0, 0, 13, 11, 16}, {12, 1, 1, 14.5, 6, 6}, {4, 11, 4, 12, 14, 12},
			{1, 14, 1, 15, 16, 15}};
	private static final VoxelShape ALONG_Z = shape(false);
	private static final VoxelShape ALONG_X = shape(true);

	/** Turned like the block state's y = 90: (x, z) -> (16 - z, x). */
	private static VoxelShape shape(boolean alongX) {
		VoxelShape s = Shapes.empty();
		for (double[] b : BOXES) {
			s = Shapes.or(s, alongX ? Block.box(16 - b[5], b[1], b[0], 16 - b[2], b[4], b[3])
					: Block.box(b[0], b[1], b[2], b[3], b[4], b[5]));
		}
		return s;
	}

	@Override
	@SuppressWarnings("deprecation")
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(AXIS) == Direction.Axis.X ? ALONG_X : ALONG_Z;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(AXIS);
	}

	/** On a heavy rail: along the rail; otherwise along where the placing player looks. */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		BlockState below = ctx.getLevel().getBlockState(ctx.getClickedPos().below());
		Direction.Axis axis = below.getBlock() instanceof CraneRailBlock ? below.getValue(CraneRailBlock.AXIS)
				: ctx.getHorizontalDirection().getAxis();
		return defaultBlockState().setValue(AXIS, axis);
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rotation) {
		return rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90
				? state.setValue(AXIS, state.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X) : state;
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
		tooltip.add(Component.translatable("radaraddon.crane_gantry_bogie.tooltip").withStyle(ChatFormatting.GRAY));
	}
}
