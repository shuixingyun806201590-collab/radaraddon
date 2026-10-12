package com.yourname.radaraddon.block;

import com.yourname.radaraddon.block.entity.AirStrikeControllerBlockEntity;
import com.yourname.radaraddon.menu.AirStrikeControllerMenu;
import com.yourname.radaraddon.network.EnterRtsModePacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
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
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * RTS空袭指挥控制器——右键打开指挥GUI / Shift+右键进入RTS视角
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/block/AirStrikeControllerBlock.java
 */
public class AirStrikeControllerBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    public AirStrikeControllerBlock() {
        super(BlockBehaviour.Properties.of()
                .strength(2.0f, 6.0f)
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
        return new AirStrikeControllerBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            @NotNull Level level, @NotNull BlockState state,
            @NotNull BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return (lvl, pos, st, be) -> {
            if (be instanceof AirStrikeControllerBlockEntity controller) {
                controller.tick();
            }
        };
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level,
                                          @NotNull BlockPos pos, @NotNull Player player,
                                          @NotNull InteractionHand hand, @NotNull BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.SUCCESS;

        // Shift+右键 → 进入RTS视角模式
        if (player.isShiftKeyDown()) {
            Vec3 playerPos = player.position();
            // 发送进入RTS模式包，摄像机在玩家上方400格
            RadarAddonNetwork.sendToClient(serverPlayer,
                    new EnterRtsModePacket(playerPos.x, playerPos.y + 400, playerPos.z, player.getYRot())
            );
            player.displayClientMessage(Component.literal("§a进入RTS空袭指挥视角"), true);
            return InteractionResult.SUCCESS;
        }

        // 普通右键 → 打开GUI
        NetworkHooks.openScreen(serverPlayer, new MenuProvider() {
            @Override
            public Component getDisplayName() {
                return Component.translatable("container.radaraddon.air_strike_controller");
            }

            @Override
            public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
                BlockEntity be = level.getBlockEntity(pos);
                // 从BlockEntity获取中队数量，通过ContainerData同步到客户端
                int squadronCount = 0;
                int availableSlots = 6;
                if (be instanceof AirStrikeControllerBlockEntity controller) {
                    squadronCount = controller.getSquadronCount((ServerLevel) level);
                    availableSlots = 6 - squadronCount;
                }
                SimpleContainerData data = new SimpleContainerData(2);
                data.set(0, squadronCount);
                data.set(1, Math.max(0, availableSlots));
                return new AirStrikeControllerMenu(containerId, inventory, pos, data);
            }
        }, buf -> buf.writeBlockPos(pos));

        return InteractionResult.SUCCESS;
    }

    @Override
    public void onRemove(@NotNull BlockState state, @NotNull Level level,
                         @NotNull BlockPos pos, @NotNull BlockState newState, boolean isMoving) {
        if (!state.is(newState.getBlock())) {
            super.onRemove(state, level, pos, newState, isMoving);
        }
    }
}
