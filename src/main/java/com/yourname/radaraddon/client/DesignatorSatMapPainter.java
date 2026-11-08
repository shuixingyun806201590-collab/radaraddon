package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarSeaMask;
import com.yourname.radaraddon.block.entity.CoordinateDesignatorBlockEntity;
import com.yourname.radaraddon.block.entity.DesignatorTarget;
import com.yourname.radaraddon.client.display.DesignatorFeedCapture;
import com.yourname.radaraddon.client.display.OptClientSettings;
import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * 一体式战术图：卫星地形底图 + 雷达距离环/目标叠加（同一画布）。
 */
public final class DesignatorSatMapPainter {

    private static final int GRID = 56;
    private static int[][] cache;
    private static long cacheKey;
    private static long lastRefreshMs;
    private static int[][] previewCache;
    private static long previewCacheKey;
    private static long previewRefreshMs;

    private DesignatorSatMapPainter() {}

    /**
     * @param circular  true=圆形雷达盘（地形裁圆）；false=方形
     */
    public static void drawIntegrated(GuiGraphics g, Font font, int x, int y, int size,
                                      Vec3 origin,
                                      List<DesignatorTarget> targets,
                                      long designatedShipId, Vec3 designatedPos, boolean manual,
                                      double rangeMeters, boolean circular,
                                      int mouseX, int mouseY) {
        drawIntegrated(g, font, x, y, size, origin, targets, designatedShipId, designatedPos, manual,
                rangeMeters, circular, mouseX, mouseY, false);
    }

