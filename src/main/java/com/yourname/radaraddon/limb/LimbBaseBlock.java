package com.yourname.radaraddon.limb;

import com.simibubi.create.foundation.block.IBE;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;

/**
 * LIMB-1 limb base (user 11-16: a finger, 3 joints / 4 segments, bends up and down and a little sideways). The limb is
 * built in front of it along {@link #FACING} (placed pointing toward the player - LIMB-14; it was away from them): blocks, a {@link LimbJointBlock},
 * blocks, a joint, ... Right-click with an empty hand assembles it (every joint and what follows it becomes a moving
 * segment) or puts it back (straightened). Redstone (prototype controls, {@link LimbJoints}): top face bends the joints
 * up, back / bottom down; left / right faces turn them that way. Top-level class.
 */
public class LimbBaseBlock extends Block implements IBE<LimbBaseBlockEntity> {
	public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

	public LimbBaseBlock() {
		// LIMB-4 (user 11-18 「这贴图不烂了吗」): its look does not fill the cell (as the hinges') - no occlusion, or the neighbours'
		// faces against it are culled and their insides show through the gaps (black), and its inset faces get no light
		super(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.0F, 10.0F).sound(SoundType.METAL).noOcclusion());
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		// LIMB-14 (user 11-19 「放置方向有问题 很难放置 需要水平旋转180度」): the limb grows toward the player who places it
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	@SuppressWarnings("deprecation")
	public BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	@SuppressWarnings("deprecation")
	public BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	// ---- redstone: a neighbour change only schedules a block tick (as the crane base, RIG-6) ----

	@Override
	@SuppressWarnings("deprecation")
	public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos fromPos, boolean isMoving) {
		super.neighborChanged(state, level, pos, block, fromPos, isMoving);
		scheduleCheck(level, pos);
	}

	@Override
	@SuppressWarnings("deprecation")
	public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
		super.onPlace(state, level, pos, oldState, isMoving);
		scheduleCheck(level, pos);
	}

	private void scheduleCheck(Level level, BlockPos pos) {
		if (!level.isClientSide() && !level.getBlockTicks().willTickThisTick(pos, this)) {
			level.scheduleTick(pos, this, 0);
		}
	}

	@Override
	@SuppressWarnings("deprecation")
	public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		Direction f = state.getValue(FACING);
		int up = in(level, pos, Direction.UP);
		int down = Math.max(in(level, pos, Direction.DOWN), in(level, pos, f.getOpposite()));
		int left = in(level, pos, f.getCounterClockWise()), right = in(level, pos, f.getClockWise());
		withBlockEntityDo(level, pos, be -> be.setRedstone(up, down, left, right));
	}

	/** Redstone strength coming into this block through face {@code side}. */
	static int in(Level level, BlockPos pos, Direction side) {
		return level.getSignal(pos.relative(side), side);
	}

	@Override
	public boolean canConnectRedstone(BlockState state, BlockGetter level, BlockPos pos, @Nullable Direction side) {
		return side != null;
	}

	@Override
	@SuppressWarnings("deprecation")
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		// as the crane base / Create's bearing: no building rights, nothing; sneaking passes (place blocks against it)
		if (!player.mayBuild()) {
			return InteractionResult.FAIL;
		}
		if (player.isShiftKeyDown()) {
			return InteractionResult.PASS;
		}
		// LIMB-4: a Create wrench held on a damaged leg's base repairs it (no materials, TR-4); the game repeats it while held
		if (com.yourname.radaraddon.block.SensorDisplayWrench.isWrench(player.getItemInHand(hand))
				&& level.getBlockEntity(pos) instanceof LimbBaseBlockEntity be && be.damage().core().damaged()) {
			if (!level.isClientSide()) {
				com.yourname.radaraddon.limb.damage.LimbDamageEvents.repairUse(be, player);
			}
			return InteractionResult.sidedSuccess(level.isClientSide());
		}
		if (!player.getItemInHand(hand).isEmpty()) {
			if (hand == InteractionHand.MAIN_HAND && !level.isClientSide() && !(player.getItemInHand(hand).getItem() instanceof BlockItem)) {
				player.displayClientMessage(Component.translatable("message.radaraddon.limb_base.empty_hand"), true);
			}
			return InteractionResult.PASS;
		}
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		if (player instanceof ServerPlayer sp) {
			// assembled / put back in the block entity's own tick (as Create's bearing: assembleNextTick)
			withBlockEntityDo(level, pos, be -> be.requestToggle(sp));
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	@SuppressWarnings("deprecation")
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
		if (!state.is(newState.getBlock())) {
			IBE.onRemove(state, level, pos, newState);
		}
	}

	@Override
	public Class<LimbBaseBlockEntity> getBlockEntityClass() {
		return LimbBaseBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends LimbBaseBlockEntity> getBlockEntityType() {
		return LimbRegistry.BASE_BE.get();
	}
}
