package com.yourname.radaraddon.block;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.CannonScopeBlockEntity;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.network.EnterCannonScopePacket;
import com.yourname.radaraddon.network.ExitCannonScopePacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * T0 光学炮镜：潜行右键绑最近炮架；右键进镜锁炮轴。
 */
public class CannonScopeBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    public CannonScopeBlock(Properties properties) {
        super(properties);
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
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CannonScopeBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return createTickerHelper(type, RadarAddonMod.CANNON_SCOPE_ENTITY.get(), CannonScopeBlockEntity::serverTick);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                  InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.sidedSuccess(true);
        if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.PASS;
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof CannonScopeBlockEntity scope)) return InteractionResult.PASS;

        if (player.isShiftKeyDown()) {
            if (scope.tryAutoBind()) {
                player.displayClientMessage(scope.mountStatus(), true);
            } else {
                player.displayClientMessage(Component.literal("§c附近没有 CBC 炮架（同船 "
                        + CannonScopeBlockEntity.BIND_RADIUS + " 格内）"), true);
            }
            return InteractionResult.SUCCESS;
        }

        if (scope.getUser() != null) {
            if (scope.getUser().equals(player.getUUID())) {
                scope.setUser(null);
                RadarAddonNetwork.sendToClient(serverPlayer, new ExitCannonScopePacket());
                return InteractionResult.SUCCESS;
            }
            player.displayClientMessage(Component.literal("§c炮镜正在被其他玩家使用"), true);
            return InteractionResult.FAIL;
        }

        if (scope.getMountPos() == null && !scope.tryAutoBind()) {
            player.displayClientMessage(Component.literal("§c未找到炮架，请靠近炮架后潜行右键绑定"), true);
            return InteractionResult.FAIL;
        }

        BlockPos mount = scope.getMountPos();
        BlockEntity mountBe = mount == null ? null : level.getBlockEntity(mount);
        if (!CannonScopeAim.isMount(mountBe)) {
            scope.setMountPos(null);
            player.displayClientMessage(Component.literal("§c绑定的炮架已消失，请重新绑定"), true);
            return InteractionResult.FAIL;
        }
        if (!CannonScopeAim.isAssembled(mountBe)) {
            player.displayClientMessage(Component.literal("§e炮架未组装，仍可进镜但朝向可能不准"), true);
        }

        if (!scope.setUser(player.getUUID())) return InteractionResult.FAIL;

        RadarAddonNetwork.sendToClient(serverPlayer,
                EnterCannonScopePacket.fromLegacyFov(pos, mount, scope.getZoomLevel()));
        player.displayClientMessage(scope.mountStatus(), true);
        return InteractionResult.SUCCESS;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        if (!level.isClientSide && !state.is(newState.getBlock())) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof CannonScopeBlockEntity scope) {
                scope.onBlockRemoved();
            }
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }
}
