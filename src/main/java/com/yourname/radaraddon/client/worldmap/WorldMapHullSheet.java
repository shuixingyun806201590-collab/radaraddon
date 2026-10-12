package com.yourname.radaraddon.client.worldmap;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.client.GuiShaderSafeMesh;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * GPS 上每艘船一张柱顶贴图，机载面板和全屏/界面地图共用。快照、缩放或转向挪过约 1 像素才重烤。
 * 重烤写进新图，完成前仍贴上一张完整图。平时每帧只 blit 船体和影子。
 * 独立顶层类，禁止内部类型。
 */
public final class WorldMapHullSheet {

    private static final int MAX_SLOTS = 48;
    private static final int MAX_TEX = 1024;
    private static final int FRESH_PER_PASS = 6;
    private static final Map<Long, WorldMapHullSlot> SLOTS = new LinkedHashMap<>();
    private static int rebakesLeft;
    private static int freshLeft = FRESH_PER_PASS;

    private WorldMapHullSheet() {}

    public static void beginPass() {
        rebakesLeft = 1;
        freshLeft = FRESH_PER_PASS;
    }

    public static void clear() {
        for (WorldMapHullSlot slot : SLOTS.values()) release(slot);
        SLOTS.clear();
    }

    public static boolean draw(GuiGraphics g, long shipId, Object ship,
                               int[] sx, int[] sy, int[] sz, int[] rgb,
                               int n, int step, int fp, long tick,
                               WorldMapView view, int mapX, int mapY, int mapW, int mapH,
                               double ox, double oz) {
        if (g == null || ship == null || view == null || sx == null || sy == null || sz == null || rgb == null) {
            return false;
        }
        if (n < 1 || step < 1) return false;
        WorldMapShips.Xform xf = WorldMapShips.Xform.bind(ship);
        if (xf == null) return false;
        WorldMapHullSlot slot = SLOTS.get(shipId);
        boolean fresh = slot == null || slot.tex == null;
        if (fresh || stale(slot, xf, view, fp, tick, n, step)) {
            boolean allow = fresh ? freshLeft > 0 : rebakesLeft > 0;
            if (allow) {
                if (fresh) freshLeft--;
                else rebakesLeft--;
                WorldMapHullSlot neo = bake(shipId, xf, sx, sy, sz, rgb, n, step, fp, tick, view.pxPerBlock);
                if (neo != null) {
                    release(slot);
                    try {
                        Minecraft.getInstance().getTextureManager().register(neo.loc, neo.tex);
                        neo.registered = true;
                    } catch (Throwable t) {
                        release(neo);
                        neo = null;
                    }
                    if (neo != null) {
                        SLOTS.put(shipId, neo);
                        evict(shipId);
                        slot = neo;
                    }
                }
            }
        }
        if (slot == null || slot.tex == null || slot.loc == null || !slot.registered) return false;
        slot.lastUse = System.nanoTime();
        double[] p = new double[3];
        double dx = 0;
        double dz = 0;
        if (xf.apply(slot.aSx, slot.aSy, slot.aSz, p)) {
            dx = p[0] - slot.awx;
            dz = p[2] - slot.awz;
        }
        float dw = (float) (slot.tw * view.pxPerBlock / slot.bakedPx);
        float dh = (float) (slot.th * view.pxPerBlock / slot.bakedPx);
        if (!(dw > 0.5f) || !(dh > 0.5f) || dw > 4096f || dh > 4096f) return false;
        float[] at = new float[2];
        float[] sh = new float[2];
        view.worldToScreenF(slot.originX + dx, slot.originZ + dz, mapX, mapY, mapW, mapH, at);
        view.worldToScreenF(slot.originX + dx + ox, slot.originZ + dz + oz, mapX, mapY, mapW, mapH, sh);
        GuiShaderSafeMesh.blitTint(g, slot.loc, sh[0], sh[1], dw, dh, 0f, 0f, 1f, 1f, 0.02f, 0.03f, 0.02f, 0.38f);
        GuiShaderSafeMesh.blitTint(g, slot.loc, at[0], at[1], dw, dh, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 1f);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        return true;
    }

