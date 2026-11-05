package com.yourname.radaraddon.ecs2;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ECS-UI: builds the deployment plan's hull footprint (EcsHullPlan) for a console on a VS hull. Reads only block states in
 * already loaded shipyard chunks (getChunkNow), never loads a chunk; FakeLevel / dead levels return NONE. The grid (the slow
 * part) is cached per hull for {@link #GRID_TICKS}; the placement (the hull's pose) is recomputed on every call. Only runs while
 * someone has the console screen open (frames go to menu viewers only). Server thread. Top-level class.
 */
public final class EcsHullScan {
    static final long GRID_TICKS = 200;
    /** Column budget per rebuild; a larger hull samples every n-th column of each cell. */
    static final int COLUMN_BUDGET = 24_000;
    private static final Map<ResourceKey<Level>, Map<Long, Object[]>> GRIDS = new ConcurrentHashMap<>();

    private EcsHullScan() {}

    public static EcsHullPlan plan(ServerLevel sl, BlockPos console, Vec3 consoleWorld) {
        if (sl == null || console == null || consoleWorld == null || !VsPhysics.isLiveLevel(sl)) return EcsHullPlan.NONE;
        Object ship = VsPhysics.shipAt(sl, console);
        long id = VsPhysics.shipId(ship);
        if (ship == null || id == 0L) return EcsHullPlan.NONE;
        AABB yard = VsPhysics.localBounds(ship);
        if (yard == null) return EcsHullPlan.NONE;
        int x0 = (int) Math.floor(yard.minX), z0 = (int) Math.floor(yard.minZ), y0 = (int) Math.floor(yard.minY);
        int x1 = (int) Math.ceil(yard.maxX), z1 = (int) Math.ceil(yard.maxZ), y1 = (int) Math.ceil(yard.maxY);
        int dx = Math.max(1, x1 - x0), dz = Math.max(1, z1 - z0);
        if (dx > 4096 || dz > 4096 || y1 - y0 > 1024) return EcsHullPlan.NONE;
        int cell = Math.max(1, (int) Math.ceil(Math.max(dx, dz) / (double) EcsHullPlan.MAX));
        int cols = Math.min(EcsHullPlan.MAX, (dx + cell - 1) / cell), rows = Math.min(EcsHullPlan.MAX, (dz + cell - 1) / cell);
        long now = sl.getGameTime();
        Map<Long, Object[]> byShip = GRIDS.computeIfAbsent(sl.dimension(), k -> new ConcurrentHashMap<>());
        Object[] hit = byShip.get(id);
        String shape = x0 + "," + z0 + "," + y0 + "," + cols + "," + rows + "," + cell;
        byte[] grid;
        if (hit != null && now - (long) hit[0] < GRID_TICKS && now >= (long) hit[0] && shape.equals(hit[1])) {
            grid = (byte[]) hit[2];
        } else {
            grid = scan(sl, x0, y0, y1, z0, cols, rows, cell);
            if (byShip.size() > 64) byShip.clear();
            byShip.put(id, new Object[]{now, shape, grid});
        }
        Vec3 corner = VsPhysics.pointToWorld(ship, new Vec3(x0, (y0 + y1) * .5, z0), false);
        Vec3 bottom = VsPhysics.pointToWorld(ship, new Vec3((x0 + x1) * .5, y0, (z0 + z1) * .5), false);
        Vec3 ex = VsPhysics.directionToWorld(ship, new Vec3(1, 0, 0), false);
        Vec3 ez = VsPhysics.directionToWorld(ship, new Vec3(0, 0, 1), false);
        if (corner == null || bottom == null || ex == null || ez == null) return EcsHullPlan.NONE;
        double lx = Math.hypot(ex.x, ex.z), lz = Math.hypot(ez.x, ez.z);
        if (!(lx > 1e-3) || !(lz > 1e-3)) return EcsHullPlan.NONE;
        // Projected on XZ the local axes are scaled by the pitch / roll cosine: keep that (a heeled hull looks narrower).
        float ox = (float) (corner.x - consoleWorld.x), oz = (float) (corner.z - consoleWorld.z);
        float oy = (float) (bottom.y - consoleWorld.y);
        if (!Float.isFinite(ox) || !Float.isFinite(oz) || !Float.isFinite(oy)) return EcsHullPlan.NONE;
        return new EcsHullPlan(cols, rows, cell, ox, oy, oz, (float) ex.x, (float) ex.z, (float) ez.x, (float) ez.z, grid);
    }

    private static byte[] scan(ServerLevel sl, int x0, int y0, int y1, int z0, int cols, int rows, int cell) {
        byte[] out = new byte[cols * rows];
        long columns = (long) cols * rows * cell * cell;
        int stride = columns <= COLUMN_BUDGET ? 1 : (int) Math.ceil(Math.sqrt(columns / (double) COLUMN_BUDGET));
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int j = 0; j < rows; j++) {
            for (int i = 0; i < cols; i++) {
                int top = 0;
                for (int sx = 0; sx < cell; sx += stride) {
                    for (int sz = 0; sz < cell; sz += stride) {
                        int x = x0 + i * cell + sx, z = z0 + j * cell + sz;
                        LevelChunk chunk = sl.getChunkSource().getChunkNow(x >> 4, z >> 4);
                        if (chunk == null) continue;
                        for (int y = y1; y >= y0 && y - y0 + 1 > top; y--) {
                            p.set(x, y, z);
                            if (!chunk.getBlockState(p).isAir()) {
                                top = y - y0 + 1;
                                break;
                            }
                        }
                    }
                }
                out[j * cols + i] = (byte) Math.min(255, top);
            }
        }
        return out;
    }

    public static void clearDimension(ResourceKey<Level> dim) {
        if (dim != null) GRIDS.remove(dim);
    }
}
