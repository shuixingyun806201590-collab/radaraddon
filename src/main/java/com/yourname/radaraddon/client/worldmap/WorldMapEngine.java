package com.yourname.radaraddon.client.worldmap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;

/**
 * 客户端世界图引擎：主线程限额采样、LOD 折上、磁盘缓存。
 * 视距外走 Distant Horizons LOD / 单人生成器预览，不加载原版 chunk。
 */
public final class WorldMapEngine {

    public static final WorldMapEngine INSTANCE = new WorldMapEngine();

    private static final int MAX_TILES = 384;
    private static final int[] FAR_DX = {1, 0, -1, 0};
    private static final int[] FAR_DZ = {0, 1, 0, -1};

    private final LinkedHashMap<Long, WorldMapTile> tiles = new LinkedHashMap<>(128, 0.75f, true);
    private final LinkedHashSet<Long> previewAsked = new LinkedHashSet<>();
    private String worldKey = "";
    private String dimKey = "";
    private Path dir;
    private int refreshTick;
    private int saveTick;
    private int sampledThisSession;
    private int openBurst;

    public boolean mapOpen;
    /** 机载左侧 GPS：只采面板视野，不走全屏地图的区块预算和远距扫描。 */
    public boolean hudPanel;
    private int hudScan;
    /** Tiles that may still come off disk this tick (trySample). */
    private int tileLoadsLeft;

    private double viewLeft, viewTop, viewRight, viewBottom;
    private int viewLod;
    private int viewAge = 99;
    private boolean hasView;

    private int farGx, farGz, farDir, farLegLeft = 1, farLegLen = 1, farTurned;
    private int farStepBlocks = 4;
    private int farOriginGx, farOriginGz;
    private boolean farDone;

    private WorldMapEngine() {}

