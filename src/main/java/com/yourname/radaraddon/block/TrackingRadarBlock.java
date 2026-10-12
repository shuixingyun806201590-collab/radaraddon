package com.yourname.radaraddon.block;

import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

public class TrackingRadarBlock extends BaseEntityBlock {

    public TrackingRadarBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(SensorFacing.north(this.stateDefinition));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        SensorFacing.add(builder);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return SensorFacing.placed(this.defaultBlockState(), ctx);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rot) {
        return SensorFacing.rotate(state, rot);
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return SensorFacing.mirror(state, mirror);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TrackingRadarBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide
                ? (lvl, pos, st, be) -> {
                    if (be instanceof TrackingRadarBlockEntity entity) entity.clientTick();
                }
                : (lvl, pos, st, be) -> {
                    if (be instanceof TrackingRadarBlockEntity entity) {
                        TrackingRadarBlockEntity.tick(lvl, pos, st, entity);
                    }
                };
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    // ← 新增：右键打开 GUI
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof TrackingRadarBlockEntity entity) {
                NetworkHooks.openScreen(serverPlayer, entity, pos);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}