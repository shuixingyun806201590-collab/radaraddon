package com.yourname.radaraddon.turret;

import com.simibubi.create.AllItems;
import com.simibubi.create.foundation.block.IBE;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Horizontal turret azimuth ring ({@code 2x2..5x5} hollow multi-block or legacy {@code 1x1}).
 * Activates by empty-hand/wrench right-click, redstone signal, or seat/crew occupancy.
 * Center bore is collision-free so players can climb or drop through the turret ring opening.
 */
public class TurretRingBlock extends Block implements IBE<TurretRingBlockEntity> {

	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

	private final int ringSize;
	private final boolean halfHeight;

	public TurretRingBlock() {
		this(1, false);
	}

	public TurretRingBlock(int ringSize, boolean halfHeight) {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.METAL)
				.strength(4.0F, 12.0F)
				.sound(SoundType.METAL)
				.noOcclusion());
		this.ringSize = Math.max(1, Math.min(5, ringSize));
		this.halfHeight = halfHeight;
		if (this.ringSize > 1) {
			registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
		}
	}

	public int ringSize() {
		return ringSize;
	}

	public boolean halfHeight() {
		return halfHeight;
	}

	public Direction facingOf(BlockState state) {
		return state.hasProperty(FACING) ? state.getValue(FACING) : Direction.NORTH;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		// Block constructs its state definition before the size field is initialized.
		builder.add(FACING);
	}

	/** Resolve either a master {@link TurretRingBlock} or any companion {@link TurretRingPartBlock} to the master BE. */
	@Nullable
	public static TurretRingBlockEntity resolveMaster(@Nullable Level level, @Nullable BlockPos pos) {
		if (level == null || pos == null || !level.isLoaded(pos)) {
			return null;
		}
		var be = level.getBlockEntity(pos);
		if (be instanceof TurretRingBlockEntity ring) {
			return ring;
		}
		if (be instanceof TurretRingPartBlockEntity part) {
			return part.master();
		}
		return null;
	}

	@Nullable
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		if (ringSize <= 1) {
			return defaultBlockState();
		}
		Direction facing = ctx.getHorizontalDirection();
		BlockPos master = ctx.getClickedPos();
		Level level = ctx.getLevel();
		for (BlockPos cell : TurretRingSpec.footprint(master, ringSize, facing)) {
			if (!level.isInWorldBounds(cell)) {
				return null;
			}
			BlockState existing = level.getBlockState(cell);
			if (!existing.canBeReplaced(ctx)) {
				return null;
			}
		}
		return defaultBlockState().setValue(FACING, facing);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		if (level.isClientSide() || ringSize <= 1) {
			return;
		}
		Direction facing = facingOf(state);
		BlockState partState = TurretRegistry.RING_PART.get().defaultBlockState();
		for (BlockPos cell : TurretRingSpec.footprint(pos, ringSize, facing)) {
			if (cell.equals(pos)) {
				continue;
			}
			level.setBlock(cell, partState, 3);
			if (level.getBlockEntity(cell) instanceof TurretRingPartBlockEntity part) {
				part.configure(pos, ringSize, halfHeight, facing);
			}
		}
	}

	@Override
	public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return TurretRingSpec.cellCollisionShape(ringSize, halfHeight, facingOf(state), 0, 0);
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return TurretRingSpec.cellOutlineShape(ringSize, halfHeight, facingOf(state), 0, 0);
	}

	@Override
	@SuppressWarnings("deprecation")
	public BlockState rotate(BlockState state, Rotation rot) {
		return state.hasProperty(FACING) ? state.setValue(FACING, rot.rotate(state.getValue(FACING))) : state;
	}

	@Override
	@SuppressWarnings("deprecation")
	public BlockState mirror(BlockState state, Mirror mirror) {
		return state.hasProperty(FACING) ? state.rotate(mirror.getRotation(state.getValue(FACING))) : state;
	}

	@Override
	@SuppressWarnings("deprecation")
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (!player.mayBuild()) {
			return InteractionResult.FAIL;
		}
		if (player.isShiftKeyDown()) {
			return InteractionResult.PASS;
		}
		ItemStack held = player.getItemInHand(hand);
		boolean wrench = AllItems.WRENCH.isIn(held);
		if (!held.isEmpty() && !wrench) {
			if (hand == InteractionHand.MAIN_HAND && !level.isClientSide() && !(held.getItem() instanceof BlockItem)) {
				player.displayClientMessage(Component.translatable("message.radaraddon.turret_ring.how"), true);
			}
			return InteractionResult.PASS;
		}
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		if (player instanceof ServerPlayer sp) {
			withBlockEntityDo(level, pos, be -> {
				if (!(wrench && be.repairClick(sp))) {
					be.requestToggle(sp);
				}
			});
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	@SuppressWarnings("deprecation")
	public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock, BlockPos neighborPos, boolean movedByPiston) {
		super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
		if (!level.isClientSide()) {
			withBlockEntityDo(level, pos, TurretRingBlockEntity::onRedstoneChanged);
		}
	}

	@Override
	@SuppressWarnings("deprecation")
	public void onProjectileHit(Level level, BlockState state, BlockHitResult hit, net.minecraft.world.entity.projectile.Projectile projectile) {
		if (!level.isClientSide() && projectile instanceof rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile) {
			withBlockEntityDo(level, hit.getBlockPos(), TurretRingBlockEntity::markHit);
		}
		super.onProjectileHit(level, state, hit, projectile);
	}

	@Override
	public void onBlockExploded(BlockState state, Level level, BlockPos pos, net.minecraft.world.level.Explosion explosion) {
		if (!level.isClientSide()) {
			withBlockEntityDo(level, pos, TurretRingBlockEntity::markHit);
		}
		super.onBlockExploded(state, level, pos, explosion);
	}

	@Override
	@SuppressWarnings("deprecation")
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
		if (!state.is(newState.getBlock())) {
			if (!level.isClientSide() && !isMoving && ringSize > 1) {
				List<BlockPos> cells = TurretRingSpec.footprint(pos, ringSize, facingOf(state));
				for (BlockPos cell : cells) {
					if (cell.equals(pos)) {
						continue;
					}
					if (level.isLoaded(cell) && level.getBlockState(cell).is(TurretRegistry.RING_PART.get())) {
						level.removeBlock(cell, true);
					}
				}
			}
			IBE.onRemove(state, level, pos, newState);
		}
	}

	@Override
	public Class<TurretRingBlockEntity> getBlockEntityClass() {
		return TurretRingBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends TurretRingBlockEntity> getBlockEntityType() {
		return TurretRegistry.RING_BE.get();
	}
}
