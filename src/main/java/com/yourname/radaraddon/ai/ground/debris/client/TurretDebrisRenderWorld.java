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
    // Static neighbours only. The caller samples external light at the actual wreck position.
    // No section relighting, chunk creation or client-world mutation while staging a snapshot.
    void stage(com.yourname.radaraddon.ai.ground.debris.TurretDebrisCell cell) {
        blockStates.put(cell.pos(),cell.state());
    }
    void stage(net.minecraft.world.level.block.entity.BlockEntity entity) {
        blockEntities.put(entity.getBlockPos(),entity);
    }
    int externalLight;
    @Override public int getBrightness(net.minecraft.world.level.LightLayer layer,BlockPos pos){
        int sample=layer==net.minecraft.world.level.LightLayer.SKY ? (externalLight>>20)&15 : (externalLight>>4)&15;
        return sample;
    }
    @Override public int getRawBrightness(BlockPos pos,int darken){
        return Math.max((externalLight>>4)&15,((externalLight>>20)&15)-darken);
    }
    @Override public boolean supportsFlywheel(){return false;}
}
