package com.yourname.radaraddon.limb;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * LIMB-10 (user 11-18 「做一个1x1大小的四刃机械爪 可以安装到顶端机械臂上」): the four-blade claw. Put it as the last cell of a
 * limb (the cell the assembler takes as the tip, LimbLeg#footCell): the limb assembles as a tentacle (LimbBaseBlockEntity#tentacle
 * - not a leg) and the claw moves with its last segment. In the world it is a plain block drawn closed, pointing
 * {@link #FACING}; inside an assembled limb its model draws nothing and LimbClawRender draws the hub and the four blades
 * per how far the claw is open. A plain block (no block entity). Top-level class.
 */
public class LimbClawBlock extends DirectionalBlock {
	private static final VoxelShape[] SHAPES = new VoxelShape[6];

	static {
		// the hub and the closed blades: a 12 x 12 core, longer along the facing
		SHAPES[Direction.DOWN.get3DDataValue()] = Block.box(2, 0, 2, 14, 14, 14);
		SHAPES[Direction.UP.get3DDataValue()] = Block.box(2, 2, 2, 14, 16, 14);
		SHAPES[Direction.NORTH.get3DDataValue()] = Block.box(2, 2, 0, 14, 14, 14);
		SHAPES[Direction.SOUTH.get3DDataValue()] = Block.box(2, 2, 2, 14, 14, 16);
		SHAPES[Direction.WEST.get3DDataValue()] = Block.box(0, 2, 2, 14, 14, 14);
		SHAPES[Direction.EAST.get3DDataValue()] = Block.box(2, 2, 2, 16, 14, 14);
	}

	public LimbClawBlock() {
		super(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.0F, 6.0F).sound(SoundType.NETHERITE_BLOCK).noOcclusion());
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
		b.add(FACING);
	}

	/** Points where the player looks (the way the limb runs when put on its end). */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		// LIMB-14 (user 11-19 「需要水平旋转180度」): the jaws face the player who places it (out from the limb they cap)
		return defaultBlockState().setValue(FACING, ctx.getNearestLookingDirection().getOpposite());
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return SHAPES[state.getValue(FACING).get3DDataValue()];
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rot) {
		return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
	}

	@Override
	public BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	/** {@code state} is a claw. */
	public static boolean is(BlockState state) {
		return state != null && state.getBlock() instanceof LimbClawBlock;
	}
}