    private static boolean stale(WorldMapHullSlot slot, WorldMapShips.Xform xf, WorldMapView view,
                                 int fp, long tick, int n, int step) {
        if (slot.tex == null || slot.bakedPx <= 1.0e-6) return true;
        if (slot.fp != fp || slot.tick != tick || slot.n != n || slot.step != step) return true;
        double blocks = Math.max(slot.tw, slot.th) / slot.bakedPx;
        if (Math.abs(view.pxPerBlock - slot.bakedPx) * blocks > 1.0) return true;
        double[] p = new double[3];
        if (!xf.apply(slot.aSx, slot.aSy, slot.aSz, p)) return true;
        double dx = p[0] - slot.awx;
        double dz = p[2] - slot.awz;
        if (!xf.apply(slot.bSx, slot.bSy, slot.bSz, p)) return true;
        double err = Math.hypot((p[0] - slot.bwx) - dx, (p[2] - slot.bwz) - dz);
        if (!xf.apply(slot.cSx, slot.cSy, slot.cSz, p)) return true;
        err = Math.max(err, Math.hypot((p[0] - slot.cwx) - dx, (p[2] - slot.cwz) - dz));
        return err * view.pxPerBlock > 1.25;
    }

    private static WorldMapHullSlot bake(long shipId, WorldMapShips.Xform xf,
                                         int[] sx, int[] sy, int[] sz, int[] rgb,
                                         int n, int step, int fp, long tick, double pxPerBlock) {
        if (pxPerBlock < 1.0e-4) return null;
        NativeImage img = null;
        DynamicTexture tex = null;
        try {
            HashMap<Long, Integer> grid = new HashMap<>(Math.max(16, n * 2));
            double[] tmp = new double[3];
            int minSx = Integer.MAX_VALUE;
            int maxSx = Integer.MIN_VALUE;
            int minSz = Integer.MAX_VALUE;
            int maxSz = Integer.MIN_VALUE;
            long ySum = 0L;
            int yCount = 0;
            for (int i = 0; i < n; i++) {
                if (!xf.apply(sx[i] + 0.5, sy[i] + 0.5, sz[i] + 0.5, tmp)) continue;
                int wx = Mth.floor(tmp[0]);
                int wz = Mth.floor(tmp[2]);
                int yy = Mth.floor(tmp[1]);
                long key = pack(wx, wz);
                Integer old = grid.get(key);
                if (old == null || yy > old) grid.put(key, yy);
                if (sx[i] < minSx) minSx = sx[i];
                if (sx[i] > maxSx) maxSx = sx[i];
                if (sz[i] < minSz) minSz = sz[i];
                if (sz[i] > maxSz) maxSz = sz[i];
                ySum += sy[i];
                yCount++;
            }
            if (yCount == 0) return null;
            int midY = (int) (ySum / yCount);
            double[] bounds = new double[] {
                    Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY,
                    Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY
            };
            double pad = step * 0.08;
            for (int i = 0; i < n; i++) {
                double yb = sy[i] + 0.5;
                double x0 = sx[i] - pad;
                double z0 = sz[i] - pad;
                double x1 = sx[i] + step + pad;
                double z1 = sz[i] + step + pad;
                include(xf, x0, yb, z0, tmp, bounds);
                include(xf, x1, yb, z0, tmp, bounds);
                include(xf, x1, yb, z1, tmp, bounds);
                include(xf, x0, yb, z1, tmp, bounds);
            }
            double spanX = bounds[2] - bounds[0];
            double spanZ = bounds[3] - bounds[1];
            if (!(spanX > 0.0) || !(spanZ > 0.0) || !Double.isFinite(spanX) || !Double.isFinite(spanZ)) return null;
            double texPx = pxPerBlock;
            int tw = texSize(spanX, texPx);
            int th = texSize(spanZ, texPx);
            while ((tw > MAX_TEX || th > MAX_TEX) && texPx > 0.02) {
                texPx *= 0.5;
                tw = texSize(spanX, texPx);
                th = texSize(spanZ, texPx);
            }
            if (tw < 1 || th < 1 || tw > MAX_TEX || th > MAX_TEX) return null;
            img = new NativeImage(NativeImage.Format.RGBA, tw, th, true);
            int[] height = new int[tw * th];
            java.util.Arrays.fill(height, Integer.MIN_VALUE);
            double originX = bounds[0] - 1.0 / texPx;
            double originZ = bounds[1] - 1.0 / texPx;
            int painted = 0;
            double[] a = new double[3];
            double[] b = new double[3];
            double[] c = new double[3];
            double[] d = new double[3];
            for (int i = 0; i < n; i++) {
                double yb = sy[i] + 0.5;
                double x0 = sx[i] - pad;
                double z0 = sz[i] - pad;
                double x1 = sx[i] + step + pad;
                double z1 = sz[i] + step + pad;
                if (!xf.apply(x0, yb, z0, a)) continue;
                if (!xf.apply(x1, yb, z0, b)) continue;
                if (!xf.apply(x1, yb, z1, c)) continue;
                if (!xf.apply(x0, yb, z1, d)) continue;
                int col = rgb[i];
                float shade = 1f;
                int yTop = sy[i];
                if (xf.apply(sx[i] + 0.5, sy[i] + 0.5, sz[i] + 0.5, tmp)) {
                    int wx = Mth.floor(tmp[0]);
                    int wz = Mth.floor(tmp[2]);
                    int yy = Mth.floor(tmp[1]);
                    yTop = yy;
                    int nH = grid.getOrDefault(pack(wx, wz - 1), yy);
                    int wH = grid.getOrDefault(pack(wx - 1, wz), yy);
                    float slope = (yy - nH) * 0.10f + (yy - wH) * 0.04f;
                    float drop = 0f;
                    int dn = nH - yy;
                    if (dn >= 2) drop = Mth.clamp(dn * 0.05f, 0f, 0.32f);
                    shade = Mth.clamp(0.94f + slope - drop, 0.62f, 1.10f);
                }
                int cr = Mth.clamp((int) (((col >>> 16) & 0xFF) * shade), 0, 255);
                int cg = Mth.clamp((int) (((col >>> 8) & 0xFF) * shade), 0, 255);
                int cb = Mth.clamp((int) ((col & 0xFF) * shade), 0, 255);
                int abgr = (0xFF << 24) | (cb << 16) | (cg << 8) | cr;
                float ax = (float) ((a[0] - originX) * texPx);
                float az = (float) ((a[2] - originZ) * texPx);
                float bx = (float) ((b[0] - originX) * texPx);
                float bz = (float) ((b[2] - originZ) * texPx);
                float cx = (float) ((c[0] - originX) * texPx);
                float cz = (float) ((c[2] - originZ) * texPx);
                float dxp = (float) ((d[0] - originX) * texPx);
                float dzp = (float) ((d[2] - originZ) * texPx);
                painted += fillTri(img, height, tw, th, ax, az, bx, bz, cx, cz, abgr, yTop);
                painted += fillTri(img, height, tw, th, ax, az, cx, cz, dxp, dzp, abgr, yTop);
            }
            if (painted <= 0) {
                img.close();
                img = null;
                return null;
            }
            tex = new DynamicTexture(img);
            img = null;
            DynamicTexture uploading = tex;
            ShaderPipelineCompat.aroundTextureUpload(uploading::upload);
            WorldMapHullSlot slot = new WorldMapHullSlot();
            slot.tex = tex;
            tex = null;
            slot.loc = new ResourceLocation("radaraddon", "hudhull/" + Long.toUnsignedString(shipId));
            slot.tw = tw;
            slot.th = th;
            slot.originX = originX;
            slot.originZ = originZ;
            slot.bakedPx = texPx;
            slot.fp = fp;
            slot.tick = tick;
            slot.n = n;
            slot.step = step;
            slot.aSx = minSx;
            slot.aSy = midY;
            slot.aSz = minSz;
            slot.bSx = maxSx + step;
            slot.bSy = midY;
            slot.bSz = minSz;
            slot.cSx = minSx;
            slot.cSy = midY;
            slot.cSz = maxSz + step;
            if (!place(xf, slot, tmp)) {
                release(slot);
                return null;
            }
            slot.lastUse = System.nanoTime();
            return slot;
        } catch (Throwable t) {
            if (tex != null) tex.close();
            else if (img != null) img.close();
            return null;
        }
    }

