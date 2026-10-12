package com.yourname.radaraddon.block;

import com.yourname.radaraddon.block.entity.CoordinateDesignatorBlockEntity;
import com.yourname.radaraddon.network.EnterDesignatorRtsPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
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
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

public class CoordinateDesignatorBlock extends BaseEntityBlock {
    public CoordinateDesignatorBlock(Properties props) {
        super(props);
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
    public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CoordinateDesignatorBlockEntity(pos, state);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            // Shift+右键 → 打开 GPS 世界图（不再进 3D RTS 相机）
            if (player.isShiftKeyDown()) {
                Vec3 playerPos = player.position();
                BlockEntity be = level.getBlockEntity(pos);
                boolean hasLock = false;
                double lx = 0, ly = 0, lz = 0;
                if (be instanceof CoordinateDesignatorBlockEntity des) {
                    Vec3 lock = des.getDesignatedPos();
                    hasLock = lock != null && lock.lengthSqr() > 0
                            && (des.getDesignatedShipId() != 0 || des.isManualTarget());
                    if (hasLock) {
                        lx = lock.x;
                        ly = lock.y;
                        lz = lock.z;
                    }
                }
                RadarAddonNetwork.sendToClient(serverPlayer,
                        new EnterDesignatorRtsPacket(pos, playerPos.x, playerPos.y, playerPos.z, player.getYRot(),
                                hasLock, lx, ly, lz)
                );
                player.displayClientMessage(Component.literal("§a打开坐标指示器 GPS 地图"), true);
                return InteractionResult.SUCCESS;
            }

            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof CoordinateDesignatorBlockEntity designator) {
                NetworkHooks.openScreen(serverPlayer, designator, pos);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (lvl, pos, st, be) -> {
            if (be instanceof CoordinateDesignatorBlockEntity entity) {
                CoordinateDesignatorBlockEntity.tick(lvl, pos, st, entity);
            }
        };
    }

    @Override
    public MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof MenuProvider mp ? mp : null;
    }
}