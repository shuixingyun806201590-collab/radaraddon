package com.yourname.radaraddon.limb;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

/**
 * LIMB-1 joint (knuckle): put between two segments of a limb, its {@link #AXIS} along the limb (placed facing along it).
 * On assembly it starts a new moving segment and is that segment's pivot (its centre); it turns with that segment.
 * A plain block (no block entity): the limb base reads it. Top-level class.
 */
public class LimbJointBlock extends Block {
	/** The limb's direction through this joint (the hinge pin is horizontal, across it). */
	public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
	/** Pin across the limb, two cheeks along it (limb along z; the x version is the same turned). */
	private static final VoxelShape SHAPE_Z = Shapes.or(Block.box(0, 4, 4, 16, 12, 12), Block.box(4, 3, 0, 12, 13, 6),
			Block.box(4, 3, 10, 12, 13, 16));
	private static final VoxelShape SHAPE_X = Shapes.or(Block.box(4, 4, 0, 12, 12, 16), Block.box(0, 3, 4, 6, 13, 12),
			Block.box(10, 3, 4, 16, 13, 12));

	public LimbJointBlock() {
		super(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion());
		registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.Z));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(AXIS);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(AXIS, context.getHorizontalDirection().getAxis());
	}

	@Override
	@SuppressWarnings("deprecation")
	public BlockState rotate(BlockState state, Rotation rotation) {
		if (rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90) {
			return state.setValue(AXIS, state.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X);
		}
		return state;
	}

	@Override
	@SuppressWarnings("deprecation")
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(AXIS) == Direction.Axis.X ? SHAPE_X : SHAPE_Z;
	}

	/** This state is a joint of a limb running along {@code axis}. */
	public static boolean along(BlockState state, Direction.Axis axis) {
		return state.getBlock() instanceof LimbJointBlock && state.getValue(AXIS) == axis;
	}
}
