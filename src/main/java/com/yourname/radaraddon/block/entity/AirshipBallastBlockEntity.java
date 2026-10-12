package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ship.AirshipForceBus;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** 红石 0=轻（~0），15=重（约 15000N 下压力）。 */
public class AirshipBallastBlockEntity extends BlockEntity {

    private static final double MAX_DOWN = 15_000.0;

    public AirshipBallastBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.AIRSHIP_BALLAST_ENTITY.get(), pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, AirshipBallastBlockEntity be) {
        if (level.isClientSide) return;
        Object ship = VsPhysics.shipAt(level, pos);
        if (ship == null) return;
        long shipId = VS2ReflectionHelper.getShipId(ship);
        if (shipId <= 0L) return;
        int sig = level.getBestNeighborSignal(pos);
        double down = MAX_DOWN * (sig / 15.0);
        if (down > 1.0) {
            AirshipForceBus.contributeBallast(shipId, ship, down);
        }
    }
}
