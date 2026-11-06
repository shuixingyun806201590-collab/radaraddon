package com.yourname.radaraddon.crane.rig;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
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
 * GAN-2 heavy rail (龙门吊重轨, PL-015; user 11-05 chose a rail block of its own): a full block with a steel rail on top
 * along {@link #AXIS} (a 12 px bed and the rail, its real shape). A gantry base one block above the end of a straight line of them travels along it as far as it
 * goes (CraneBaseBlockEntity counts the line in front of the base, rails of the same axis only). People and the gantry's
 * legs stand on it. No block entity. Top-level class.
 */
public class CraneRailBlock extends Block {
	public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;

	public CraneRailBlock() {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.METAL)
				.strength(3.0F, 10.0F)
				.sound(SoundType.METAL)
				// GAN-2 review suggestion 3: Create cannot move it (glue over the rail fails the assembly, not carries it off)
				.pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)
				// GAN-A v2 (user 11-06: "一堆bug"): not a full cube - neighbours' faces must not be culled against it
				.noOcclusion());
		registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.Z));
	}

	/** GAN-A v2: the model's shape - a 12 px concrete bed and the rail on it (head flush with the block top). */
	private static final VoxelShape BED = Block.box(0, 0, 0, 16, 12, 16);
	private static final VoxelShape ALONG_Z = Shapes.or(BED, Block.box(5, 12, 0, 11, 16, 16));
	private static final VoxelShape ALONG_X = Shapes.or(BED, Block.box(0, 12, 5, 16, 16, 11));

	@Override
	@SuppressWarnings("deprecation")
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(AXIS) == Direction.Axis.X ? ALONG_X : ALONG_Z;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(AXIS);
	}

	/** Along where the placing player looks. */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		return defaultBlockState().setValue(AXIS, ctx.getHorizontalDirection().getAxis());
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rotation) {
		return rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90
				? state.setValue(AXIS, state.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X) : state;
	}

	/** A heavy rail along {@code axis} at {@code pos} (a loaded chunk only). */
	public static boolean railAt(Level level, BlockPos pos, Direction.Axis axis) {
		if (!level.isLoaded(pos)) {
			return false;
		}
		BlockState st = level.getBlockState(pos);
		return st.getBlock() instanceof CraneRailBlock && st.getValue(AXIS) == axis;
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
		tooltip.add(Component.translatable("radaraddon.crane_rail.tooltip").withStyle(ChatFormatting.GRAY));
	}
}