    private static boolean place(WorldMapShips.Xform xf, WorldMapHullSlot slot, double[] tmp) {
        if (!xf.apply(slot.aSx, slot.aSy, slot.aSz, tmp)) return false;
        slot.awx = tmp[0];
        slot.awz = tmp[2];
        if (!xf.apply(slot.bSx, slot.bSy, slot.bSz, tmp)) return false;
        slot.bwx = tmp[0];
        slot.bwz = tmp[2];
        if (!xf.apply(slot.cSx, slot.cSy, slot.cSz, tmp)) return false;
        slot.cwx = tmp[0];
        slot.cwz = tmp[2];
        return Double.isFinite(slot.awx) && Double.isFinite(slot.bwx) && Double.isFinite(slot.cwx);
    }

    private static int texSize(double span, double texPx) {
        return (int) Math.ceil(span * texPx) + 2;
    }

    private static void include(WorldMapShips.Xform xf, double x, double y, double z, double[] tmp, double[] bounds) {
        if (!xf.apply(x, y, z, tmp)) return;
        if (tmp[0] < bounds[0]) bounds[0] = tmp[0];
        if (tmp[2] < bounds[1]) bounds[1] = tmp[2];
        if (tmp[0] > bounds[2]) bounds[2] = tmp[0];
        if (tmp[2] > bounds[3]) bounds[3] = tmp[2];
    }

