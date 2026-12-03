package com.yourname.radaraddon.vs2;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 锁定目标低分辨率占用投影。64×48 + 分帧 + 缓存；采样对单格细结构更密。
 */
public final class ShipEchoProjector {

    public static final int GRID_W = 64;
    public static final int GRID_H = 48;
    private static final int COLS_PER_TICK = 4;
    private static final int MAX_DEPTH_SAMPLES = 12;
    private static final int SUB = 2; // 每格 2×2 子采样，降低单格漏采
    private static final int BITS = GRID_W * GRID_H;
    public static final int BYTE_LEN = (BITS + 7) / 8;

    private static final Map<Long, EchoMap> CACHE = new ConcurrentHashMap<>();
    private static final Map<Long, Job> JOBS = new ConcurrentHashMap<>();
    private static final Map<Long, Long> BUILT_TICK = new ConcurrentHashMap<>();
    private static final Map<Long, Long> RETRY_TICK = new ConcurrentHashMap<>();
    private static final long REFRESH_TICKS = 200L;
    /** Sampling is server-main-thread only. Unknown chunks never become an empty structural map. */
    private static boolean sampleUnknown;

    private ShipEchoProjector() {}

    public record EchoMap(long shipId, int fingerprint, byte[] side, byte[] top,
                          boolean complete, float progress, double dx, double dy, double dz) {
        public static EchoMap none() {
            return new EchoMap(0, 0, new byte[0], new byte[0], false, 0f, 0, 0, 0);
        }

        public boolean hasBits() {
            return side != null && side.length == BYTE_LEN && top != null && top.length == BYTE_LEN;
        }
    }

    /** 占用包围盒（含 1 格边距），用于客户端按真实外形裁剪。 */
    public record Bounds(int minCol, int maxCol, int minRow, int maxRow) {
        public int width() { return Math.max(1, maxCol - minCol + 1); }
        public int height() { return Math.max(1, maxRow - minRow + 1); }

        public static Bounds of(byte[] bits, int gw, int gh, int revealCols) {
            int minC = gw, maxC = -1, minR = gh, maxR = -1;
            int cols = Math.min(gw, Math.max(0, revealCols));
            for (int c = 0; c < cols; c++) {
                for (int r = 0; r < gh; r++) {
                    if (!getBit(bits, c, r, gw)) continue;
                    if (c < minC) minC = c;
                    if (c > maxC) maxC = c;
                    if (r < minR) minR = r;
                    if (r > maxR) maxR = r;
                }
            }
            if (maxC < 0) return new Bounds(0, Math.max(0, cols - 1), 0, gh - 1);
            minC = Math.max(0, minC - 1);
            maxC = Math.min(gw - 1, maxC + 1);
            minR = Math.max(0, minR - 1);
            maxR = Math.min(gh - 1, maxR + 1);
            return new Bounds(minC, maxC, minR, maxR);
        }
    }

    private static final class Job {
        final long shipId;
        final int fingerprint;
        final double minX, minY, minZ, sizeX, sizeY, sizeZ;
        final double dx, dy, dz;
        final boolean lengthAlongX;
        final byte[] side = new byte[BYTE_LEN];
        final byte[] top = new byte[BYTE_LEN];
        int nextCol;

        Job(long shipId, int fingerprint, AABB aabb, double dx, double dy, double dz) {
            this.shipId = shipId;
            this.fingerprint = fingerprint;
            this.minX = aabb.minX;
            this.minY = aabb.minY;
            this.minZ = aabb.minZ;
            this.sizeX = Math.max(1.0, aabb.getXsize());
            this.sizeY = Math.max(1.0, aabb.getYsize());
            this.sizeZ = Math.max(1.0, aabb.getZsize());
            this.dx = dx;
            this.dy = dy;
            this.dz = dz;
            this.lengthAlongX = sizeX >= sizeZ;
            this.nextCol = 0;
        }
    }

    public static EchoMap get(long shipId) {
        if (shipId == 0) return EchoMap.none();
        EchoMap map = CACHE.get(shipId);
        return map != null ? map : EchoMap.none();
    }

    public static void clear(long shipId) {
        CACHE.remove(shipId);
        JOBS.remove(shipId);
        BUILT_TICK.remove(shipId);
        RETRY_TICK.remove(shipId);
    }