    private static void drawIntegrated(GuiGraphics g, Font font, int x, int y, int size,
                                      Vec3 origin,
                                      List<DesignatorTarget> targets,
                                      long designatedShipId, Vec3 designatedPos, boolean manual,
                                      double rangeMeters, boolean circular,
                                      int mouseX, int mouseY, boolean previewSlot) {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;

        RadarGuiTheme.drawScopeWellClean(g, x, y, size);
        if (level == null) {
            g.drawCenteredString(font, "NO WORLD", x + size / 2, y + size / 2, RadarGuiTheme.C_WARN);
            return;
        }

        ensureCache(level, origin, rangeMeters, previewSlot);

        int cx = x + size / 2;
        int cy = y + size / 2;
        int r = size / 2 - 2;
        int cellPx = Math.max(1, (size - 4) / GRID);
        int mapPx = cellPx * GRID;
        int ox = x + (size - mapPx) / 2;
        int oy = y + (size - mapPx) / 2;
        int[][] tiles = previewSlot ? previewCache : cache;

        if (tiles != null) {
            int cr2 = r * r;
            for (int gy = 0; gy < GRID; gy++) {
                for (int gx = 0; gx < GRID; gx++) {
                    int px = ox + gx * cellPx;
                    int py = oy + gy * cellPx;
                    int mx = px + cellPx / 2;
                    int my = py + cellPx / 2;
                    if (circular) {
                        int dx = mx - cx, dy = my - cy;
                        if (dx * dx + dy * dy > cr2) continue;
                    }
                    g.fill(px, py, px + cellPx, py + cellPx, tiles[gx][gy]);
                }
            }
        }

        if (circular) {
            RadarGuiTheme.drawCircleThick(g, cx, cy, r, 0x66000000);
        }

        for (int ring : new int[]{100, 200, 300, 400, 500}) {
            if (ring > rangeMeters) continue;
            int rr = (int) (ring / rangeMeters * r);
            if (rr <= 0 || rr >= r) continue;
            int col = ring == 500 ? 0x9900E8FF : (ring % 200 == 0 ? 0x5500E8FF : 0x3000E8FF);
            RadarGuiTheme.drawCircle(g, cx, cy, rr, col);
            if (!previewSlot && (ring == 200 || ring == 400)) {
                g.drawString(font, ring + "m", cx + 3, cy - rr - 1, 0x8800C8E0, false);
            }
        }
        RadarGuiTheme.drawCircleThick(g, cx, cy, r, 0xBB00E8FF);

        g.fill(cx - 1, cy - r + 6, cx + 2, cy + r - 6, 0x3300E8FF);
        g.fill(cx - r + 6, cy - 1, cx + r - 6, cy + 2, 0x3300E8FF);
        g.fill(cx - 3, cy - 3, cx + 4, cy + 4, 0xFF0A1820);
        g.fill(cx - 2, cy - 2, cx + 3, cy + 3, RadarGuiTheme.C_ACCENT);
        if (!previewSlot) {
            g.drawString(font, "N", cx - 3, cy - r + 6, RadarGuiTheme.C_ACCENT, false);
        }

        if (targets != null) {
            for (var t : targets) {
                int[] p = worldToPx(cx, cy, r, origin, t.pos().x, t.pos().z, rangeMeters, circular);
                if (p == null) continue;
                boolean lock = t.shipId() == designatedShipId;
                int half = Math.max(2, Math.min(4, (int) (t.maxDim() / 14)));
                int col = lock ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_WARN;
                RadarGuiTheme.drawDiamond(g, p[0], p[1], half, col);
                if (lock) {
                    RadarGuiTheme.drawCornerBox(g, p[0], p[1], half * 2 + 12, 5, 2, col);
                    if (!previewSlot) {
                        RadarGuiTheme.drawDashedLine(g, cx, cy, p[0], p[1], col, 5, 3);
                    }
                }
            }
        }

        if (manual && designatedPos != null && designatedPos.lengthSqr() > 0) {
            int[] p = worldToPx(cx, cy, r, origin, designatedPos.x, designatedPos.z, rangeMeters, circular);
            if (p != null) {
                RadarGuiTheme.drawDiamond(g, p[0], p[1], previewSlot ? 4 : 5, RadarGuiTheme.C_ACCENT);
                RadarGuiTheme.drawCornerBox(g, p[0], p[1], previewSlot ? 14 : 20, 6, 2, RadarGuiTheme.C_ACCENT);
                if (!previewSlot) {
                    RadarGuiTheme.drawDashedLine(g, cx, cy, p[0], p[1], RadarGuiTheme.C_ACCENT, 5, 3);
                }
            }
        }

        if (!previewSlot && mouseX >= x && mouseX <= x + size && mouseY >= y && mouseY <= y + size) {
            double dist = Math.hypot(mouseX - cx, mouseY - cy);
            if (!circular || dist <= r) {
                RadarGuiTheme.drawDashedLine(g, cx, cy, mouseX, mouseY, 0x8800E8FF, 4, 3);
                RadarGuiTheme.drawDiamond(g, mouseX, mouseY, 3, RadarGuiTheme.C_AMBER);
                double wx = origin.x + ((mouseX - cx) / (double) r) * rangeMeters;
                double wz = origin.z + ((mouseY - cy) / (double) r) * rangeMeters;
                String tip = String.format("X=%.0f  Z=%.0f", wx, wz);
                int tw = font.width(tip);
                int tipX = Math.min(mouseX + 10, x + size - tw - 6);
                int tipY = Math.max(y + 14, mouseY - 14);
                g.fill(tipX - 2, tipY - 2, tipX + tw + 4, tipY + 11, 0xEE061018);
                RadarGuiTheme.drawBorder(g, tipX - 2, tipY - 2, tw + 6, 13, 0x6600E8FF);
                g.drawString(font, tip, tipX, tipY, RadarGuiTheme.C_AMBER, false);
            }
        }

        if (!previewSlot) {
            g.drawString(font, "SCOPE+SAT", x + 6, y + 4, RadarGuiTheme.C_ACCENT, false);
            g.drawString(font, (int) rangeMeters + "m", x + size - 30, y + 4, RadarGuiTheme.C_MUTED, false);
        }
    }

