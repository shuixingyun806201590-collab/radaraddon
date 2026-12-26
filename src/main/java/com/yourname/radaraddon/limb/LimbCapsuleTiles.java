package com.yourname.radaraddon.limb;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.lang.ref.WeakReference;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

/** Indexed 4x4x4 tiles shared across all arms in this tick. The last 64 entries are uncached overflow scratch. */
final class LimbCapsuleTiles {
    private static final int LIMIT = 8192;
    final long[] positions = new long[LIMIT+64];
    final AABB[][] shapes = new AABB[LIMIT+64][];
    private final Long2IntOpenHashMap ranges = new Long2IntOpenHashMap();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private WeakReference<ServerLevel> owner = new WeakReference<>(null);
    private long tick;
    private int used;
    private Long2ObjectOpenHashMap<AABB[]> cache;

    LimbCapsuleTiles() {
        ranges.defaultReturnValue(-1);
    }

    void begin(ServerLevel level) {
        if (owner.get() != level || tick != level.getGameTime()) {
            if (owner.get() != level) owner = new WeakReference<>(level);
            tick = level.getGameTime();
            used = 0;
            ranges.clear();
            cache = LimbTentacleClearance.shapeCache(level);
        }
    }

    int lookup(ServerLevel level, int x, int y, int z) {
        if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) return 0;
        long key = BlockPos.asLong(x,y,z);
        int range = ranges.get(key);
        if (range >= 0) return range;
        LevelChunk chunk = level.getChunkSource().getChunkNow(x>>4,z>>4);
        int end = used;
        int x0=x+4, y0=y+4, z0=z+4, x1=x, y1=y, z1=z;
        boolean full = true;
        if (chunk != null) {
            var section = chunk.getSection(chunk.getSectionIndex(y));
            if (!section.hasOnlyAir()) {
                for (int i=x; i<x+4; i++) for (int j=y; j<y+4; j++) for (int k=z; k<z+4; k++) {
                    if (section.getBlockState(i&15,j&15,k&15).isAir()) continue;
                    pos.set(i,j,k);
                    AABB[] boxes = LimbTentacleClearance.boxes(level,cache,pos);
                    if (boxes.length == 0) continue;
                    if (full) {
                        full = boxes.length==1 && boxes[0].minX==0 && boxes[0].minY==0 && boxes[0].minZ==0
                                && boxes[0].maxX==1 && boxes[0].maxY==1 && boxes[0].maxZ==1;
                        x0=Math.min(x0,i); y0=Math.min(y0,j); z0=Math.min(z0,k);
                        x1=Math.max(x1,i); y1=Math.max(y1,j); z1=Math.max(z1,k);
                    }
                    positions[end] = pos.asLong();
                    shapes[end++] = boxes;
                }
            }
        }
        // Entries are in x,y,z order, so the first and last cells are opposite corners
        // if the occupied volume proves there are no holes.
        range = (used<<8) | (end-used);
        if (full && end-used>1 && end-used==(x1-x0+1)*(y1-y0+1)*(z1-z0+1)) range |= 128;
        if (end<=LIMIT && ranges.size()<LIMIT) {
            ranges.put(key,range);
            used = end;
        }
        return range;
    }
}
