package com.yourname.radaraddon.para;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** PA-3 (card 3.8): one paratrooper climbing a wall - direction, the wall top, the ticked-tick budget. Top-level (tick data). */
final class ParaClimbState {
    final ResourceKey<Level> dim;
    final double dirX, dirZ;
    final int topY;
    final long timeout;
    long ticked;

    ParaClimbState(ResourceKey<Level> dim, double dirX, double dirZ, int topY, long timeout) {
        this.dim = dim;
        this.dirX = dirX;
        this.dirZ = dirZ;
        this.topY = topY;
        this.timeout = timeout;
    }
}
