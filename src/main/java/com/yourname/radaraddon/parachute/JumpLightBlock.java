package com.yourname.radaraddon.parachute;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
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
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.List;

/**
 * PC-6: the jump light by the door (the training film's "CAUTION JUMP" box; FM 31-30: red - stand by, green - go). Hung
 * on a wall, its lamps facing {@link #FACING}; no redstone: red; a redstone signal: green ({@link #GO}). Hooked jumpers
 * near it are told "red - ready" / "green - go" (StaticLineHooks). Glows a little either way. Top-level class.
 */
public class JumpLightBlock extends Block {

	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	public static final BooleanProperty GO = BooleanProperty.create("go");
	/** v2: the bracket, the box and the lamps' visors (user 11-14 "灯的模型需要改"). */
	private static final VoxelShape SOUTH = box(4, 0.5, 0, 12, 15.5, 6), NORTH = box(4, 0.5, 10, 12, 15.5, 16),
			EAST = box(0, 0.5, 4, 6, 15.5, 12), WEST = box(10, 0.5, 4, 16, 15.5, 12);

	public JumpLightBlock() {
		super(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(1.5F, 6.0F).sound(SoundType.METAL).noOcclusion()
				.lightLevel(s -> 6));
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(GO, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
		b.add(FACING, GO);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		Direction face = ctx.getClickedFace();
		Direction facing = face.getAxis().isHorizontal() ? face : ctx.getHorizontalDirection().getOpposite();
		return defaultBlockState().setValue(FACING, facing).setValue(GO, ctx.getLevel().hasNeighborSignal(ctx.getClickedPos()));
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return switch (state.getValue(FACING)) {
			case NORTH -> NORTH;
			case EAST -> EAST;
			case WEST -> WEST;
			default -> SOUTH;
		};
	}

	@Override
	public void neighborChanged(BlockState state, Level level, BlockPos pos, Block from, BlockPos fromPos, boolean moving) {
		if (level.isClientSide() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		boolean on = level.hasNeighborSignal(pos) || JumpLightAuto.on(level, pos);
		if (on != state.getValue(GO)) {
			level.setBlock(pos, state.setValue(GO, on), Block.UPDATE_CLIENTS);
		}
	}

	/**
	 * PC-7 (PL-021 R13): show green while redstone or a drop run's own switch (JumpLightAuto) says so - the same rule as
	 * {@link #neighborChanged}, for when the run's switch changes. Server, live level, a loaded light only.
	 */
	public static void refresh(Level level, BlockPos pos) {
		if (level.isClientSide() || !VS2ReflectionHelper.isLiveMinecraftLevel(level) || !level.isLoaded(pos)) {
			return;
		}
		for (Direction d : Direction.values()) {
			if (!level.isLoaded(pos.relative(d))) {
				return;                                  // its redstone not readable without loading a neighbour (Fable code r2 R3)
			}
		}
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof JumpLightBlock)) {
			return;
		}
		boolean on = level.hasNeighborSignal(pos) || JumpLightAuto.on(level, pos);
		if (on != state.getValue(GO)) {
			level.setBlock(pos, state.setValue(GO, on), Block.UPDATE_CLIENTS);
		}
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rot) {
		return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
	}

	@Override
	public BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tip, TooltipFlag flag) {
		tip.add(Component.translatable("block.radaraddon.jump_light.tip1").withStyle(ChatFormatting.GRAY));
	}
}
