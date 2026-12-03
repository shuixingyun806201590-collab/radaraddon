package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.sensor.EchoRing;
import com.yourname.radaraddon.sensor.EchoRingCache;
import com.yourname.radaraddon.sensor.EchoVolume;
import com.yourname.radaraddon.sensor.RadarKernel;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.ShipEchoProjector;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * 全服同时只 bake 一艘船。普通结构走有界兴趣注册，体素与射线工作仍分帧，不在搜索中执行。
 */
public final class EchoBake {
    private static final int FILL_PER_TICK = 24;
    private static final int SAMPLE_PER_TICK = 4;
    private static final int SAMPLES = EchoRing.AZ * EchoRing.BANDS + EchoRing.BANDS;

    /** 准星还在这艘船上时，从开扫算起 4 秒一轮。 */
    private static final int WATCH_REFRESH = 80;
    private static final long INTEREST_TTL = 1200L;
    private static final long STRUCTURE_REFRESH = 200L;

    private static long stamp = Long.MIN_VALUE;
    private static long jobShip;
    private static EchoVolume jobVol;
    private static EchoRing jobRing;
    private static int sampleIndex;
    private static int jobHash;
    private static long jobStarted;
    private static long nextPick;
    private static String jobDimension;
    private static boolean jobUnknown;
    private static AABB jobBounds;
    private static final Long2LongOpenHashMap DUE = new Long2LongOpenHashMap();
    /** 透视正在看的船，到这个 tick 为止优先 bake，没涂层也算。 */
    private static final Long2LongOpenHashMap WATCH_UNTIL = new Long2LongOpenHashMap();
    private static final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<String> WATCH_DIM =
            new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
    private static final Long2LongOpenHashMap INTEREST_UNTIL = new Long2LongOpenHashMap();
    private static final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<String> INTEREST_DIM =
            new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();

    private EchoBake() {}

    public static void tick(ServerLevel level) {
        if (level == null || level.getServer() == null) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        long now = level.getServer().getTickCount();
        if (stamp == now) return;
        stamp = now;
        try {
            step(level.getServer());
        } catch (Throwable ignored) {}
    }

    public static void dirty(long shipId) {
        if (shipId == 0L) return;
        EchoRingCache.clear(shipId);
        ShipEchoProjector.clear(shipId);
        DUE.put(shipId, 0L);
        if (jobShip == shipId) {
            jobShip = 0L;
            jobVol = null;
            jobRing = null;
        }
        nextPick = 0L;
    }

    /** Background structural interest; does not receive the viewer's priority or larger per-tick budget. */
    public static void interest(long shipId, String dim, long serverTick) {
        if (shipId <= 0L || dim == null || dim.isEmpty()) return;
        INTEREST_UNTIL.put(shipId, serverTick + INTEREST_TTL);
        INTEREST_DIM.put(shipId, dim);
    }

    public static void clearDimension(String dimension) {
        if (dimension == null) return;
        LongArrayList ids = new LongArrayList();
        for (var e : INTEREST_DIM.long2ObjectEntrySet()) if (dimension.equals(e.getValue())) ids.add(e.getLongKey());
        for (var e : WATCH_DIM.long2ObjectEntrySet()) if (dimension.equals(e.getValue()) && !ids.contains(e.getLongKey())) ids.add(e.getLongKey());
        for (int i = 0; i < ids.size(); i++) {
            long id = ids.getLong(i);
            INTEREST_UNTIL.remove(id); INTEREST_DIM.remove(id); WATCH_UNTIL.remove(id); WATCH_DIM.remove(id); DUE.remove(id);
            EchoRingCache.clear(id); ShipEchoProjector.clear(id);
        }
        if (dimension.equals(jobDimension)) finishIdle();
        stamp = Long.MIN_VALUE;
    }

