package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.menu.AirborneFcrMenu;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class DroneStationBlock extends BaseEntityBlock {

	public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

	public DroneStationBlock() {
		super(BlockBehaviour.Properties.of()
				.strength(3.0f, 8.0f)
				.requiresCorrectToolForDrops());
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

	@Nullable
	@Override
	public BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state) {
		try {
			return new DroneStationBlockEntity(pos, state);
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.error("[DroneStation] newBlockEntity {} {}", pos, t.toString());
			return null;
		}
	}

	@Nullable
	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
			@NotNull Level level, @NotNull BlockState state, @NotNull BlockEntityType<T> type) {
		if (level.isClientSide || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
		return (lvl, p, st, be) -> {
			if (be instanceof DroneStationBlockEntity station) station.serverTick();
		};
	}

	@Override
	public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level,
										  @NotNull BlockPos pos, @NotNull Player player,
										  @NotNull InteractionHand hand, @NotNull BlockHitResult hit) {
		if (level.isClientSide) return InteractionResult.SUCCESS;
		if (!(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
		BlockEntity be = level.getBlockEntity(pos);
		if (!(be instanceof DroneStationBlockEntity station)) return InteractionResult.PASS;
		if (player.isShiftKeyDown()) {
			WingmanOps.claim(sp.serverLevel(), sp, pos);
			return InteractionResult.SUCCESS;
		}
		openGui(sp, pos);
		return InteractionResult.SUCCESS;
	}

	public static void openGui(ServerPlayer sp, BlockPos pos) {
		if (sp == null || pos == null) return;
		if (!(sp.level().getBlockEntity(pos) instanceof DroneStationBlockEntity station)) return;
		NetworkHooks.openScreen(sp, new MenuProvider() {
			@Override
			public Component getDisplayName() {
				return Component.translatable("container.radaraddon.drone_station");
			}

			@Override
			public AbstractContainerMenu createMenu(int id, Inventory inv, Player p) {
				return new DroneStationMenu(id, inv, pos);
			}
		}, buf -> buf.writeBlockPos(pos));
		// openScreen 会先关旧界面（removed → closeStation），登记必须在其后
		station.onOpen(sp);
	}

	@Override
	public void onRemove(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
						 @NotNull BlockState newState, boolean isMoving) {
		if (!state.is(newState.getBlock()) && level instanceof ServerLevel sl) {
			for (LoyalWingmanEntity wm : DroneStationIndex.findAll(sl, pos)) {
				wm.beginCrash("station");
			}
			WingmanPilotIndex.forgetStation(pos);
		}
		super.onRemove(state, level, pos, newState, isMoving);
	}

	public static void openFcr(ServerPlayer sp, BlockPos pos) {
		NetworkHooks.openScreen(sp, new MenuProvider() {
			@Override
			public Component getDisplayName() {
				return Component.translatable("container.radaraddon.airborne_fcr");
			}

			@Override
			public AbstractContainerMenu createMenu(int id, Inventory inv, Player p) {
				return new AirborneFcrMenu(id, pos);
			}
		}, buf -> buf.writeBlockPos(pos));
		// 关站台界面时已 closeStation；火控界面仍算在这座站上
		if (sp.level().getBlockEntity(pos) instanceof DroneStationBlockEntity be
				&& WingmanPilotIndex.localPodOf(sp.getUUID()) == null) {
			WingmanPilotIndex.openStation(sp.getUUID(), pos, be.getBoundWingman());
		}
	}
}