    /**
     * 写入合成回波（幽灵机轮廓等），不走船坞体素采样。
     * fingerprint 固定为 -1，避免被 VS tick 覆盖。
     */
    public static void putSynthetic(long id, byte[] side, byte[] top, double dx, double dy, double dz) {
        if (id == 0 || side == null || top == null) return;
        if (side.length != BYTE_LEN || top.length != BYTE_LEN) return;
        JOBS.remove(id);
        CACHE.put(id, new EchoMap(id, -1,
                Arrays.copyOf(side, BYTE_LEN),
                Arrays.copyOf(top, BYTE_LEN),
                true, 1f, dx, dy, dz));
    }

    public static void tick(ServerLevel worldLevel, long shipId) {
        if (shipId <= 0 || !VS2ReflectionHelper.isVS2Present()) return;
        long now = worldLevel.getGameTime();
        Long retry = RETRY_TICK.get(shipId);
        if (retry != null && now < retry) return;
        // 合成回波（幽灵机）勿被船坞采样覆盖
        EchoMap existing = CACHE.get(shipId);
        if (existing != null && existing.fingerprint == -1 && existing.complete && existing.hasBits()) {
            return;
        }

        Object ship = VS2ReflectionHelper.getShipById(worldLevel, shipId);
        if (ship == null) return;

        AABB yardAabb = VS2ReflectionHelper.getShipyardAABB(ship);
        if (yardAabb == null) return;

        // 拒绝明显像世界 AABB 的回退（坐标太小且不在 claim 区）——仍尝试采样，但优先 shipyard
        double dx = Math.max(1.0, yardAabb.getXsize());
        double dy = Math.max(1.0, yardAabb.getYsize());
        double dz = Math.max(1.0, yardAabb.getZsize());
        // AABBic 常为闭区间 max：若 size 偏小且为整数，扩一格更稳
        if (dx == Math.floor(dx) && dy == Math.floor(dy) && dz == Math.floor(dz)) {
            // 保持原 size；采样用 ceil 边界
        }
        int fp = fingerprint(yardAabb);

        EchoMap cached = CACHE.get(shipId);
        Long built = BUILT_TICK.get(shipId);
        boolean refresh = cached != null && cached.complete && cached.fingerprint == fp && cached.hasBits();
        if (refresh && built != null && now >= built && now - built < REFRESH_TICKS) {
            JOBS.remove(shipId);
            return;
        }
        if (cached != null && !cached.hasBits()) {
            CACHE.remove(shipId);
        }

        Job job = JOBS.get(shipId);
        if (job == null || job.fingerprint != fp) {
            job = new Job(shipId, fp, yardAabb, dx, dy, dz);
            JOBS.put(shipId, job);
        }

        // 关键：不要依赖 Ship.getShipyard()（多数版本没有）；用世界 + claim 坐标读块
        ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(ship, worldLevel);
        if (yard == null) return;

        int end = Math.min(GRID_W, job.nextCol + COLS_PER_TICK);
        sampleUnknown = false;
        for (int col = job.nextCol; col < end; col++) {
            sampleColumn(yard, job, col);
        }
        if (sampleUnknown) {
            JOBS.remove(shipId);
            RETRY_TICK.put(shipId, now + 40L);
            return;
        }
        job.nextCol = end;

        float progress = job.nextCol / (float) GRID_W;
        boolean done = job.nextCol >= GRID_W;
        EchoMap map = new EchoMap(shipId, fp,
                Arrays.copyOf(job.side, BYTE_LEN),
                Arrays.copyOf(job.top, BYTE_LEN),
                done, progress, job.dx, job.dy, job.dz);
        // A periodic resample keeps the last complete display until replacement is complete.
        if (done || !refresh) CACHE.put(shipId, map);
        if (done) {
            JOBS.remove(shipId);
            BUILT_TICK.put(shipId, now);
            RETRY_TICK.remove(shipId);
        }
    }

    private static void sampleColumn(ServerLevel yard, Job job, int col) {
        if (job.lengthAlongX) {
            for (int row = 0; row < GRID_H; row++) {
                if (sideCell(yard, job, col, row, true)) setBit(job.side, col, row);
                if (topCell(yard, job, col, row, true)) setBit(job.top, col, row);
            }
        } else {
            for (int row = 0; row < GRID_H; row++) {
                if (sideCell(yard, job, col, row, false)) setBit(job.side, col, row);
                if (topCell(yard, job, col, row, false)) setBit(job.top, col, row);
            }
        }
    }