    /** 透视对准这艘船。没圈就马上算；已经有圈也留在 4 秒刷新队列里，不要求已经喷过。 */
    public static void watch(long shipId, String dim, long tick) {
        if (shipId == 0L) return;
        WATCH_UNTIL.put(shipId, tick + 40L);
        if (dim != null && !dim.isEmpty()) WATCH_DIM.put(shipId, dim);
        EchoRing ring = EchoRingCache.get(shipId);
        if (ring == null || !ring.complete) {
            DUE.put(shipId, 0L);
            nextPick = 0L;
        }
    }

    private static void step(MinecraftServer server) {
        RamCoatLedger ledger = RamCoatLedger.get(server);
        long now = RamCoatLedger.now(server);
        long tickNow = server.getTickCount();
        dropExpiredWatch(tickNow);
        dropExpiredInterest(tickNow);
        if (jobShip != 0L && !ledger.shipLive(jobShip, now) && !watching(jobShip, tickNow) && !interested(jobShip, tickNow)) {
            EchoRingCache.clear(jobShip);
            ShipEchoProjector.clear(jobShip);
            DUE.remove(jobShip);
            finishIdle();
        }
        if (jobShip != 0L && !watching(jobShip, tickNow) && !interested(jobShip, tickNow) && dueWatched(tickNow) != 0L) {
            DUE.put(jobShip, tickNow + 40L);
            finishIdle();
        }
        if (jobShip == 0L) {
            if (server.getTickCount() < nextPick) return;
            long id = pick(ledger, now, server.getTickCount());
            if (id == 0L) {
                nextPick = server.getTickCount() + 40L;
                return;
            }
            if (!begin(server, ledger, id)) {
                DUE.put(id, server.getTickCount() + 40L);
                nextPick = server.getTickCount() + 10L;
                return;
            }
        }
        if (jobVol == null) {
            jobShip = 0L;
            return;
        }
        if (!jobVol.complete) {
            fill(server, ledger, now);
            return;
        }
        if (jobRing == null) {
            if (jobVol.hash != 0 && sameHash(jobShip, jobVol.hash)) {
                long done = jobShip;
                long tick = server.getTickCount();
                finishIdle();
                scheduleNext(done, tick);
                return;
            }
            jobRing = new EchoRing();
            jobRing.volumeHash = jobVol.hash;
            EchoRing previous = EchoRingCache.get(jobShip);
            if (previous != null && previous.volumeHash != jobVol.hash) ShipEchoProjector.clear(jobShip);
            sampleIndex = 0;
        }
        int sampleBudget = watching(jobShip, server.getTickCount()) ? 12 : SAMPLE_PER_TICK;
        int end = Math.min(SAMPLES, sampleIndex + sampleBudget);
        for (int i = sampleIndex; i < end; i++) {
            float sigma = RadarKernel.sampleEcho(jobVol, i);
            if (i < EchoRing.AZ * EchoRing.BANDS) {
                jobRing.az[i] = sigma;
            } else {
                jobRing.plan[i - EchoRing.AZ * EchoRing.BANDS] = sigma;
            }
        }
        sampleIndex = end;
        if (sampleIndex >= SAMPLES) {
            float peak = 0f;
            for (float v : jobRing.az) {
                if (v > peak) peak = v;
            }
            if (jobVol.hullX != null && jobVol.hullZ != null) {
                System.arraycopy(jobVol.hullX, 0, jobRing.hullX, 0, EchoRing.AZ);
                System.arraycopy(jobVol.hullZ, 0, jobRing.hullZ, 0, EchoRing.AZ);
            }
            fillGaps(jobRing);
            calmSkin(jobRing);
            for (int az = 0; az < EchoRing.AZ; az++) {
                if (Float.isNaN(jobRing.hullX[az])) jobRing.hullX[az] = 0f;
                if (Float.isNaN(jobRing.hullZ[az])) jobRing.hullZ[az] = 0f;
            }
            paintGloss(jobRing);
            long done = jobShip;
            jobRing.complete = true;
            jobRing.radar = ledger.shipLive(done, now) && peak >= 0.2f;
            EchoRingCache.put(done, jobRing);
            long tick = server.getTickCount();
            finishIdle();
            scheduleNext(done, tick);
        }
    }

