package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ship.AirshipForceBus;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** 气囊基载升力（约抵消 8000kg × g 的一部分）。 */
public class AirshipGasbagBlockEntity extends BlockEntity {

    private static final double LIFT = 40_000.0;

    public AirshipGasbagBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.AIRSHIP_GASBAG_ENTITY.get(), pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, AirshipGasbagBlockEntity be) {
        if (level.isClientSide) return;
        Object ship = VsPhysics.shipAt(level, pos);
        if (ship == null) return;
        long shipId = VS2ReflectionHelper.getShipId(ship);
        if (shipId <= 0L) return;
        AirshipForceBus.contributeGasbag(shipId, ship, LIFT);
    }
}
