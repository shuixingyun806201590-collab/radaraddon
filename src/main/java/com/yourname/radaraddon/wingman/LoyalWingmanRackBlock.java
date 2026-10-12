package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class LoyalWingmanRackBlock extends BaseEntityBlock {

	public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

	public LoyalWingmanRackBlock() {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.METAL)
				.strength(3.0f, 8.0f)
				.sound(SoundType.METAL)
				.requiresCorrectToolForDrops()
				// ordinance_rail mesh is not a full cube; without this Embeddium culls
				// down-facing quads against the floor and the underside becomes a sky hole.
				.noOcclusion()
				.isRedstoneConductor((s, g, p) -> false)
				.isSuffocating((s, g, p) -> false)
				.isViewBlocking((s, g, p) -> false));
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Nullable
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	public @NotNull RenderShape getRenderShape(@NotNull BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	public @NotNull VoxelShape getOcclusionShape(@NotNull BlockState state, @NotNull BlockGetter level, @NotNull BlockPos pos) {
		return Shapes.empty();
	}

	@Override
	public @NotNull VoxelShape getVisualShape(@NotNull BlockState state, @NotNull BlockGetter level, @NotNull BlockPos pos, @NotNull CollisionContext context) {
		return Shapes.empty();
	}

	@Nullable
	@Override
	public BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state) {
		try {
			return new LoyalWingmanRackBlockEntity(pos, state);
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.error("[WingmanRack] newBlockEntity {} {}", pos, t.toString());
			return null;
		}
	}

	@Nullable
	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
			@NotNull Level level, @NotNull BlockState state, @NotNull BlockEntityType<T> type) {
		if (level.isClientSide || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
		return (lvl, p, st, be) -> {
			if (be instanceof LoyalWingmanRackBlockEntity rack) rack.serverTick();
		};
	}

	@Override
	public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level,
										  @NotNull BlockPos pos, @NotNull Player player,
										  @NotNull InteractionHand hand, @NotNull BlockHitResult hit) {
		if (level.isClientSide) return InteractionResult.SUCCESS;
		if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel sl)) {
			return InteractionResult.SUCCESS;
		}
		BlockEntity be = level.getBlockEntity(pos);
		if (be instanceof LoyalWingmanRackBlockEntity rack && !rack.tryConsumePulse()) {
			return InteractionResult.SUCCESS;
		}
		String err = LoyalWingmanLaunch.tryLaunch(sl, pos, state.getValue(FACING), sp);
		if (err != null) {
			sp.displayClientMessage(Component.literal(err), true);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void neighborChanged(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
								@NotNull Block block, @NotNull BlockPos fromPos, boolean isMoving) {
		if (level.isClientSide || !(level instanceof ServerLevel sl)) return;
		if (!level.hasNeighborSignal(pos)) return;
		BlockEntity be = level.getBlockEntity(pos);
		if (be instanceof LoyalWingmanRackBlockEntity rack && !rack.tryConsumePulse()) return;
		LoyalWingmanLaunch.tryLaunch(sl, pos, state.getValue(FACING), null);
	}
}