    /** 对准的船按开扫时刻排下一轮，保证大约 4 秒出一次新圈。没对准的船算完再等 5 秒。 */
    private static void scheduleNext(long shipId, long tick) {
        if (watching(shipId, tick)) {
            long next = jobStarted + WATCH_REFRESH;
            if (next <= tick) next = tick + 10L;
            DUE.put(shipId, next);
        } else {
            EchoRing cached = EchoRingCache.get(shipId);
            DUE.put(shipId, tick + (interested(shipId, tick) && (cached == null || !cached.radar) ? STRUCTURE_REFRESH : 100L));
        }
    }

    private static long dueWatched(long tick) {
        long best = 0L;
        long bestDue = Long.MAX_VALUE;
        for (Long2LongOpenHashMap.Entry e : WATCH_UNTIL.long2LongEntrySet()) {
            if (e.getLongValue() < tick) continue;
            long id = e.getLongKey();
            long due = DUE.get(id);
            if (due > tick) continue;
            if (due < bestDue) {
                bestDue = due;
                best = id;
            }
        }
        return best;
    }

    private static void finishIdle() {
        jobShip = 0L;
        jobVol = null;
        jobRing = null;
        sampleIndex = 0;
        nextPick = 0L;
        jobDimension = null;
        jobUnknown = false;
        jobBounds = null;
    }

    /** 某一向完全打空时，用左右邻居补上外壳点，避免轮廓突然拐回船心。 */
    private static void fillGaps(EchoRing ring) {
        int n = EchoRing.AZ;
        boolean[] empty = new boolean[n];
        int live = 0;
        for (int az = 0; az < n; az++) {
            empty[az] = Float.isNaN(ring.hullX[az]) || Float.isNaN(ring.hullZ[az]);
            if (!empty[az]) live++;
        }
        if (live == 0 || live == n) return;
        float[] hx = new float[n];
        float[] hz = new float[n];
        float[] azs = new float[ring.az.length];
        System.arraycopy(ring.hullX, 0, hx, 0, n);
        System.arraycopy(ring.hullZ, 0, hz, 0, n);
        System.arraycopy(ring.az, 0, azs, 0, azs.length);
        for (int az = 0; az < n; az++) {
            if (!empty[az]) continue;
            int prev = -1;
            int next = -1;
            int dp = 1;
            int dn = 1;
            for (int k = 1; k < n; k++) {
                int p = Math.floorMod(az - k, n);
                if (!empty[p]) {
                    prev = p;
                    dp = k;
                    break;
                }
            }
            for (int k = 1; k < n; k++) {
                int q = Math.floorMod(az + k, n);
                if (!empty[q]) {
                    next = q;
                    dn = k;
                    break;
                }
            }
            if (prev < 0 || next < 0) continue;
            float t = dp / (float) (dp + dn);
            hx[az] = ring.hullX[prev] * (1f - t) + ring.hullX[next] * t;
            hz[az] = ring.hullZ[prev] * (1f - t) + ring.hullZ[next] * t;
            for (int b = 0; b < EchoRing.BANDS; b++) {
                float a = ring.az[b * n + prev];
                float c = ring.az[b * n + next];
                azs[b * n + az] = a * (1f - t) + c * t;
            }
        }
        System.arraycopy(hx, 0, ring.hullX, 0, n);
        System.arraycopy(hz, 0, ring.hullZ, 0, n);
        System.arraycopy(azs, 0, ring.az, 0, azs.length);
    }

