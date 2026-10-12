package com.yourname.radaraddon.block;

import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.AirshipDriveCouplerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Create 动能接入：吃应力、报转速给飞艇中央总线。
 * 轴对接同 Create 轴：沿 {@code AXIS} 两端可接轴。
 */
public class AirshipDriveCouplerBlock extends RotatedPillarKineticBlock
        implements IBE<AirshipDriveCouplerBlockEntity> {

    public AirshipDriveCouplerBlock(Properties properties) {
        super(properties);
    }

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return face.getAxis() == state.getValue(AXIS);
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(AXIS);
    }

    @Override
    public Class<AirshipDriveCouplerBlockEntity> getBlockEntityClass() {
        return AirshipDriveCouplerBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends AirshipDriveCouplerBlockEntity> getBlockEntityType() {
        return RadarAddonMod.AIRSHIP_DRIVE_COUPLER_ENTITY.get();
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AirshipDriveCouplerBlockEntity(pos, state);
    }

    @Nullable
    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        if (type != RadarAddonMod.AIRSHIP_DRIVE_COUPLER_ENTITY.get()) return null;
        return (BlockEntityTicker<T>) (BlockEntityTicker<AirshipDriveCouplerBlockEntity>)
                (lvl, pos, st, be) -> be.tick();
    }
}