    private static int fillTri(NativeImage img, int[] height, int tw, int th,
                               float x0, float y0, float x1, float y1, float x2, float y2,
                               int abgr, int yTop) {
        int minX = Math.max(0, (int) Math.floor(Math.min(x0, Math.min(x1, x2))));
        int maxX = Math.min(tw - 1, (int) Math.ceil(Math.max(x0, Math.max(x1, x2))));
        int minY = Math.max(0, (int) Math.floor(Math.min(y0, Math.min(y1, y2))));
        int maxY = Math.min(th - 1, (int) Math.ceil(Math.max(y0, Math.max(y1, y2))));
        if (minX > maxX || minY > maxY) return 0;
        float area = edge(x0, y0, x1, y1, x2, y2);
        int wrote = 0;
        if (Math.abs(area) < 0.35f) {
            int px = Math.round((x0 + x1 + x2) / 3f);
            int py = Math.round((y0 + y1 + y2) / 3f);
            if (px >= 0 && py >= 0 && px < tw && py < th) {
                int idx = py * tw + px;
                if (yTop >= height[idx]) {
                    height[idx] = yTop;
                    img.setPixelRGBA(px, py, abgr);
                    wrote = 1;
                }
            }
            return wrote;
        }
        boolean pos = area > 0f;
        for (int py = minY; py <= maxY; py++) {
            float yy = py + 0.5f;
            int row = py * tw;
            for (int px = minX; px <= maxX; px++) {
                float xx = px + 0.5f;
                float w0 = edge(x1, y1, x2, y2, xx, yy);
                float w1 = edge(x2, y2, x0, y0, xx, yy);
                float w2 = edge(x0, y0, x1, y1, xx, yy);
                boolean hit = pos ? (w0 >= 0f && w1 >= 0f && w2 >= 0f) : (w0 <= 0f && w1 <= 0f && w2 <= 0f);
                if (!hit) continue;
                int idx = row + px;
                if (yTop < height[idx]) continue;
                height[idx] = yTop;
                img.setPixelRGBA(px, py, abgr);
                wrote++;
            }
        }
        return wrote;
    }

    private static float edge(float ax, float ay, float bx, float by, float px, float py) {
        return (px - ax) * (by - ay) - (py - ay) * (bx - ax);
    }

    private static long pack(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }

    private static void evict(long keep) {
        while (SLOTS.size() > MAX_SLOTS) {
            long oldestId = 0L;
            long oldest = Long.MAX_VALUE;
            boolean found = false;
            for (Map.Entry<Long, WorldMapHullSlot> e : SLOTS.entrySet()) {
                if (e.getKey() == keep) continue;
                long use = e.getValue().lastUse;
                if (use < oldest) {
                    oldest = use;
                    oldestId = e.getKey();
                    found = true;
                }
            }
            if (!found) return;
            release(SLOTS.remove(oldestId));
        }
    }

    private static void release(WorldMapHullSlot slot) {
        if (slot == null) return;
        try {
            if (slot.registered && slot.loc != null) {
                Minecraft.getInstance().getTextureManager().release(slot.loc);
            }
        } catch (Throwable ignored) {
        }
        slot.registered = false;
        try {
            if (slot.tex != null) slot.tex.close();
        } catch (Throwable ignored) {
        }
        slot.tex = null;
    }
}

/** 一艘船的烤图。顶层类，不嵌在事件或界面里。 */
final class WorldMapHullSlot {
    DynamicTexture tex;
    ResourceLocation loc;
    boolean registered;
    int tw;
    int th;
    double originX;
    double originZ;
    double bakedPx;
    int fp;
    int step;
    int n;
    long tick;
    double aSx, aSy, aSz;
    double bSx, bSy, bSz;
    double cSx, cSy, cSz;
    double awx, awz;
    double bwx, bwz;
    double cwx, cwz;
    long lastUse;
}