    /** 单独一格比两侧都远出一截时，收到两侧中点，避免桅杆甩成一根刺。 */
    private static void calmSkin(EchoRing ring) {
        int n = EchoRing.AZ;
        float[] x = ring.hullX.clone();
        float[] z = ring.hullZ.clone();
        for (int pass = 0; pass < 2; pass++) {
            for (int az = 0; az < n; az++) {
                if (Float.isNaN(x[az]) || Float.isNaN(z[az])) continue;
                int l = Math.floorMod(az - 1, n);
                int r = Math.floorMod(az + 1, n);
                if (Float.isNaN(x[l]) || Float.isNaN(x[r])) continue;
                float d = (float) Math.hypot(x[az], z[az]);
                float side = (float) Math.max(Math.hypot(x[l], z[l]), Math.hypot(x[r], z[r]));
                if (side < 1f) continue;
                if (d > side * 1.7f) {
                    x[az] = (x[l] + x[r]) * 0.5f;
                    z[az] = (z[l] + z[r]) * 0.5f;
                }
            }
        }
        System.arraycopy(x, 0, ring.hullX, 0, n);
        System.arraycopy(z, 0, ring.hullZ, 0, n);
    }

    /**
     * 以本船峰值为满刻度。低于峰值两成贴着船体：喷满后 X/Ku 约剩 18%，会落在舷边上，
     * L 侧面仍是满刻度。不用对数，避免把两成又抬回外圈。搜索仍用绝对 sigma。
     */
    private static void paintGloss(EchoRing ring) {
        double hi = 0;
        for (float v : ring.az) {
            if (v > hi) hi = v;
        }
        if (hi < 1.0e-6) {
            java.util.Arrays.fill(ring.gloss, (byte) 0);
            return;
        }
        double lo = hi * 0.20;
        double span = hi - lo;
        for (int i = 0; i < ring.az.length; i++) {
            int g = 0;
            double v = ring.az[i];
            if (v > lo && span > 1.0e-6) {
                double t = (v - lo) / span;
                g = (int) Math.round(t * 255.0);
            }
            if (g < 0) g = 0;
            if (g > 255) g = 255;
            ring.gloss[i] = (byte) g;
        }
    }

    private static boolean sameHash(long shipId, int hash) {
        EchoRing prev = EchoRingCache.get(shipId);
        return prev != null && prev.complete && prev.volumeHash == hash;
    }

    private static boolean watching(long shipId, long tick) {
        return WATCH_UNTIL.get(shipId) >= tick;
    }

    private static boolean interested(long shipId, long tick) {
        return INTEREST_UNTIL.containsKey(shipId) && INTEREST_UNTIL.get(shipId) >= tick;
    }

    private static void dropExpiredInterest(long tick) {
        LongArrayList drop = new LongArrayList();
        for (Long2LongOpenHashMap.Entry e : INTEREST_UNTIL.long2LongEntrySet()) if (e.getLongValue() < tick) drop.add(e.getLongKey());
        for (int i = 0; i < drop.size(); i++) {
            long id = drop.getLong(i); INTEREST_UNTIL.remove(id); INTEREST_DIM.remove(id);
            EchoRing ring = EchoRingCache.get(id);
            if (!watching(id, tick) && id != jobShip && (ring == null || !ring.radar)) {
                DUE.remove(id); EchoRingCache.clear(id); ShipEchoProjector.clear(id);
            }
        }
    }

    private static void dropExpiredWatch(long tick) {
        LongArrayList drop = new LongArrayList();
        for (Long2LongOpenHashMap.Entry e : WATCH_UNTIL.long2LongEntrySet()) {
            if (e.getLongValue() < tick) drop.add(e.getLongKey());
        }
        for (int i = 0; i < drop.size(); i++) {
            long id = drop.getLong(i);
            WATCH_UNTIL.remove(id);
            WATCH_DIM.remove(id);
        }
    }

    private static long pick(RamCoatLedger ledger, long now, long tick) {
        LongArrayList ids = ledger.liveShips(now);
        for (Long2LongOpenHashMap.Entry e : WATCH_UNTIL.long2LongEntrySet()) {
            if (e.getLongValue() < tick) continue;
            long id = e.getLongKey();
            if (!ids.contains(id)) ids.add(id);
        }
        for (Long2LongOpenHashMap.Entry e : INTEREST_UNTIL.long2LongEntrySet()) {
            if (e.getLongValue() >= tick && !ids.contains(e.getLongKey())) ids.add(e.getLongKey());
        }
        long best = 0L;
        long bestDue = Long.MAX_VALUE;
        for (int i = 0; i < ids.size(); i++) {
            long id = ids.getLong(i);
            long due = DUE.get(id);
            if (due > tick) continue;
            EchoRing ring = EchoRingCache.get(id);
            if (ring == null || !ring.complete) due = watching(id, tick) ? -2L : -1L;
            if (due < bestDue) {
                bestDue = due;
                best = id;
            }
        }
        return best;
    }

