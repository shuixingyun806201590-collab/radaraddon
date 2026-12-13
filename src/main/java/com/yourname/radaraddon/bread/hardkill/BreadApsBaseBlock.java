package com.yourname.radaraddon.bread.hardkill;

import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Containers;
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
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** APS base (aps_basic_green / _sand), shape and properties as bread 2.7.0; only the green one has a block entity there. */
public class BreadApsBaseBlock extends Block implements EntityBlock {
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	private static final VoxelShape SHAPE = Shapes.or(Block.box(0, 0, 0, 16, 10, 16), Block.box(2, 10, 2, 14, 16, 14));
	private final BreadApsColor color;
	private final java.util.function.Supplier<? extends net.minecraft.world.level.block.entity.BlockEntityType<BreadApsBlockEntity>> entityType;

	/** {@code entityType} null: no block entity (aps_basic_sand, as in bread 2.7.0). */
	public BreadApsBaseBlock(BreadApsColor color, java.util.function.Supplier<? extends net.minecraft.world.level.block.entity.BlockEntityType<BreadApsBlockEntity>> entityType) {
		super(BlockBehaviour.Properties.of().sound(SoundType.METAL).strength(1.0F, 10.0F).noOcclusion().dynamicShape().isRedstoneConductor((s, g, p) -> false));
		this.color = color;
		this.entityType = entityType;
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	public BreadApsColor color() {
		return color;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rot) {
		return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
	}

	@Override
	public BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	/** B2A-2 3.4: on a live turret the turret's placeholder cell owns the collision, so the real cell is empty. */
	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return com.yourname.radaraddon.turret.TurretFrames.live(level, pos) ? Shapes.empty() : SHAPE;
	}

	/** Drawn by BreadApsHeadRenderer (turned with the turret when live), like the bread HMG. */
	@Override
	public net.minecraft.world.level.block.RenderShape getRenderShape(BlockState state) {
		return net.minecraft.world.level.block.RenderShape.INVISIBLE;
	}

	@Override
	public VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return Shapes.empty();
	}

	@Override
	public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
		return true;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return entityType == null ? null : new BreadApsBlockEntity(entityType.get(), pos, state);
	}

	/** Plain right click: the status of the launcher on top (power, rounds, on / off). */
	@Override
	public net.minecraft.world.InteractionResult use(BlockState state, Level level, BlockPos pos, net.minecraft.world.entity.player.Player player,
			net.minecraft.world.InteractionHand hand, net.minecraft.world.phys.BlockHitResult hit) {
		if (hand != net.minecraft.world.InteractionHand.MAIN_HAND || !player.getItemInHand(hand).isEmpty() || player.isShiftKeyDown()) {
			return net.minecraft.world.InteractionResult.PASS;
		}
		BlockState top = ContraptionWeapons.state(level, pos.above());
		if (!(top.getBlock() instanceof BreadApsLauncherBlock) || !(ContraptionWeapons.blockEntity(level, pos.above()) instanceof BreadApsBlockEntity be)) {
			return net.minecraft.world.InteractionResult.PASS;
		}
		if (!level.isClientSide()) {
			BreadApsLauncherBlock.status(player, top, be);
		}
		return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide());
	}

	@Override
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
		if (!state.is(newState.getBlock())) {
			if (level.getBlockEntity(pos) instanceof BreadApsBlockEntity be) {
				Containers.dropContents(level, pos, be);
				level.updateNeighbourForOutputSignal(pos, this);
			}
			super.onRemove(state, level, pos, newState, moving);
		}
	}
}
