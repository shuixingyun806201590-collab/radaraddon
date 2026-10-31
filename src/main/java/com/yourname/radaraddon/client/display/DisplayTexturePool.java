package com.yourname.radaraddon.client.display;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.display.SensorDisplayMode;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 按 source+mode 共享动态贴图。
 * <ul>
 *   <li>未在视锥内：不动画重绘（只保留上次画面）</li>
 *   <li>未绑定：不动画</li>
 *   <li>可按组装尺寸申请更大贴图（最多 768）</li>
 *   <li>远距 LOD 缩小贴图尺寸</li>
 *   <li>PL-008 D4：操作台 CRT 走独立 LRU（{@link #crtTexture}，可矩形，≤ {@link #CRT_MAX_SIDE}），不挤占墙屏的 16 张</li>
 * </ul>
 */
public final class DisplayTexturePool {

    public static final int TEX_SIZE = 512;
    public static final int TEX_SIZE_MAX = 1024;
    private static final int MAX_ENTRIES = 16;
    private static final long ANIM_REPAINT_MS = 100;
    private static final long VISIBLE_TTL_MS = 400;
    /** 操作台 CRT 贴图上限（6 CRT/台 × 4 台） */
    public static final int CRT_MAX_ENTRIES = 24;
    /** CRT 画布边长上限（TK-007 §1.4：每 CRT ≤ 384²；FC-3 近看档 ≤ 640²，只在 ≤ 5 格且在视锥内时用） */
    public static final int CRT_MAX_SIDE = 640;
    /** 每个时间片（{@link #CRT_BUCKET_MS}）最多重画几块 CRT；首帧不受限 */
    public static final int CRT_PAINTS_PER_BUCKET = 3;
    public static final long CRT_BUCKET_MS = 16L;
    /**
     * 每个时间片里 CRT 重画（画 + 成像 + 上传）最多花多少渲染线程时间（PL-008 帧数）：超了留到下一片，
     * 一台台子屏多 / 贴近看时也只让屏幕刷新变慢，不让帧数掉。首帧（新贴图）不受限但计入。
     */
    public static final long CRT_BUDGET_NS = 2_000_000L;

    private static final class Entry {
        final int size;
        final PixelCanvas canvas;
        final ResourceLocation location;
        long paintedGeneration = -1;
        long lastPaintMs;
        long lastUseMs;
        long lastVisibleMs;
        boolean registered;

        Entry(String key, int size) {
            this.size = size;
            canvas = new PixelCanvas(size);
            String safe = key.replace(',', '_').replace('|', '_').replace('-', '_');
            location = new ResourceLocation(RadarAddonMod.MOD_ID, "dynamic/sensor_display/" + safe);
        }

        /** 操作台 CRT（可矩形） */
        Entry(String key, int w, int h) {
            this.size = w;
            canvas = new PixelCanvas(w, h);
            location = new ResourceLocation(RadarAddonMod.MOD_ID, "dynamic/console_crt/" + crtSafe(key));
        }
    }

    private static final LinkedHashMap<String, Entry> POOL = new LinkedHashMap<>(16, 0.75f, true);
    private static final LinkedHashMap<String, Entry> CRT_POOL = new LinkedHashMap<>(16, 0.75f, true);
    private static long crtBucket = Long.MIN_VALUE;
    private static int crtBucketPaints;
    private static long crtBucketNs;
    private static int seq = 0;

    private DisplayTexturePool() {}

    private static String key(BlockPos source, SensorDisplayMode mode, int size, PpiDetail lod) {
        String base;
        if (source == null) base = "unbound_" + mode.getSerializedName();
        else base = source.getX() + "_" + source.getY() + "_" + source.getZ() + "_" + mode.getSerializedName();
        return (base + "_s" + size + "_" + lod.name()).replace('-', 'n');
    }

    public static int sizeForAssembly(int asmW, int asmH) {
        int m = Math.max(1, Math.max(asmW, asmH));
        if (m <= 1) return TEX_SIZE;
        if (m <= 2) return TEX_SIZE;
        if (m <= 4) return Math.min(TEX_SIZE_MAX, 640);
        if (m <= 6) return Math.min(TEX_SIZE_MAX, 768);
        return TEX_SIZE_MAX;
    }

    public static ResourceLocation getTextureLocation(BlockPos source, SensorDisplayMode mode,
                                                      long dataGeneration) {
        return getTextureLocation(source, mode, dataGeneration, TEX_SIZE, true, PpiDetail.HIGH, null);
    }

    public static ResourceLocation getTextureLocation(BlockPos source, SensorDisplayMode mode,
                                                      long dataGeneration, int preferredSize,
                                                      boolean allowAnim) {
        return getTextureLocation(source, mode, dataGeneration, preferredSize, allowAnim, PpiDetail.HIGH, null);
    }

    /**
     * @param allowAnim 是否允许定时动画重绘（GUI 打开时 true；墙屏仅视锥内 true）
     * @param secondary 分屏第二源（可空）
     */
    public static ResourceLocation getTextureLocation(BlockPos source, SensorDisplayMode mode,
                                                      long dataGeneration, int preferredSize,
                                                      boolean allowAnim, PpiDetail lod,
                                                      BlockPos secondary) {
        return getTextureLocation(source, mode, dataGeneration, preferredSize, allowAnim, lod, secondary, null);
    }

    public static ResourceLocation getTextureLocation(BlockPos source, SensorDisplayMode mode,
                                                      long dataGeneration, int preferredSize,
                                                      boolean allowAnim, PpiDetail lod,
                                                      BlockPos secondary, BlockPos periscope) {
        PpiDetail detail = lod == null ? PpiDetail.HIGH : lod;
        PpiDetail.set(detail);
        int size = Math.max(64, Math.min(TEX_SIZE_MAX, detail.clampTexSize(preferredSize)));
        // THREAT 桌面按墙屏 master 独立贴图，不能只按雷达源共享（否则多船/多屏抢同一画布）
        String k = key(source, mode, size, detail);
        if (SensorDisplayPainters.hudGlass) {
            k = k + "_hud";
        }
        if (mode == SensorDisplayMode.THREAT) {
            BlockPos d = SensorDisplayPainters.displayOverride;
            if (d != null) {
                k = k + "_d" + d.getX() + "_" + d.getY() + "_" + d.getZ();
            } else {
                k = k + "_d0";
            }
        }
        if (mode == SensorDisplayMode.HELM) {
            BlockPos d = SensorDisplayPainters.displayOverride;
            if (d != null) {
                k = k + "_h" + d.getX() + "_" + d.getY() + "_" + d.getZ();
            } else {
                k = k + "_h0";
            }
        }
        Entry e = POOL.get(k);
        if (e == null) {
            evictIfNeeded();
            e = new Entry(k + "_" + (seq++), size);
            POOL.put(k, e);
        }
        long now = System.currentTimeMillis();
        e.lastUseMs = now;
        if (allowAnim) e.lastVisibleMs = now;

        boolean genChanged = e.paintedGeneration != dataGeneration;
        boolean visible = allowAnim || (now - e.lastVisibleMs) <= VISIBLE_TTL_MS;
        long interval = repaintIntervalMs(mode, source, periscope);
        boolean due = visible && interval > 0 && (now - e.lastPaintMs) >= interval;

        // 无传感器绑定时：PPI 可跳过重绘；THREAT 桌面仍需定时刷新（拖窗/仪表）
        if (source == null && periscope == null && mode != SensorDisplayMode.THREAT
                && mode != SensorDisplayMode.HELM
                && !SensorDisplayPainters.hudGlass
                && e.paintedGeneration >= 0 && !genChanged) {
            ensureRegistered(e);
            return e.location;
        }

        if (e.paintedGeneration < 0 || genChanged || due) {
            SensorDisplayPainters.secondaryOverride = secondary;
            SensorDisplayPainters.periscopeOverride = periscope;
            SensorDisplayPainters.activeModeOverride = mode;
            try {
                SensorDisplayPainters.paint(e.canvas, mode, source != null ? source : periscope);
            } finally {
                SensorDisplayPainters.secondaryOverride = null;
                SensorDisplayPainters.periscopeOverride = null;
            }
            e.canvas.upload();
            e.paintedGeneration = dataGeneration;
            e.lastPaintMs = now;
        }
        ensureRegistered(e);
        return e.location;
    }

    private static long repaintIntervalMs(SensorDisplayMode mode, BlockPos source, BlockPos peri) {
        if (source == null && !SensorDisplayPainters.hudGlass && mode != SensorDisplayMode.PERISCOPE
                && mode != SensorDisplayMode.LASER_POD
                && mode != SensorDisplayMode.THREAT
                && mode != SensorDisplayMode.HELM) return 0;
        return switch (mode) {
            case TRACKING -> {
                var f = SensorFeedCache.getTracking(source);
                if (f != null && f.lockedShipId != 0 && !f.echoComplete) yield ANIM_REPAINT_MS;
                yield 0;
            }
            case SONAR, SEARCH, AIRBORNE, AUTO, SPLIT -> ANIM_REPAINT_MS;
            case THREAT -> {
                BlockPos d = SensorDisplayPainters.displayOverride;
                if (ThreatDesktop.isInteracting(d)) yield 50;
                yield 200;
            }
            case HELM -> 200;
            case PERISCOPE -> PeriscopeFeedCapture.hasGpuFeed(peri)
                    ? (PeriscopeFeedCapture.isMirroringPeri(peri) ? 100 : 180)
                    : 280;
            case LASER_POD -> PeriscopeFeedCapture.hasGpuFeed(peri)
                    ? (PeriscopeFeedCapture.isMirroringPeri(peri) ? 100 : 180)
                    : 280;
            default -> 0;
        };
    }

    /**
     * 操作台 CRT 画布（PL-008 D4）。只在渲染线程调用。
     *
     * @param key        同一 key 共用一张贴图（同核心、同视频种类、同显示参数的 CRT 共用）
     * @param generation 数据代号；变了就重画
     * @param repaintMs  可见时的动画重画间隔（0 = 只按代号）
     * @param visible    在视锥内（不可见只保留上次画面，不重画）
     * @param painter    画到画布上（不负责 upload）
     */
    public static ResourceLocation crtTexture(String key, int w, int h, long generation, long repaintMs,
                                              boolean visible, java.util.function.Consumer<PixelCanvas> painter) {
        int cw = Math.max(16, Math.min(CRT_MAX_SIDE, w));
        int ch = Math.max(16, Math.min(CRT_MAX_SIDE, h));
        String k = key + "_" + cw + "x" + ch;
        Entry e = CRT_POOL.get(k);
        if (e == null) {
            evictCrtIfNeeded();
            e = new Entry(k + "_" + (seq++), cw, ch);
            CRT_POOL.put(k, e);
        }
        long now = System.currentTimeMillis();
        e.lastUseMs = now;
        if (visible) e.lastVisibleMs = now;
        boolean first = e.paintedGeneration < 0;
        boolean genChanged = e.paintedGeneration != generation;
        boolean due = visible && repaintMs > 0 && (now - e.lastPaintMs) >= repaintMs;
        rollCrtBucket(now);
        if (first || ((genChanged || due) && visible && takeCrtBudget(now))) {
            long t0 = System.nanoTime();
            painter.accept(e.canvas);
            e.canvas.upload();
            crtBucketNs += System.nanoTime() - t0;
            e.paintedGeneration = generation;
            e.lastPaintMs = now;
        }
        ensureRegistered(e);
        return e.location;
    }

    /** 当前 CRT 贴图数（诊断 / 测试）。 */
    public static int crtEntryCount() {
        return CRT_POOL.size();
    }

    private static void rollCrtBucket(long now) {
        long b = now / CRT_BUCKET_MS;
        if (b != crtBucket) {
            crtBucket = b;
            crtBucketPaints = 0;
            crtBucketNs = 0L;
        }
    }

    private static boolean takeCrtBudget(long now) {
        rollCrtBucket(now);
        if (crtBucketPaints >= CRT_PAINTS_PER_BUCKET || crtBucketNs >= CRT_BUDGET_NS) return false;
        crtBucketPaints++;
        return true;
    }

    static String crtSafe(String key) {
        StringBuilder sb = new StringBuilder(key.length());
        for (int i = 0; i < key.length(); i++) {
            char ch = Character.toLowerCase(key.charAt(i));
            sb.append((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9') || ch == '_' || ch == '.' ? ch : '_');
        }
        return sb.toString();
    }

    private static void evictCrtIfNeeded() {
        Minecraft mc = Minecraft.getInstance();
        while (CRT_POOL.size() >= CRT_MAX_ENTRIES) {
            Iterator<Map.Entry<String, Entry>> it = CRT_POOL.entrySet().iterator();
            if (!it.hasNext()) break;
            Entry e = it.next().getValue();
            if (e.registered && mc != null && mc.getTextureManager() != null) {
                mc.getTextureManager().release(e.location);
            }
            e.canvas.close();
            it.remove();
        }
    }

    private static void ensureRegistered(Entry e) {
        if (e.registered) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getTextureManager() == null) return;
        mc.getTextureManager().register(e.location, e.canvas.texture());
        e.registered = true;
    }

    private static void evictIfNeeded() {
        Minecraft mc = Minecraft.getInstance();
        while (POOL.size() >= MAX_ENTRIES) {
            Iterator<Map.Entry<String, Entry>> it = POOL.entrySet().iterator();
            if (!it.hasNext()) break;
            Map.Entry<String, Entry> oldest = it.next();
            Entry e = oldest.getValue();
            if (e.registered && mc != null && mc.getTextureManager() != null) {
                mc.getTextureManager().release(e.location);
            }
            e.canvas.close();
            it.remove();
        }
    }

    /** 断线/退档时由 ClientDisconnectGuard 调用：释放全部 GPU 贴图（须在渲染线程）。 */
    public static void clearAll() {
        if (!RenderSystem.isOnRenderThread()) {
            RenderSystem.recordRenderCall(DisplayTexturePool::clearAll);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        for (Entry e : POOL.values()) {
            if (e.registered && mc != null && mc.getTextureManager() != null) {
                mc.getTextureManager().release(e.location);
            }
            e.canvas.close();
        }
        POOL.clear();
        for (Entry e : CRT_POOL.values()) {
            if (e.registered && mc != null && mc.getTextureManager() != null) {
                mc.getTextureManager().release(e.location);
            }
            e.canvas.close();
        }
        CRT_POOL.clear();
    }
}
