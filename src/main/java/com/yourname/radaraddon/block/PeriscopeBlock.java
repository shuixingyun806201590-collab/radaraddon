package com.yourname.radaraddon.block;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.PeriscopeBlockEntity;
import com.yourname.radaraddon.network.EnterPeriscopePacket;
import com.yourname.radaraddon.network.ExitPeriscopePacket;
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
 * 潜望镜方块 v2：右键占用，客户端独立镜头取景（不传送玩家）。
 */
public class PeriscopeBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.FACING;

    public PeriscopeBlock(Properties properties) {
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
        // FACING = 默认视线方向（水平）
        // 贴墙：与点击面相反 = 你面对的方向；贴地/顶：用玩家水平朝向
        Direction clicked = context.getClickedFace();
        Direction look = clicked.getAxis().isVertical()
                ? context.getHorizontalDirection()
                : clicked.getOpposite();
        return this.defaultBlockState().setValue(FACING, look);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PeriscopeBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return createTickerHelper(type, RadarAddonMod.PERISCOPE_ENTITY.get(), PeriscopeBlockEntity::serverTick);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                  InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.sidedSuccess(true);
        if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.PASS;

        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof PeriscopeBlockEntity periscope)) return InteractionResult.PASS;

        if (periscope.getUser() != null) {
            if (periscope.getUser().equals(player.getUUID())) {
                periscope.setUser(null);
                RadarAddonNetwork.sendToClient(serverPlayer, new ExitPeriscopePacket());
                return InteractionResult.SUCCESS;
            }
            player.displayClientMessage(Component.literal("§c潜望镜正在被其他玩家使用"), true);
            return InteractionResult.FAIL;
        }

        if (!periscope.setUser(player.getUUID())) {
            return InteractionResult.FAIL;
        }

        // 视角由客户端按方块 FACING + 船变换计算；包内坐标仅兼容旧字段
        Direction facing = state.getValue(FACING);
        RadarAddonNetwork.sendToClient(serverPlayer,
                new EnterPeriscopePacket(
                        pos,
                        pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                        facing.getStepX(), facing.getStepY(), facing.getStepZ(),
                        periscope.getZoomLevel()));

        return InteractionResult.SUCCESS;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        if (!level.isClientSide && !state.is(newState.getBlock())) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof PeriscopeBlockEntity periscope) {
                periscope.onBlockRemoved();
            }
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }
}
