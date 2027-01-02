package com.yourname.radaraddon.turret;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Inner rotating turret ring ({@code 2x2..5x5}) mounted underneath a prefabricated glued turret.
 * Hollow center bore allows players to climb/drop through; docks automatically onto any matching-size
 * outer {@link TurretRingBlock} on the vehicle hull when right-clicked nearby or directly above.
 */
public class TurretRotorBlock extends Block implements EntityBlock {

	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

	private final int ringSize;

	public TurretRotorBlock(int ringSize) {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.METAL)
				.strength(4.0F, 12.0F)
				.sound(SoundType.METAL)
				.noOcclusion()
				.pushReaction(PushReaction.BLOCK));
		this.ringSize = ringSize;
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	public int ringSize() {
		return ringSize;
	}

	public Direction facingOf(BlockState state) {
		return state.hasProperty(FACING) ? state.getValue(FACING) : Direction.NORTH;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	@SuppressWarnings("deprecation")
	public BlockState rotate(BlockState state, Rotation rot) {
		return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
	}

	@Override
	@SuppressWarnings("deprecation")
	public BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Nullable
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		Direction facing = ctx.getHorizontalDirection();
		Level level = ctx.getLevel();
		BlockPos master = ctx.getClickedPos();
		for (BlockPos cell : TurretRingSpec.footprint(master, ringSize, facing)) {
			if (cell.equals(master)) {
				continue;
			}
			if (!level.isInWorldBounds(cell) || !level.getBlockState(cell).canBeReplaced(ctx)) {
				return null;
			}
		}
		return defaultBlockState().setValue(FACING, facing);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		if (!level.isClientSide()) {
			spawnCompanions(level, pos, state);
		}
	}

	public void spawnCompanions(Level level, BlockPos master, BlockState state) {
		Direction facing = facingOf(state);
		BlockState partState = TurretRegistry.RING_PART.get().defaultBlockState();
		for (BlockPos cell : TurretRingSpec.footprint(master, ringSize, facing)) {
			if (cell.equals(master)) {
				continue;
			}
			if (level.getBlockState(cell).isAir() || level.getBlockState(cell).canBeReplaced()) {
				level.setBlock(cell, partState, 3);
				if (level.getBlockEntity(cell) instanceof TurretRingPartBlockEntity part) {
					part.bindRotor(master, ringSize, facing);
				}
			}
		}
	}

	public static void clearCompanions(Level level, BlockPos master, int size, Direction facing) {
		for (BlockPos cell : TurretRingSpec.footprint(master, size, facing)) {
			if (cell.equals(master)) {
				continue;
			}
			if (level.getBlockState(cell).getBlock() instanceof TurretRingPartBlock
					&& level.getBlockEntity(cell) instanceof TurretRingPartBlockEntity part
					&& master.equals(part.masterPos())) {
				level.removeBlock(cell, true);
			}
		}
	}

	/** Resolve either a rotor master or any companion cell to the rotor master {@link BlockPos}. */
	@Nullable
	public static BlockPos resolveMaster(Level level, BlockPos pos) {
		BlockState st = level.getBlockState(pos);
		if (st.getBlock() instanceof TurretRotorBlock) {
			return pos;
		}
		if (st.getBlock() instanceof TurretRingPartBlock
				&& level.getBlockEntity(pos) instanceof TurretRingPartBlockEntity part
				&& part.isRotorPart()) {
			BlockPos master = part.masterPos();
			if (level.getBlockState(master).getBlock() instanceof TurretRotorBlock) {
				return master;
			}
		}
		return null;
	}

	@Override
	public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return TurretRingSpec.cellRotorCollisionShape(ringSize, facingOf(state), 0, 0);
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return TurretRingSpec.cellRotorOutlineShape(ringSize, facingOf(state), 0, 0);
	}

	@Override
	@SuppressWarnings("deprecation")
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (hand == InteractionHand.MAIN_HAND && player.getItemInHand(hand).isEmpty()) {
			if (!level.isClientSide()) {
				BlockPos below = pos.below();
				if (level.getBlockEntity(below) instanceof TurretRingBlockEntity ring) {
					if (player instanceof net.minecraft.server.level.ServerPlayer sp) ring.requestToggle(sp);
					return InteractionResult.CONSUME;
				}
				if (level instanceof net.minecraft.server.level.ServerLevel sl) {
					var lifted = TurretSoftLift.liftFromWorld(sl, pos, ringSize, facingOf(state), null, 0.0, List.of());
					if (lifted != null) {
						player.displayClientMessage(Component.literal("已将 " + ringSize + "×" + ringSize
								+ " 预制炮塔转为软物理吊装状态（可用物理枪或吊钩起吊，靠近座圈 2m 自动吸附；右键内环可方块化）"), true);
						return InteractionResult.CONSUME;
					}
				}
				player.displayClientMessage(Component.translatable("message.radaraddon.turret_rotor.tip", ringSize, ringSize), true);
			}
			return InteractionResult.sidedSuccess(level.isClientSide());
		}
		return InteractionResult.PASS;
	}

	@Override
	@SuppressWarnings("deprecation")
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
		if (!state.is(newState.getBlock()) && !level.isClientSide()) {
			clearCompanions(level, pos, ringSize, facingOf(state));
		}
		super.onRemove(state, level, pos, newState, isMoving);
	}

	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new TurretRotorBlockEntity(pos, state);
	}
}
