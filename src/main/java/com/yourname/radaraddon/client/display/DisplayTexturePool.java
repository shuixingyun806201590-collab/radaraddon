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
 * </ul>
 */
public final class DisplayTexturePool {

    public static final int TEX_SIZE = 512;
    public static final int TEX_SIZE_MAX = 1024;
    private static final int MAX_ENTRIES = 16;
    private static final long ANIM_REPAINT_MS = 100;
    private static final long VISIBLE_TTL_MS = 400;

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
    }

    private static final LinkedHashMap<String, Entry> POOL = new LinkedHashMap<>(16, 0.75f, true);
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
    }
}
