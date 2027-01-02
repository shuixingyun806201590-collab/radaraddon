package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Resolves the VS ship carrying a tank block, including live turret cells swung outside the hull bounds. */
public final class TankFeed {
    private TankFeed() {}

    static Object carrier(Level level, BlockPos pos) {
        if (!VsPhysics.isLiveLevel(level)) return null;
        Object ship = VsPhysics.shipAt(level, pos);
        if (ship != null) return ship;
        TurretRingBlockEntity ring = TurretFrames.ringAt(level, pos);
        return ring == null ? null : VsPhysics.shipAt(level, ring.getBlockPos());
    }
}
