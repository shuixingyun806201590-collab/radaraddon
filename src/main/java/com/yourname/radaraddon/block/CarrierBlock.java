package com.yourname.radaraddon.block;

import com.yourname.radaraddon.block.entity.CarrierBlockEntity;
import com.yourname.radaraddon.menu.CarrierMenu;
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
import net.minecraft.world.inventory.SimpleContainerData;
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

/**
 * 航母指挥方块：FACING = 舰艏。
 * 右键 → 战术俯视；Shift+右键 → 机型/清空。
 */
public class CarrierBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    public CarrierBlock() {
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
        // 玩家面向 = 舰艏方向
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    @Override
    public @NotNull RenderShape getRenderShape(@NotNull BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state) {
        return new CarrierBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            @NotNull Level level, @NotNull BlockState state,
            @NotNull BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return (lvl, pos, st, be) -> {
            if (be instanceof CarrierBlockEntity carrier) {
                carrier.serverTick();
            }
        };
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level,
                                          @NotNull BlockPos pos, @NotNull Player player,
                                          @NotNull InteractionHand hand, @NotNull BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.SUCCESS;
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof CarrierBlockEntity carrier)) return InteractionResult.PASS;

        // Shift+右键：详细配置 GUI
        if (player.isShiftKeyDown()) {
            NetworkHooks.openScreen(serverPlayer, new MenuProvider() {
                @Override
                public Component getDisplayName() {
                    return Component.translatable("container.radaraddon.carrier");
                }

                @Override
                public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player p) {
                    SimpleContainerData data = new SimpleContainerData(CarrierMenu.DATA_SIZE);
                    carrier.writeMenuData(data);
                    return new CarrierMenu(containerId, inventory, pos, data);
                }
            }, buf -> buf.writeBlockPos(pos));
            return InteractionResult.SUCCESS;
        }

        // 普通右键：战术俯视（始终下发 Enter，修复客户端/服务端不同步后“点了没反应”）
        try {
            // 主动再进时清掉退出冷却，避免卡在只刷状态
            serverPlayer.getPersistentData().remove("carrier_rts_exit_until");

            ServerLevel sl = (ServerLevel) level;
            var session = com.yourname.radaraddon.carrier.CarrierSessionManager.getIfPresent(sl, pos);
            if (carrier.boundDeckPos == null
                    || !sl.getBlockState(carrier.boundDeckPos).is(com.yourname.radaraddon.RadarAddonMod.CARRIER_DECK.get())) {
                carrier.refreshDeckBinding(sl);
            }

            if (com.yourname.radaraddon.carrier.CarrierRtsSupport.isAlreadyInRts(serverPlayer)) {
                long bound = serverPlayer.getPersistentData().getLong("carrier_rts_block");
                if (bound != pos.asLong()) {
                    com.yourname.radaraddon.carrier.CarrierRtsSupport.endSession(serverPlayer);
                }
                // 同台：仍走完整 Enter，让客户端能从“服务端以为在俯视、客户端已退出”中恢复
            }

            BlockPos camPos = carrier.boundDeckPos != null ? carrier.boundDeckPos : pos;
            var world = com.yourname.radaraddon.vs2.VsShipCache.getBlockWorldPos(sl, camPos);
            if (!com.yourname.radaraddon.carrier.CarrierRtsSupport.isFinitePos(world.x, world.y, world.z)
                    || Math.abs(world.x) > 1.0e5 || Math.abs(world.z) > 1.0e5) {
                world = serverPlayer.position();
            }
            com.yourname.radaraddon.carrier.CarrierRtsSupport.beginSession(serverPlayer, sl, pos);
            com.yourname.radaraddon.network.RadarAddonNetwork.sendToClient(serverPlayer,
                    new com.yourname.radaraddon.network.EnterCarrierTacticalPacket(
                            pos, world.x, world.y, world.z, player.getYRot(),
                            carrier.bombStock, carrier.waveSize, carrier.strikeSource));
            com.yourname.radaraddon.network.RadarAddonNetwork.sendToClient(serverPlayer,
                    com.yourname.radaraddon.network.CarrierTacticalStatusPacket.from(carrier, session));
            String deckNote = carrier.boundDeckPos != null
                    ? " · 甲板已绑定"
                    : " · §e未找到飞行甲板";
            serverPlayer.displayClientMessage(Component.literal(
                    "§a航母战术俯视 · ESC退出 · Shift+右键切换机型/清空" + deckNote), true);
        } catch (Throwable t) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.error(
                    "[Carrier] enter tactical failed at {}", pos, t);
            serverPlayer.displayClientMessage(Component.literal(
                    "§c航母俯视进入失败 · 见日志"), true);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void onRemove(@NotNull BlockState state, @NotNull Level level,
                         @NotNull BlockPos pos, @NotNull BlockState newState, boolean isMoving) {
        if (!state.is(newState.getBlock()) && !level.isClientSide && level instanceof ServerLevel serverLevel) {
            com.yourname.radaraddon.carrier.CarrierSessionManager
                    .removeBlock(serverLevel, pos, serverLevel.getServer());
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }
}