    private static boolean sideCell(ServerLevel yard, Job job, int col, int row, boolean lengthAlongX) {
        for (int su = 0; su < SUB; su++) {
            for (int sv = 0; sv < SUB; sv++) {
                double u = (col + (su + 0.5) / SUB) / GRID_W;
                double v = (row + (sv + 0.5) / SUB) / GRID_H;
                if (lengthAlongX) {
                    double x = job.minX + u * job.sizeX;
                    double y = job.minY + v * job.sizeY;
                    if (anyAlongZ(yard, x, y, job.minZ, job.sizeZ)) return true;
                } else {
                    double z = job.minZ + u * job.sizeZ;
                    double y = job.minY + v * job.sizeY;
                    if (anyAlongX(yard, job.minX, y, z, job.sizeX)) return true;
                }
            }
        }
        return false;
    }

    private static boolean topCell(ServerLevel yard, Job job, int col, int row, boolean lengthAlongX) {
        for (int su = 0; su < SUB; su++) {
            for (int sv = 0; sv < SUB; sv++) {
                double u = (col + (su + 0.5) / SUB) / GRID_W;
                double v = (row + (sv + 0.5) / SUB) / GRID_H;
                if (lengthAlongX) {
                    double x = job.minX + u * job.sizeX;
                    double z = job.minZ + v * job.sizeZ;
                    if (anyAlongY(yard, x, job.minY, z, job.sizeY)) return true;
                } else {
                    double z = job.minZ + u * job.sizeZ;
                    double x = job.minX + v * job.sizeX;
                    if (anyAlongY(yard, x, job.minY, z, job.sizeY)) return true;
                }
            }
        }
        return false;
    }

    private static boolean anyAlongX(ServerLevel yard, double minX, double y, double z, double sizeX) {
        int samples = depthSamples(sizeX);
        for (int i = 0; i < samples; i++) {
            double x = minX + (i + 0.5) / samples * sizeX;
            if (isSolid(yard, floor(x), floor(y), floor(z))) return true;
        }
        return false;
    }

    private static boolean anyAlongY(ServerLevel yard, double x, double minY, double z, double sizeY) {
        int samples = depthSamples(sizeY);
        for (int i = 0; i < samples; i++) {
            double y = minY + (i + 0.5) / samples * sizeY;
            if (isSolid(yard, floor(x), floor(y), floor(z))) return true;
        }
        return false;
    }

    private static boolean anyAlongZ(ServerLevel yard, double x, double y, double minZ, double sizeZ) {
        int samples = depthSamples(sizeZ);
        for (int i = 0; i < samples; i++) {
            double z = minZ + (i + 0.5) / samples * sizeZ;
            if (isSolid(yard, floor(x), floor(y), floor(z))) return true;
        }
        return false;
    }

    private static int depthSamples(double size) {
        if (size <= 1.5) return 2;
        // 尽量按格采样，上限 MAX_DEPTH_SAMPLES
        int n = (int) Math.ceil(size);
        return Math.max(2, Math.min(MAX_DEPTH_SAMPLES, n));
    }

    private static boolean isSolid(ServerLevel yard, int x, int y, int z) {
        if (y < yard.getMinBuildHeight() || y >= yard.getMaxBuildHeight()) return false;
        BlockPos pos = new BlockPos(x, y, z);
        if (!yard.hasChunkAt(pos)) { sampleUnknown = true; return false; }
        BlockState state = yard.getBlockState(pos);
        if (state.isAir()) return false;
        if (!state.getFluidState().isEmpty() && !state.blocksMotion()
                && state.getCollisionShape(yard, pos).isEmpty()) {
            return false;
        }
        return state.blocksMotion() || !state.getCollisionShape(yard, pos).isEmpty();
    }

    private static int floor(double v) {
        return (int) Math.floor(v);
    }

    private static void setBit(byte[] bits, int col, int row) {
        int idx = row * GRID_W + col;
        bits[idx >> 3] |= (byte) (1 << (idx & 7));
    }

    public static boolean getBit(byte[] bits, int col, int row, int width) {
        if (bits == null || bits.length == 0) return false;
        if (col < 0 || row < 0 || col >= width) return false;
        int idx = row * width + col;
        if (idx < 0 || (idx >> 3) >= bits.length) return false;
        return (bits[idx >> 3] & (1 << (idx & 7))) != 0;
    }

    private static int fingerprint(AABB aabb) {
        // 含网格版本，分辨率变更自动失效
        return Arrays.hashCode(new int[]{
                GRID_W, GRID_H,
                (int) Math.floor(aabb.minX), (int) Math.floor(aabb.minY), (int) Math.floor(aabb.minZ),
                (int) Math.ceil(aabb.maxX), (int) Math.ceil(aabb.maxY), (int) Math.ceil(aabb.maxZ)
        });
    }
}
