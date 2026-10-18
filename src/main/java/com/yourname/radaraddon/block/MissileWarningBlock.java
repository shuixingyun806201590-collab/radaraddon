package com.yourname.radaraddon.block;

import com.yourname.radaraddon.block.entity.MissileWarningBlockEntity;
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

public class MissileWarningBlock extends BaseEntityBlock {

    public MissileWarningBlock(Properties properties) {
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

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!level.isClientSide && com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(level)
                && !state.is(next.getBlock())
                && com.yourname.radaraddon.world.ExistingBlockEntities.get(level, pos) instanceof MissileWarningBlockEntity ecs) {
            com.yourname.radaraddon.radar.AntennaIndex.releaseConsole(level, ecs.getBoundAntennaPos(), pos);
            ecs.setPowered(false);
        }
        super.onRemove(state, level, pos, next, moving);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MissileWarningBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (!level.isClientSide) {
            return (lvl, pos, st, be) -> {
                if (be instanceof MissileWarningBlockEntity radar) {
                    MissileWarningBlockEntity.tick(lvl, pos, st, radar);
                }
            };
        }
        return null;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            BlockEntity blockEntity = level.getBlockEntity(pos);
            if (blockEntity instanceof MissileWarningBlockEntity radarEntity) {
                NetworkHooks.openScreen(serverPlayer, radarEntity, pos);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
