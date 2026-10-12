package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ship.HoverYawPresence;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** 把所在 VS 船登记为允许 TAOV 舵零航速转向。 */
public class HoverYawBlockEntity extends BlockEntity {

    private long boundShipId;

    public HoverYawBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.HOVER_YAW_ENTITY.get(), pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, HoverYawBlockEntity be) {
        if (level.isClientSide) return;
        Object ship = VsPhysics.shipAt(level, pos);
        long id = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
        if (id <= 0L) id = 0L;
        if (id == be.boundShipId) return;
        be.rebind(id);
    }

    private void rebind(long id) {
        HoverYawPresence.unbind(boundShipId);
        boundShipId = id;
        HoverYawPresence.bind(boundShipId);
    }

    @Override
    public void setRemoved() {
        HoverYawPresence.unbind(boundShipId);
        boundShipId = 0L;
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        HoverYawPresence.unbind(boundShipId);
        boundShipId = 0L;
        super.onChunkUnloaded();
    }
}
