package com.yourname.radaraddon.block;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.CannonScopeBlockEntity;
import com.yourname.radaraddon.cannon.CannonScopeInteract;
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
 * CREW-P3S S1：单独进镜已关闭（炮镜只给车组乘员座用），右键只提示；绑定照旧。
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

        if (scope.getUser() != null && scope.getUser().equals(player.getUUID())) {
            // a user saved from before CREW-P3S still gets out the old way
            scope.setUser(null);
            RadarAddonNetwork.sendToClient(serverPlayer, new ExitCannonScopePacket());
            return InteractionResult.SUCCESS;
        }

        // CREW-P3S S1 (user 11-18): the T0 optical scope is the crew's only - entering it from the placed block is refused
        // (binding above unchanged; the block is not migrated to a mount attachment, card 3.3)
        CannonScopeInteract.refuseAlone(serverPlayer, level, pos, "placed scope block");
        return InteractionResult.FAIL;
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