    /**
     * 锁定目标后的右侧小窗：目标上方的实时俯视画面。
     */
    public static void drawTargetPreview(GuiGraphics g, Font font, int x, int y, int w, int h,
                                         Vec3 focus, Vec3 selfOrigin,
                                         List<DesignatorTarget> targets,
                                         long designatedShipId, boolean manual, Vec3 designatedPos) {
        g.fillGradient(x, y, x + w, y + h, 0xFF061018, 0xFF0A1C28);
        RadarGuiTheme.drawBorder(g, x, y, w, h, 0x882A90A8);
        g.fill(x, y, x + 3, y + h, RadarGuiTheme.C_ACCENT);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x6600E8FF);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0x4400E8FF);

        String title = manual ? "FEED · MANUAL" : "FEED · LOCK";
        g.drawString(font, title, x + 6, y + 4, RadarGuiTheme.C_ACCENT, false);
        g.drawString(font, "RTS", x + w - 22, y + 4, RadarGuiTheme.C_MUTED, false);

        int inset = 14;
        int mapY = y + inset;
        int mapH = h - inset - 28;
        int mapSize = Math.min(w - 8, Math.max(48, mapH));
        int mapX = x + (w - mapSize) / 2;

        RadarGuiTheme.drawBorder(g, mapX - 2, mapY - 2, mapSize + 4, mapSize + 4, 0x5500E8FF);
        g.fill(mapX, mapY, mapX + mapSize, mapY + mapSize, 0xFF020810);

        boolean livePreview = ShaderPipelineCompat.packInUse()
                && OptClientSettings.quality() != OptClientSettings.Quality.OFF;
        if (livePreview) DesignatorFeedCapture.request(focus);
        if (livePreview && DesignatorFeedCapture.hasFrame()) {
            DesignatorFeedCapture.draw(g, mapX, mapY, mapSize, mapSize);
        } else {
            double range = selfOrigin != null ? Math.max(400.0, focus.distanceTo(selfOrigin) * 1.4) : 800.0;
            drawIntegrated(g, font, mapX, mapY, mapSize, focus, targets, designatedShipId, designatedPos,
                    manual, Math.min(4000.0, range), false, Integer.MIN_VALUE, Integer.MIN_VALUE, true);
        }

        // 准星叠层
        int cx = mapX + mapSize / 2;
        int cy = mapY + mapSize / 2;
        g.fill(cx - 12, cy, cx + 13, cy + 1, 0xAAFFFFFF);
        g.fill(cx, cy - 10, cx + 1, cy + 11, 0xAAFFFFFF);
        RadarGuiTheme.drawCornerBox(g, cx, cy, Math.min(40, mapSize / 3), 8, 2, RadarGuiTheme.C_ACCENT);

        g.fill(mapX + 2, mapY + 2, mapX + 78, mapY + 12, 0xCC061018);
        g.drawString(font, "CAM Y+" + DesignatorFeedCapture.cameraAltitude(), mapX + 4, mapY + 3, RadarGuiTheme.C_MUTED, false);

        String xyz = String.format("X=%.0f Z=%.0f", focus.x, focus.z);
        g.drawString(font, xyz, x + 6, y + h - 22, RadarGuiTheme.C_GREEN, false);
        if (selfOrigin != null) {
            double d = focus.distanceTo(selfOrigin);
            g.drawString(font, String.format("斜距 %.0fm", d), x + 6, y + h - 12, RadarGuiTheme.C_MUTED, false);
        }
    }

    public static Vec3 clickToWorld(int mapX, int mapY, int size, Vec3 origin, double rangeMeters,
                                    double mouseX, double mouseY, double heightY, boolean circular) {
        int cx = mapX + size / 2;
        int cy = mapY + size / 2;
        int r = size / 2 - 2;
        double dx = mouseX - cx;
        double dy = mouseY - cy;
        double dist = Math.hypot(dx, dy);
        if (circular && dist > r) return null;
        if (!circular && (mouseX < mapX || mouseY < mapY || mouseX > mapX + size || mouseY > mapY + size)) return null;
        double wx = origin.x + (dx / r) * rangeMeters;
        double wz = origin.z + (dy / r) * rangeMeters;
        if (Math.hypot(wx - origin.x, wz - origin.z) > rangeMeters) return null;
        return new Vec3(wx, heightY, wz);
    }

    private static int[] worldToPx(int cx, int cy, int r, Vec3 origin, double wx, double wz,
                                   double range, boolean circular) {
        double dx = wx - origin.x;
        double dz = wz - origin.z;
        double dist = Math.hypot(dx, dz);
        if (dist > range * 1.02) return null;
        int px = cx + (int) ((dx / range) * r);
        int py = cy + (int) ((dz / range) * r);
        if (circular && Math.hypot(px - cx, py - cy) > r) return null;
        return new int[]{px, py};
    }

    private static void ensureCache(Level level, Vec3 origin, double rangeMeters, boolean preview) {
        long key = (Math.round(origin.x / 4) << 32) ^ Math.round(origin.z / 4) ^ ((long) rangeMeters << 12);
        long now = System.currentTimeMillis();
        if (preview) {
            if (previewCache != null && key == previewCacheKey && now - previewRefreshMs < 700) return;
            previewCacheKey = key;
            previewRefreshMs = now;
            if (previewCache == null) previewCache = new int[GRID][GRID];
            fillCache(level, origin, rangeMeters, previewCache);
        } else {
            if (cache != null && key == cacheKey && now - lastRefreshMs < 700) return;
            cacheKey = key;
            lastRefreshMs = now;
            if (cache == null) cache = new int[GRID][GRID];
            fillCache(level, origin, rangeMeters, cache);
        }
    }

    private static void fillCache(Level level, Vec3 origin, double rangeMeters, int[][] dest) {
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        double cell = (rangeMeters * 2.0) / GRID;
        for (int gy = 0; gy < GRID; gy++) {
            for (int gx = 0; gx < GRID; gx++) {
                double wx = origin.x + (gx - GRID / 2.0 + 0.5) * cell;
                double wz = origin.z + (gy - GRID / 2.0 + 0.5) * cell;
                dest[gx][gy] = sampleTerrain(level, mp, wx, origin.y, wz);
            }
        }
    }

    private static int sampleTerrain(Level level, BlockPos.MutableBlockPos mp,
                                     double wx, double refY, double wz) {
        int x = Mth.floor(wx);
        int z = Mth.floor(wz);
        int y = Mth.floor(refY);
        for (int dy = 10; dy >= -14; dy--) {
            mp.set(x, y + dy, z);
            if (!level.hasChunkAt(mp)) return 0xFF0A1820;
            BlockState st = level.getBlockState(mp);
            if (st.isAir()) continue;
            if (st.getFluidState().is(FluidTags.WATER)) return 0xFF184868;
            MapColor mc = st.getMapColor(level, mp);
            if (mc == MapColor.NONE) continue;
            int rgb = mc.col;
            int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
            r = r * 2 / 5;
            g = Math.min(255, g * 3 / 5 + 20);
            b = b * 2 / 5;
            return 0xFF000000 | (r << 16) | (g << 8) | b;
        }
        int sea = RadarSeaMask.seaLevelAt(level, wx, wz);
        return refY < sea - 2 ? 0xFF102838 : 0xFF1A2820;
    }

    // 兼容旧调用
    public static void draw(GuiGraphics g, Font font, int x, int y, int size,
                            Vec3 origin, List<DesignatorTarget> targets,
                            long designatedShipId, Vec3 designatedPos, boolean manual,
                            double rangeMeters) {
        drawIntegrated(g, font, x, y, size, origin, targets, designatedShipId, designatedPos, manual,
                rangeMeters, false, Integer.MIN_VALUE, Integer.MIN_VALUE);
    }

    public static Vec3 clickToWorld(int mapX, int mapY, int size, Vec3 origin, double rangeMeters,
                                    double mouseX, double mouseY, double heightY) {
        return clickToWorld(mapX, mapY, size, origin, rangeMeters, mouseX, mouseY, heightY, false);
    }
}