    private static boolean begin(MinecraftServer server, RamCoatLedger ledger, long shipId) {
        String dim = dimOf(ledger, shipId);
        ServerLevel world = dim == null ? server.overworld()
                : server.getLevel(ResourceKey.create(Registries.DIMENSION, new ResourceLocation(dim)));
        if (world == null) world = server.overworld();
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(world)) return false;
        Object ship = VS2ReflectionHelper.getShipById(world, shipId);
        if (ship == null) return false;
        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        if (yard == null) return false;
        int[] grid = gridOf(yard);
        jobShip = shipId;
        jobVol = new EchoVolume(shipId, grid[0], grid[1], grid[2], grid[3], grid[4], grid[5], grid[6]);
        jobVol.refX = (yard.minX + yard.maxX) * 0.5;
        jobVol.refZ = (yard.minZ + yard.maxZ) * 0.5;
        jobStarted = server.getTickCount();
        jobDimension = world.dimension().location().toString();
        jobUnknown = false;
        jobBounds = yard;
        jobRing = null;
        sampleIndex = 0;
        jobHash = java.util.Arrays.hashCode(grid);
        return true;
    }

    /** ox,oy,oz,cell,nx,ny,nz */
    private static int[] gridOf(AABB yard) {
        int minX = (int) Math.floor(yard.minX);
        int minY = (int) Math.floor(yard.minY);
        int minZ = (int) Math.floor(yard.minZ);
        int sx = Math.max(1, (int) Math.ceil(yard.maxX) - minX);
        int sy = Math.max(1, (int) Math.ceil(yard.maxY) - minY);
        int sz = Math.max(1, (int) Math.ceil(yard.maxZ) - minZ);
        int cell = 2;
        int nx = (sx + cell - 1) / cell;
        int ny = (sy + cell - 1) / cell;
        int nz = (sz + cell - 1) / cell;
        while ((long) nx * ny * nz > EchoVolume.CAP && cell < (1 << 29)) {
            cell *= 2;
            nx = (sx + cell - 1) / cell;
            ny = (sy + cell - 1) / cell;
            nz = (sz + cell - 1) / cell;
        }
        // Coarsen the full hull instead of clipping its far side or imposing a player ship-size limit.
        return new int[]{minX, minY, minZ, cell, nx, ny, nz};
    }

    private static void fill(MinecraftServer server, RamCoatLedger ledger, long now) {
        String dim = dimOf(ledger, jobShip);
        ServerLevel world = dim == null ? server.overworld()
                : server.getLevel(ResourceKey.create(Registries.DIMENSION, new ResourceLocation(dim)));
        if (world == null) world = server.overworld();
        Object ship = VS2ReflectionHelper.getShipById(world, jobShip);
        ServerLevel yard = ship == null ? null : VS2ReflectionHelper.resolveShipyardLevel(ship, world);
        if (yard == null || !VS2ReflectionHelper.isLiveMinecraftLevel(yard)) {
            jobShip = 0L;
            jobVol = null;
            return;
        }
        int budget = watching(jobShip, server.getTickCount()) ? 80 : FILL_PER_TICK;
        int n = jobVol.size();
        int end = Math.min(n, jobVol.cursor + budget);
        boolean hasCoating = ledger.shipLive(jobShip, now);
        for (int i = jobVol.cursor; i < end; i++) {
            int ix = i % jobVol.nx;
            int iy = (i / jobVol.nx) % jobVol.ny;
            int iz = i / (jobVol.nx * jobVol.ny);
            int x0 = jobVol.ox + ix * jobVol.cell;
            int y0 = jobVol.oy + iy * jobVol.cell;
            int z0 = jobVol.oz + iz * jobVol.cell;
            jobVol.cells[i] = (byte) cellKind(yard, ledger, jobShip, now, x0, y0, z0, jobVol.cell, hasCoating);
            if (jobUnknown) {
                DUE.put(jobShip, server.getTickCount() + 40L);
                finishIdle();
                return;
            }
        }
        jobVol.cursor = end;
        if (jobVol.cursor >= n) {
            jobVol.complete = true;
            jobVol.hash = java.util.Arrays.hashCode(jobVol.cells) ^ jobHash;
        }
    }

    private static String dimOf(RamCoatLedger ledger, long shipId) {
        String dim = ledger.dim(shipId);
        if (dim != null && !dim.isEmpty()) return dim;
        String watched = WATCH_DIM.get(shipId);
        return watched != null ? watched : INTEREST_DIM.get(shipId);
    }

    /**
     * 格子里只要有喷过的方块就是涂层。薄皮飞机的格子中心经常是空的，不能只探中心，
     * 否则外壳上的吸波被丢掉，回波落到里面的金属上，喷过和没喷的距离会一样。
     */
    private static int cellKind(ServerLevel yard, RamCoatLedger ledger, long shipId, long now,
                                int x0, int y0, int z0, int cell, boolean hasCoating) {
        int probes = cell <= 16 ? cell : 8;
        if (hasCoating) for (int zi = 0; zi < probes; zi++) {
            int dz = probes <= 1 ? 0 : zi * (cell - 1) / (probes - 1);
            for (int yi = 0; yi < probes; yi++) {
                int dy = probes <= 1 ? 0 : yi * (cell - 1) / (probes - 1);
                for (int xi = 0; xi < probes; xi++) {
                    int dx = probes <= 1 ? 0 : xi * (cell - 1) / (probes - 1);
                    if (ledger.coated(shipId, x0 + dx, y0 + dy, z0 + dz, now)
                            && solid(yard, x0 + dx, y0 + dy, z0 + dz)) return 2;
                }
            }
        }
        if (cell <= 2) {
            for (int dz = 0; dz < cell; dz++) {
                for (int dy = 0; dy < cell; dy++) {
                    for (int dx = 0; dx < cell; dx++) {
                        if (solid(yard, x0 + dx, y0 + dy, z0 + dz)) return 1;
                    }
                }
            }
            return 0;
        }
        if (solid(yard, x0 + cell / 2, y0 + cell / 2, z0 + cell / 2)) return 1;
        int last = cell - 1;
        for (int dz = 0; dz <= last; dz += last) {
            for (int dy = 0; dy <= last; dy += last) {
                for (int dx = 0; dx <= last; dx += last) {
                    if (solid(yard, x0 + dx, y0 + dy, z0 + dz)) return 1;
                }
            }
        }
        return 0;
    }

    private static boolean solid(ServerLevel yard, int x, int y, int z) {
        if (y < yard.getMinBuildHeight() || y >= yard.getMaxBuildHeight()) return false;
        if (jobBounds != null && (x < Math.floor(jobBounds.minX) || x >= Math.ceil(jobBounds.maxX)
                || y < Math.floor(jobBounds.minY) || y >= Math.ceil(jobBounds.maxY)
                || z < Math.floor(jobBounds.minZ) || z >= Math.ceil(jobBounds.maxZ))) return false;
        BlockPos pos = new BlockPos(x, y, z);
        if (!yard.hasChunkAt(pos)) { jobUnknown = true; return false; }
        BlockState state = yard.getBlockState(pos);
        if (state.isAir()) return false;
        if (!state.getFluidState().isEmpty() && !state.blocksMotion()
                && state.getCollisionShape(yard, pos).isEmpty()) {
            return false;
        }
        return state.blocksMotion() || !state.getCollisionShape(yard, pos).isEmpty();
    }
}