    public void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) return;
        ClientLevel level = mc.level;
        ResourceLocation dim = level.dimension().location();
        if ("valkyrienskies".equals(dim.getNamespace())) return;

        String wk = worldId(mc);
        String dk = dim.toString();
        if (!wk.equals(worldKey) || !dk.equals(dimKey)) {
            flush();
            evictAll();
            worldKey = wk;
            dimKey = dk;
            dir = WorldMapDisk.dir(wk, dk);
            previewAsked.clear();
            farDone = false;
            WorldMapDh.onLogout();
            WorldMapPreview.onLogout();
        }

        tileLoadsLeft = mapOpen ? 3 : 1;
        if (viewAge < 200) viewAge++;
        else hasView = false;

        if (!mapOpen) {
            openBurst = 0;
            if (hudPanel && hasView) {
                sampleHudView(level, 2);
                prefetchVisible(1);
                drainPreview(2);
            } else {
                drainPreview(8);
                if ((refreshTick % 10) == 0) {
                    sampleAround(mc, level, mc.player, 2);
                }
            }
            hudPanel = false;
            saveTick++;
            if (saveTick >= 80) {
                saveTick = 0;
                flushSome(6);
            }
            refreshTick++;
            trim();
            return;
        }
        hudPanel = false;

        openBurst = Math.min(openBurst + 1, 40);
        int budget = openBurst < 40 ? 16 : 8;
        sampleAround(mc, level, mc.player, budget);
        prefetchVisible(3);
        int farBudget = openBurst < 40 ? 12 : 6;
        drainPreview(24);
        sampleFar(mc, level, mc.player, farBudget);
        if (farDone && refreshTick % 200 == 0) {
            farDone = false;
            resetFarScan(farOriginGx, farOriginGz, farStepBlocks);
        }

        saveTick++;
        if (saveTick >= 80) {
            saveTick = 0;
            flushSome(6);
        }
        refreshTick++;
        trim();
    }

    /** 面板视野里的已加载区块，每 tick 最多写入 budget 个未填的。 */
    private void sampleHudView(ClientLevel level, int budget) {
        if (!hasView || budget <= 0) return;
        int cx0 = Mth.floor(viewLeft) >> 4;
        int cx1 = Mth.floor(viewRight) >> 4;
        int cz0 = Mth.floor(viewTop) >> 4;
        int cz1 = Mth.floor(viewBottom) >> 4;
        if (cx1 < cx0 || cz1 < cz0) return;
        int w = cx1 - cx0 + 1;
        int h = cz1 - cz0 + 1;
        if (w > 48) {
            int mid = (cx0 + cx1) >> 1;
            cx0 = mid - 24;
            w = 48;
        }
        if (h > 48) {
            int mid = (cz0 + cz1) >> 1;
            cz0 = mid - 24;
            h = 48;
        }
        int n = w * h;
        int start = Math.floorMod(hudScan, n);
        int looked = 0;
        for (int i = 0; i < n && budget > 0 && looked < 48; i++) {
            looked++;
            int k = (start + i) % n;
            int cx = cx0 + (k % w);
            int cz = cz0 + (k / w);
            if (trySample(level, cx, cz, 8, 8)) budget--;
            hudScan = k + 1;
        }
    }

    private void sampleAround(Minecraft mc, ClientLevel level, LocalPlayer player, int budget) {
        int vd = Mth.clamp(mc.options.renderDistance().get(), 4, 32);
        int pcx = player.chunkPosition().x;
        int pcz = player.chunkPosition().z;
        for (int d = 0; d <= vd && budget > 0; d++) {
            if (d == 0) {
                if (trySample(level, pcx, pcz, 0, 0)) budget--;
                continue;
            }
            for (int i = -d; i <= d && budget > 0; i++) {
                if (trySample(level, pcx + i, pcz - d, i, -d)) budget--;
                if (budget > 0 && trySample(level, pcx + i, pcz + d, i, d)) budget--;
            }
            for (int j = -d + 1; j <= d - 1 && budget > 0; j++) {
                if (trySample(level, pcx - d, pcz + j, -d, j)) budget--;
                if (budget > 0 && trySample(level, pcx + d, pcz + j, d, j)) budget--;
            }
        }
    }

    private boolean trySample(ClientLevel level, int cx, int cz, int dx, int dz) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
        if (chunk == null || chunk.isEmpty()) return false;
        int trx = Math.floorDiv(cx, WorldMapCoords.CHUNKS), trz = Math.floorDiv(cz, WorldMapCoords.CHUNKS);
        // A tile not in memory costs a disk read plus a full fold through up to 7 parent levels (each possibly another read):
        // hitch 10-23 caught 230 ms in one client tick here. One such tile per tick; the rest of the chunks wait a tick.
        if (peekResident(0, trx, trz) == null) {
            if (tileLoadsLeft <= 0) return false;
            tileLoadsLeft--;
        }
        WorldMapTile tile = getOrCreate(0, trx, trz);
        int lcx = Math.floorMod(cx, WorldMapCoords.CHUNKS);
        int lcz = Math.floorMod(cz, WorldMapCoords.CHUNKS);
        boolean near = Math.abs(dx) <= 1 && Math.abs(dz) <= 1 && refreshTick % 100 == 0;
        if (tile.chunkFilled(lcx, lcz) && !near) return false;
        WorldMapSampler.sampleChunk(level, chunk, tile);
        foldUp(tile, lcx * 16, lcz * 16, 16, 16, true);
        sampledThisSession++;
        return true;
    }

    private void foldUp(WorldMapTile child, int x0, int z0, int w, int h, boolean createParent) {
        if (child.lod >= WorldMapCoords.MAX_LOD) return;
        int prx = Math.floorDiv(child.rx, 2);
        int prz = Math.floorDiv(child.rz, 2);
        WorldMapTile parent = peekResident(child.lod + 1, prx, prz);
        if (parent == null) {
            if (!createParent) return;
            parent = getOrCreate(child.lod + 1, prx, prz);
        }
        int qox = (child.rx & 1) * (WorldMapCoords.TILE / 2);
        int qoz = (child.rz & 1) * (WorldMapCoords.TILE / 2);
        int sx = x0 & ~1;
        int sz = z0 & ~1;
        int ex = Math.min(WorldMapCoords.TILE, x0 + w + 1);
        int ez = Math.min(WorldMapCoords.TILE, z0 + h + 1);
        for (int z = sz; z < ez; z += 2) {
            for (int x = sx; x < ex; x += 2) {
                int c0 = child.pixel(x, z);
                int c1 = child.pixel(Math.min(WorldMapCoords.TILE - 1, x + 1), z);
                int c2 = child.pixel(x, Math.min(WorldMapCoords.TILE - 1, z + 1));
                int c3 = child.pixel(Math.min(WorldMapCoords.TILE - 1, x + 1),
                        Math.min(WorldMapCoords.TILE - 1, z + 1));
                int px = qox + (x >> 1);
                int pz = qoz + (z >> 1);
                parent.setArgb(pz * WorldMapCoords.TILE + px, avg(c0, c1, c2, c3));
            }
        }
        foldUp(parent, qox + (sx >> 1), qoz + (sz >> 1),
                Math.max(1, (ex - sx) >> 1), Math.max(1, (ez - sz) >> 1), createParent);
    }

    private static int avg(int a, int b, int c, int d) {
        int n = 0, r = 0, g = 0, bl = 0;
        int[] v = {a, b, c, d};
        for (int col : v) {
            if (WorldMapSampler.isBlank(col)) continue;
            n++;
            r += (col >>> 16) & 0xFF;
            g += (col >>> 8) & 0xFF;
            bl += col & 0xFF;
        }
        if (n == 0) return a;
        return 0xFF000000 | ((r / n) << 16) | ((g / n) << 8) | (bl / n);
    }

    public WorldMapTile getOrCreate(int lod, int rx, int rz) {
        long k = WorldMapCoords.key(lod, rx, rz);
        WorldMapTile t = tiles.get(k);
        if (t != null) {
            t.touch();
            return t;
        }
        if (dir != null) {
            t = WorldMapDisk.load(dir, lod, rx, rz);
        }
        if (t == null) t = new WorldMapTile(lod, rx, rz);
        else if (lod == 0) foldUp(t, 0, 0, WorldMapCoords.TILE, WorldMapCoords.TILE, true);
        tiles.put(k, t);
        t.touch();
        return t;
    }

    /** 仅内存；绘制线程禁止走磁盘。 */
    @Nullable
    public WorldMapTile peekResident(int lod, int rx, int rz) {
        WorldMapTile t = tiles.get(WorldMapCoords.key(lod, rx, rz));
        if (t != null) t.touch();
        return t;
    }

    @Nullable
    public WorldMapTile getIfPresent(int lod, int rx, int rz) {
        return peekResident(lod, rx, rz);
    }

    /** 远距采样用：缺页就新建空白，不读盘。 */
    private WorldMapTile ramTile(int lod, int rx, int rz) {
        long k = WorldMapCoords.key(lod, rx, rz);
        WorldMapTile t = tiles.get(k);
        if (t != null) {
            t.touch();
            return t;
        }
        t = new WorldMapTile(lod, rx, rz);
        tiles.put(k, t);
        t.touch();
        return t;
    }

    /** 主线程限额把视野内已缓存瓦片从磁盘读进内存。 */
    private void prefetchVisible(int budget) {
        if (!hasView || dir == null || budget <= 0) return;
        budget = prefetchLod(viewLod, budget);
        if (budget > 0 && viewLod > 0) prefetchLod(Math.max(0, viewLod - 1), budget);
    }

    private int prefetchLod(int lod, int budget) {
        int tx0 = WorldMapCoords.tile(Mth.floor(viewLeft), lod);
        int tz0 = WorldMapCoords.tile(Mth.floor(viewTop), lod);
        int tx1 = WorldMapCoords.tile(Mth.floor(viewRight), lod);
        int tz1 = WorldMapCoords.tile(Mth.floor(viewBottom), lod);
        int spanX = tx1 - tx0 + 1;
        int spanZ = tz1 - tz0 + 1;
        if (spanX * spanZ > 24) {
            int cx = (tx0 + tx1) >> 1;
            int cz = (tz0 + tz1) >> 1;
            tx0 = cx - 2;
            tx1 = cx + 2;
            tz0 = cz - 2;
            tz1 = cz + 2;
        }
        for (int tz = tz0; tz <= tz1 && budget > 0; tz++) {
            for (int tx = tx0; tx <= tx1 && budget > 0; tx++) {
                long k = WorldMapCoords.key(lod, tx, tz);
                WorldMapTile existing = tiles.get(k);
                if (existing != null && existing.hasContent()) continue;
                if (!WorldMapDisk.exists(dir, lod, tx, tz)) continue;
                WorldMapTile t = WorldMapDisk.load(dir, lod, tx, tz);
                if (t == null) continue;
                if (existing != null) existing.closeGpu();
                tiles.put(k, t);
                t.touch();
                if (lod == 0) foldUp(t, 0, 0, WorldMapCoords.TILE, WorldMapCoords.TILE, true);
                budget--;
            }
        }
        return budget;
    }

    public int colorAt(int wx, int wz) {
        WorldMapTile t = getIfPresent(0, WorldMapCoords.tile(wx, 0), WorldMapCoords.tile(wz, 0));
        if (t == null) return 0;
        return t.pixel(WorldMapCoords.pixel(wx, 0), WorldMapCoords.pixel(wz, 0));
    }

    public int heightAt(int wx, int wz) {
        WorldMapTile t = getIfPresent(0, WorldMapCoords.tile(wx, 0), WorldMapCoords.tile(wz, 0));
        if (t == null || t.height == null) return 64;
        return t.height[WorldMapCoords.pixel(wz, 0) * WorldMapCoords.TILE + WorldMapCoords.pixel(wx, 0)];
    }

    public int sampledThisSession() {
        return sampledThisSession;
    }

    public int residentTiles() {
        return tiles.size();
    }

    public void flush() {
        if (dir == null) return;
        for (WorldMapTile t : tiles.values()) {
            if (t.isDiskDirty()) WorldMapDisk.save(dir, t);
        }
    }

    private void flushSome(int n) {
        if (dir == null) return;
        int left = n;
        for (WorldMapTile t : tiles.values()) {
            if (!t.isDiskDirty()) continue;
            WorldMapDisk.save(dir, t);
            if (--left <= 0) return;
        }
    }

    public void onLogout() {
        flush();
        WorldMapDisk.drain(5000);   // writes run in the background: let them land before the world goes
        evictAll();
        worldKey = "";
        dimKey = "";
        dir = null;
        sampledThisSession = 0;
        hasView = false;
        farDone = false;
        previewAsked.clear();
        WorldMapDh.onLogout();
        WorldMapPreview.onLogout();
    }

    public void noteView(WorldMapView view, int w, int h) {
        double ppb = Math.max(1.0e-6, view.pxPerBlock);
        viewLeft = view.camX - w * 0.5 / ppb;
        viewRight = view.camX + w * 0.5 / ppb;
        viewTop = view.camZ - h * 0.5 / ppb;
        viewBottom = view.camZ + h * 0.5 / ppb;
        viewLod = view.chooseLod();
        viewAge = 0;
        hasView = true;
    }

    private void sampleFar(Minecraft mc, ClientLevel level, LocalPlayer player, int budget) {
        int step = farStep();
        int gx0, gz0, gx1, gz1, originGx, originGz, maxR;
        if (mapOpen && hasView) {
            gx0 = Math.floorDiv(Mth.floor(viewLeft), step);
            gz0 = Math.floorDiv(Mth.floor(viewTop), step);
            gx1 = Math.floorDiv(Mth.floor(viewRight), step);
            gz1 = Math.floorDiv(Mth.floor(viewBottom), step);
            originGx = (gx0 + gx1) >> 1;
            originGz = (gz0 + gz1) >> 1;
            maxR = 96;
        } else {
            int px = player.blockPosition().getX();
            int pz = player.blockPosition().getZ();
            int radius = 1024;
            gx0 = Math.floorDiv(px - radius, step);
            gz0 = Math.floorDiv(pz - radius, step);
            gx1 = Math.floorDiv(px + radius, step);
            gz1 = Math.floorDiv(pz + radius, step);
            originGx = Math.floorDiv(px, step);
            originGz = Math.floorDiv(pz, step);
            maxR = 64;
        }
        maxR = Math.min(maxR, Math.max(10, (6 * WorldMapCoords.TILE) / Math.max(1, step)));
        int slop = mapOpen ? 16 : 2;
        if (step != farStepBlocks
                || Math.abs(originGx - farOriginGx) > slop
                || Math.abs(originGz - farOriginGz) > slop) {
            resetFarScan(originGx, originGz, step);
        }
        if (farDone) return;
        int guard = 0;
        int maxGuard = Math.max(48, budget * 12);
        while (budget > 0 && guard++ < maxGuard) {
            int gx = farGx;
            int gz = farGz;
            advanceFar();
            if (Math.max(Math.abs(gx - farOriginGx), Math.abs(gz - farOriginGz)) > maxR) {
                farDone = true;
                return;
            }
            if (gx < gx0 || gx > gx1 || gz < gz0 || gz > gz1) continue;
            int r = tryFarSample(mc, level, gx * step, gz * step, step);
            if (r < 0) return;
            if (r > 0) budget--;
        }
    }

    private int farStep() {
        if (mapOpen && hasView) {
            double worldW = Math.max(64.0, viewRight - viewLeft);
            int lodStep = 1 << Mth.clamp(viewLod, 0, 4);
            int s = Mth.clamp((int) (worldW / 80.0), lodStep, 16);
            return Integer.highestOneBit(Math.max(1, s));
        }
        return 4;
    }

    private void resetFarScan(int originGx, int originGz, int step) {
        farOriginGx = originGx;
        farOriginGz = originGz;
        farGx = originGx;
        farGz = originGz;
        farDir = 0;
        farLegLen = 1;
        farLegLeft = 1;
        farTurned = 0;
        farStepBlocks = step;
        farDone = false;
    }

    private void advanceFar() {
        farGx += FAR_DX[farDir];
        farGz += FAR_DZ[farDir];
        farLegLeft--;
        if (farLegLeft <= 0) {
            farDir = (farDir + 1) & 3;
            farTurned++;
            if ((farTurned & 1) == 0) farLegLen++;
            farLegLeft = farLegLen;
        }
    }

    /** 0=跳过不耗预算，1=写入或排队，耗预算。 */
    private int tryFarSample(Minecraft mc, ClientLevel level, int wx, int wz, int step) {
        int cx = wx >> 4;
        int cz = wz >> 4;
        if (level.getChunkSource().getChunkNow(cx, cz) != null) return 0;
        WorldMapTile tile = ramTile(0, WorldMapCoords.tile(wx, 0), WorldMapCoords.tile(wz, 0));
        int lx = WorldMapCoords.pixel(wx, 0);
        int lz = WorldMapCoords.pixel(wz, 0);
        if (tile.chunkFilled(lx >> 4, lz >> 4)) return 0;
        if (!WorldMapSampler.isBlank(tile.pixel(lx, lz))) return 0;
        int[] col = WorldMapDh.column(level, wx, wz);
        if (col != null) {
            applyFarStamp(wx, wz, step, col[0], col[1]);
            return 1;
        }
        if (WorldMapDh.budgetSkip()) return -1;
        if (!WorldMapDh.available()) {
            long k = (((long) wx) << 32) ^ (wz & 0xffffffffL);
            if (previewAsked.add(k)) {
                while (previewAsked.size() > 4096) {
                    Iterator<Long> it = previewAsked.iterator();
                    if (!it.hasNext()) break;
                    it.next();
                    it.remove();
                }
                WorldMapPreview.request(mc, level, wx, wz, step);
            }
        }
        return 1;
    }

    private void drainPreview(int max) {
        int n = 0;
        WorldMapPreview.Pending p;
        while (n < max && (p = WorldMapPreview.QUEUE.poll()) != null) {
            applyFarStamp(p.wx, p.wz, p.step, p.argb, p.y);
            n++;
        }
    }

    void applyFarStamp(int wx, int wz, int step, int argb, int y) {
        WorldMapTile tile = ramTile(0, WorldMapCoords.tile(wx, 0), WorldMapCoords.tile(wz, 0));
        int lx = WorldMapCoords.pixel(wx, 0);
        int lz = WorldMapCoords.pixel(wz, 0);
        if (tile.chunkFilled(lx >> 4, lz >> 4)) return;
        int stamp = Math.min(Math.max(1, step), 16);
        int cellW = Math.min(stamp, WorldMapCoords.TILE - lx);
        int cellH = Math.min(stamp, WorldMapCoords.TILE - lz);
        if (cellW <= 0 || cellH <= 0) return;
        boolean any = false;
        boolean[] wrote = new boolean[cellW * cellH];
        for (int z = 0; z < cellH; z++) {
            for (int x = 0; x < cellW; x++) {
                if (!WorldMapSampler.isBlank(tile.pixel(lx + x, lz + z))) continue;
                tile.setPixel(lx + x, lz + z, argb, y);
                wrote[z * cellW + x] = true;
                any = true;
            }
        }
        if (!any) return;
        for (int z = 0; z < cellH; z++) {
            for (int x = 0; x < cellW; x++) {
                if (wrote[z * cellW + x]) WorldMapSampler.shadePixel(tile, lx + x, lz + z);
            }
        }
        foldUp(tile, lx, lz, cellW, cellH, false);
        sampledThisSession++;
    }

    private void trim() {
        while (tiles.size() > MAX_TILES) {
            Iterator<Map.Entry<Long, WorldMapTile>> it = tiles.entrySet().iterator();
            if (!it.hasNext()) return;
            WorldMapTile oldest = it.next().getValue();
            if (oldest.isDiskDirty() && dir != null) WorldMapDisk.save(dir, oldest);
            oldest.closeGpu();
            it.remove();
        }
    }

    private void evictAll() {
        for (WorldMapTile t : tiles.values()) t.closeGpu();
        tiles.clear();
    }

    /** The existing GPS cache group, recorded without accessing files or changing the sampler. */
    public static String replayMapKey(Minecraft mc) { return WorldMapDisk.safe(worldId(mc)); }

    static String worldId(Minecraft mc) {
        if (mc.getSingleplayerServer() != null) {
            return mc.getSingleplayerServer().getWorldData().getLevelName();
        }
        if (mc.getCurrentServer() != null && mc.getCurrentServer().ip != null) {
            return mc.getCurrentServer().ip;
        }
        return "session";
    }
}
