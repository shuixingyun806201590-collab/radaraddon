package com.yourname.radaraddon.ai.ground.debris.client;

import com.jozufozu.flywheel.core.virtual.VirtualRenderWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** The debris renderer owns every fitting; Flywheel must not assume an independently instantiated contraption exists. */
final class TurretDebrisRenderWorld extends VirtualRenderWorld {
    TurretDebrisRenderWorld(Level level){super(level,-128,256,BlockPos.ZERO);}
    // Copycats calls setChanged while restoring its visual tag. This snapshot has
    // no persistence: Level.blockEntityChanged would ask for a real LevelChunk.
    @Override public void blockEntityChanged(BlockPos pos) {}
    @Override public boolean supportsFlywheel(){return false;}
}
