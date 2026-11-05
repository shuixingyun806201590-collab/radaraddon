package com.yourname.radaraddon.munitions.kg;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Single pylon with a KG bomb: LaserPodRackScan kind 23 (the bread general bomb), redstone or any rack fire drops it. */
public class KgLoadedRackBlock extends KgRackBlock {
    public final KgBombType type;

    public KgLoadedRackBlock(KgBombType type) {
        this.type = type;
    }

    @Override
    public boolean canConnectRedstone(BlockState state, BlockGetter world, BlockPos pos, Direction side) { return true; }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos from, boolean moving) {
        super.neighborChanged(state, level, pos, neighbor, from, moving);
        if (!level.isClientSide() && level.getBestNeighborSignal(pos) > 0) {
            try {
                KgDrop.fire(level, pos);
            } catch (Throwable t) {
                com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[radaraddon] kg bomb rack fire failed at {}", pos, t);
            }
        }
    }
}
