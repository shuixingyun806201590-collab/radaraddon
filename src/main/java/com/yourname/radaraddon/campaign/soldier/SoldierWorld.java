package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/**
 * PL-016 S8: SoldierGround over a live server level - loaded chunks only (an unloaded cell is neither solid nor standable; no
 * chunk is ever loaded for a soldier). Top-level (project rule); server thread.
 */
public final class SoldierWorld implements SoldierGround {
    private final ServerLevel level;
    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();

    public SoldierWorld(ServerLevel level) {
        this.level = level;
    }

    /** SOLDIER-4B3: the cell's chunk is loaded (SoldierGround.loaded). */
    @Override
    public boolean loaded(int x, int z) {
        return level.getChunkSource().getChunkNow(x >> 4, z >> 4) != null;
    }

    @Override
    public boolean solid(int x, int y, int z) {
        if (!loaded(x, z)) return false;
        at.set(x, y, z);
        BlockState s = level.getBlockState(at);
        return !s.isAir() && s.isCollisionShapeFullBlock(level, at) || !s.isAir() && s.isFaceSturdy(level, at, Direction.UP) && s.isSolidRender(level, at);
    }

    @Override
    public boolean lowCover(int x,int y,int z){
        return solid(x,y,z) || loaded(x,z) && FieldWorks.bag(level.getBlockState(at.set(x,y,z)));
    }

    @Override
    public boolean standable(int x, int y, int z) {
        if (!loaded(x, z)) return false;
        at.set(x, y - 1, z);
        BlockState floor = level.getBlockState(at);
        if (!floor.getFluidState().isEmpty() || !floor.isFaceSturdy(level, at, Direction.UP)) return false;
        for (int dy = 0; dy <= 1; dy++) {
            at.set(x, y + dy, z);
            BlockState s = level.getBlockState(at);
            if (!s.getFluidState().isEmpty()) return false;
            // SOLDIER-2: a wooden door is a way through (the soldier opens it, SoldierBrainGoal.openDoor)
            if (s.getBlock() instanceof net.minecraft.world.level.block.DoorBlock && net.minecraft.world.level.block.DoorBlock.isWoodenDoor(s)) continue;
            if (!s.getCollisionShape(level, at).isEmpty()) return false;
        }
        return true;
    }

    /** SOLDIER-2: sky above the cell - the loaded column's motion-blocking top is at or below it (no roof). */
    @Override
    public boolean open(int x, int y, int z) {
        var c = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (c == null) return false;
        return c.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15) + 1 <= y;
    }
}
