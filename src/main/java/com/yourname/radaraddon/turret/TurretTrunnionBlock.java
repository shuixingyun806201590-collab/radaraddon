package com.yourname.radaraddon.turret;

import com.simibubi.create.AllItems;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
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
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * PL-023 P2 gun trunnion (user 11-18: "做一个类似于 cbc 的火炮底座的方块，包含适配 cbc 及其附属 mod 的火炮结构，让他能俯仰"):
 * our own low cannon mount. The cannon (CBC's or an add-on's cannon blocks) is built with one of its blocks right on top
 * of the trunnion, its axis along the trunnion's {@link #FACING}; that block is the pitch pivot. In a turret it is a
 * live block ({@link TurretFrames}): the gun is assembled when the turret is activated and turns with it. On its own, a
 * wrench or an empty hand assembles / puts back the gun (a fixed elevating mount). Top-level class.
 */
public class TurretTrunnionBlock extends Block implements IBE<TurretTrunnionBlockEntity> {
	public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
	/** P2b: what of the model lies inside the block - base plate, gearbox, hydraulic unit (8 px); the posts and the cradle are not in it. */
	static final VoxelShape FIXED = Block.box(0.0, 0.0, 0.0, 16.0, 8.0, 16.0);

	public TurretTrunnionBlock() {
		// dynamicShape: the shapes depend on whether a turret carries the block (a state caches them otherwise, TK-022)
		// noOcclusion: the model is no full cube (P2b; a neighbour's face against it must stay, TK-ART-001)
		super(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(4.0F, 12.0F).sound(SoundType.METAL).dynamicShape().noOcclusion());
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(TurretRegistry.CARRIED, false)
				.setValue(TurretRegistry.PAINT, TurretPaint.TAN).setValue(TurretRegistry.SUPPORT, TurretSupport.NONE)
				.setValue(TurretRegistry.SUPPORT_SIDE, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, TurretRegistry.CARRIED, TurretRegistry.PAINT, TurretRegistry.SUPPORT, TurretRegistry.SUPPORT_SIDE);
	}

	@Override
	@SuppressWarnings("deprecation")
	public float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
		return 1.0F;
	}

	@Override
	public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
		return true;
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		Direction facing = context.getHorizontalDirection();
		TurretSupport support = TurretSupport.detect(context.getLevel(), context.getClickedPos(), facing);
		return defaultBlockState().setValue(FACING, facing).setValue(TurretRegistry.SUPPORT, support)
				.setValue(TurretRegistry.SUPPORT_SIDE, support.overSeat(context.getLevel(), context.getClickedPos(), facing));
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

	@Override
	@SuppressWarnings("deprecation")
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return TurretFrames.live(level, pos) ? Shapes.empty() : FIXED;
	}

	@Override
	@SuppressWarnings("deprecation")
	public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return TurretFrames.live(level, pos) ? Shapes.empty() : FIXED;
	}

	@Override
	@SuppressWarnings("deprecation")
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (!player.mayBuild()) {
			return InteractionResult.FAIL;
		}
		if (hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;   // review L10: only the main hand decides (an empty off hand must not toggle)
		}
		// P2b: a dye repaints the fixed carriage (before the wrench / empty-hand toggle)
		TurretPaint paint = TurretPaint.ofDye(player.getItemInHand(hand).getItem());
		if (paint != null && !player.isShiftKeyDown() && state.hasProperty(TurretRegistry.PAINT)) {
			if (state.getValue(TurretRegistry.PAINT) == paint) {
				return InteractionResult.PASS;
			}
			if (level.isClientSide()) {
				return InteractionResult.SUCCESS;
			}
			if (TurretFrames.ringAt(level, pos) != null) {
				// the turning part shows the paint the block had when the turret was activated: no repainting meanwhile
				player.displayClientMessage(Component.translatable("message.radaraddon.turret_trunnion.paint_in_turret"), true);
				return InteractionResult.SUCCESS;
			}
			level.setBlock(pos, state.setValue(TurretRegistry.PAINT, paint), 3);
			if (!player.getAbilities().instabuild) {
				player.getItemInHand(hand).shrink(1);
			}
			level.playSound(null, pos, net.minecraft.sounds.SoundEvents.DYE_USE, net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 1.0F);
			return InteractionResult.SUCCESS;
		}
		if (player.isShiftKeyDown() || !(player.getItemInHand(hand).isEmpty() || AllItems.WRENCH.isIn(player.getItemInHand(hand)))) {
			return InteractionResult.PASS;
		}
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		if (player instanceof ServerPlayer sp) {
			if (TurretFrames.ringAt(level, pos) != null) {
				// in an active turret the gun comes and goes with the turret
				sp.displayClientMessage(Component.translatable("message.radaraddon.turret_trunnion.in_turret"), true);
			} else {
				withBlockEntityDo(level, pos, be -> be.requestToggle(sp));
			}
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
	public Class<TurretTrunnionBlockEntity> getBlockEntityClass() {
		return TurretTrunnionBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends TurretTrunnionBlockEntity> getBlockEntityType() {
		return TurretRegistry.TRUNNION_BE.get();
	}
}
