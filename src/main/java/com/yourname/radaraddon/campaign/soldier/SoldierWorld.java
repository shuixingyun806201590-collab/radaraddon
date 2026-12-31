package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.DoorBlock;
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
        var chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) return false;
        BlockState feet = chunk.getBlockState(at.set(x, y, z));
        if (!feet.getFluidState().isEmpty()) return false;
        var shape = feet.getCollisionShape(level, at);
        double top = 0;
        if (!shape.isEmpty() && !DoorBlock.isWoodenDoor(feet)) {
            top = shape.max(Direction.Axis.Y);
            if (top <= 0 || top > .55) return false;
        } else {
            BlockState floor = chunk.getBlockState(at.set(x, y - 1, z));
            if (!floor.getFluidState().isEmpty()) return false;
            if (!floor.isFaceSturdy(level, at, Direction.UP)) {
                var support = floor.getCollisionShape(level, at);
                if (support.isEmpty() || support.max(Direction.Axis.Y) < .5) return false;
            }
        }
        // Test only the part of each cell occupied above the actual surface.
        double head = top + 1.8;
        for (int dy = 1; dy < head; dy++) {
            BlockState s = chunk.getBlockState(at.set(x, y + dy, z));
            if (!s.getFluidState().isEmpty()) return false;
            if (DoorBlock.isWoodenDoor(s)) continue;
            var above = s.getCollisionShape(level, at);
            if (!above.isEmpty() && dy + above.min(Direction.Axis.Y) < head) return false;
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
