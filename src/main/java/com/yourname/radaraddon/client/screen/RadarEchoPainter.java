package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.vs2.ShipEchoProjector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;

/**
 * 火控回波：真实占用投影 + 滚轮缩放；SIDE 横向略拉长；蓝区内条形雪花。
 */
public final class RadarEchoPainter {

    public enum ViewMode { SIDE, TOP }

    public static final float ZOOM_MIN = 0.5f;
    public static final float ZOOM_MAX = 3.0f;
    public static final float ZOOM_DEFAULT = 1.0f;
    /** SIDE 轻微横向夸张；主比例已由真实米制决定 */
    private static final float SIDE_STRETCH_X = 1.2f;

    private RadarEchoPainter() {}

    public static void paint(GuiGraphics g, Font font, int x, int y, int w, int h,
                             long shipId, double dx, double dy, double dz,
                             double distance, Vec3 vel, boolean virtual,
                             ViewMode view, boolean preview, float buildProgress, boolean burnThrough,
                             boolean linkDegraded,
                             byte[] echoSide, byte[] echoTop, int echoW, int echoH,
                             boolean echoComplete, float echoProgress,
                             float zoom) {
        RadarGuiTheme.drawInsetPanel(g, x, y, w, h);
        // 磷光扫描线底
        for (int sy = y + 2; sy < y + h - 2; sy += 3) {
            g.fill(x + 2, sy, x + w - 2, sy + 1, 0x123CFF6A);
        }

        if (shipId == 0) {
            RadarGuiTheme.drawEmptyPlaceholder(g, font, x, y, w, h, "NO LOCK");
            g.drawCenteredString(font, "SELECT QUEUE TARGET", x + w / 2, y + h / 2 + 14, RadarGuiTheme.C_MUTED);
            return;
        }

        if (virtual) {
            paintPointTarget(g, font, x, y, w, h, shipId, distance, preview);
            return;
        }

        double length = Math.max(dx, dz);
        double height = Math.max(1.0, dy);
        double beam = Math.min(dx, dz);
        if (length < 1) length = 28;
        if (beam < 1) beam = 12;
        if (dx <= 0 && dy <= 0 && dz <= 0) {
            length = 40;
            height = 12;
            beam = 14;
        }

        float z = Math.max(ZOOM_MIN, Math.min(ZOOM_MAX, zoom));
        int footer = 22;
        int availW = Math.max(16, w - 16);
        int availH = Math.max(16, h - footer - 14);
        int originYBase = y + 8;
        int clipX0 = x + 6;
        int clipY0 = y + 6;
        int clipX1 = x + w - 6;
        int clipY1 = y + h - footer - 2;

        float build = Math.max(0f, Math.min(1f, buildProgress));
        boolean hasOcc = echoSide != null && echoSide.length > 0 && echoTop != null && echoTop.length > 0
                && echoW > 0 && echoH > 0
                && echoSide.length >= (echoW * echoH + 7) / 8
                && echoTop.length >= (echoW * echoH + 7) / 8;

        g.enableScissor(clipX0, clipY0, clipX1, clipY1);
        try {
            if (hasOcc) {
                float scan = echoComplete ? 1f : Math.max(build, Math.max(0.05f, echoProgress));
                double cross = view == ViewMode.TOP ? beam : height;
                paintOccupancy(g, x + 8, originYBase, availW, availH, view,
                        view == ViewMode.TOP ? echoTop : echoSide, echoW, echoH,
                        length, cross,
                        preview, burnThrough, linkDegraded, scan, z, shipId);
            } else {
                long seed = shipId * 1315423911L ^ Double.doubleToLongBits(length * 17.3);
                double cross = view == ViewMode.TOP ? beam : height;
                Fit base = fitAspect(availW, availH, length, cross, view == ViewMode.SIDE ? SIDE_STRETCH_X : 1f);
                Fit fit = scaleFit(base, z, availW * 4, availH * 4);
                int ox = x + 8 + (availW - fit.w) / 2;
                int oy = originYBase + (availH - fit.h) / 2;
                int revealCols = Math.max(1, (int) (fit.w * build));
                if (view == ViewMode.TOP) {
                    paintTop(g, ox, oy, fit.w, fit.h, seed, length, beam, distance, preview, false, revealCols);
                } else {
                    paintSide(g, ox, oy, fit.w, fit.h, seed, length, height, distance, preview, false, revealCols);
                }
                paintStripSnowInRect(g, ox, oy, fit.w, fit.h, seed, preview);
                paintEdgeSnow(g, ox, oy, fit.w, fit.h, seed, 40);
                if (!preview && EchoDamageFlash.active()) {
                    paintFallbackDamage(g, ox, oy, fit.w, fit.h);
                }
            }
        } finally {
            g.disableScissor();
        }

        if (preview) {
            g.drawCenteredString(font, "PREVIEW", x + w / 2, y + 4, RadarGuiTheme.C_AMBER);
        } else if (linkDegraded) {
            g.drawCenteredString(font, "LINK WEAK", x + w / 2, y + 4, RadarGuiTheme.C_WARN);
        } else if (!hasOcc) {
            g.drawCenteredString(font, "AABB FALLBACK", x + w / 2, y + 4, RadarGuiTheme.C_WARN);
        } else if (!echoComplete) {
            g.drawCenteredString(font, "SCAN…", x + w / 2, y + 4, RadarGuiTheme.C_MUTED);
        } else if (EchoDamageFlash.active()) {
            g.drawCenteredString(font, "DMG!", x + w / 2, y + 4, 0xFFFF5533);
        } else if (Math.abs(z - 1f) > 0.02f) {
            g.drawCenteredString(font, String.format("ZOOM %.1fx", z), x + w / 2, y + 4, RadarGuiTheme.C_MUTED);
        }

        String dim = String.format("%.0fx%.0fx%.0f", dx > 0 ? dx : length, dy > 0 ? dy : height, dz > 0 ? dz : beam);
        g.drawString(font, dim, x + 4, y + h - 11, RadarGuiTheme.C_MUTED, false);
        double speed = Math.sqrt(vel.x * vel.x + vel.y * vel.y + vel.z * vel.z);
        String meta = String.format("#%d  %.0fm  %.1fm/s", shipId, distance, speed);
        g.drawString(font, meta, x + w - 4 - font.width(meta), y + h - 11, RadarGuiTheme.C_TEXT, false);
    }

    private static void paintOccupancy(GuiGraphics g, int panelX, int panelY, int availW, int availH,
                                       ViewMode view, byte[] bits, int gw, int gh,
                                       double worldLength, double worldCross,
                                       boolean preview, boolean burnThrough,
                                       boolean linkDegraded, float scanProgress,
                                       float zoom, long shipId) {
        int revealCols = Math.max(1, (int) (gw * Math.min(1f, scanProgress)));
        ShipEchoProjector.Bounds b = ShipEchoProjector.Bounds.of(bits, gw, gh, revealCols);

        // 智能比例：格子 → 米制（网格每格对应米数不同），细长船不再被 64×48 画成方块
        double metersPerCol = Math.max(0.01, worldLength / Math.max(1, gw));
        double metersPerRow = Math.max(0.01, worldCross / Math.max(1, gh));
        double majorM;
        double minorM;
        if (b.width() < 2 || b.height() < 2) {
            majorM = worldLength;
            minorM = worldCross;
        } else {
            majorM = b.width() * metersPerCol;
            minorM = b.height() * metersPerRow;
        }

        float stretchX = view == ViewMode.SIDE ? SIDE_STRETCH_X : 1f;
        Fit base = fitAspect(availW, availH, majorM, minorM, stretchX);
        Fit fit = scaleFit(base, zoom, availW * 4, availH * 4);
        int ox = panelX + (availW - fit.w) / 2;
        int oy = panelY + (availH - fit.h) / 2;

        if (linkDegraded && !preview) {
            drawSolidSilhouette(g, ox + 3, oy, fit.w, fit.h, bits, gw, gh, b, revealCols,
                    true, false, shipId ^ 0x55);
        }
        drawSolidSilhouette(g, ox, oy, fit.w, fit.h, bits, gw, gh, b, revealCols,
                preview, burnThrough, shipId);

        if (!preview) {
            EchoDamageFlash.paintOverSilhouette(g, view, ox, oy, fit.w, fit.h, b);
        }

        paintEdgeSnow(g, ox, oy, fit.w, fit.h, shipId, preview ? 30 : 55);

        if (scanProgress < 0.999f) {
            int edge = ox + Math.max(1, (int) (fit.w * scanProgress));
            g.fill(edge, oy, ox + fit.w, oy + fit.h, 0x55040806);
            g.fill(edge, oy, Math.min(ox + fit.w, edge + 2), oy + fit.h, 0xAA3CFF6A);
        }

        int sweep = (int) ((System.currentTimeMillis() / 40) % Math.max(1, fit.w));
        g.fill(ox + sweep, oy, ox + sweep + 1, oy + fit.h, 0x223CFF6A);

        // 右侧距离剖面条（A-scope 感）
        int barX = ox + fit.w + 4;
        if (barX + 10 < panelX + availW) {
            g.fill(barX, oy, barX + 10, oy + fit.h, 0xFF040A06);
            int samples = Math.min(48, fit.h);
            for (int i = 0; i < samples; i++) {
                int row = b.minRow() + i * Math.max(1, b.height()) / samples;
                int peak = 0;
                for (int sc = b.minCol(); sc <= b.maxCol() && sc < revealCols; sc++) {
                    if (ShipEchoProjector.getBit(bits, sc, row, gw)) peak++;
                }
                int ww = Math.min(9, 1 + peak);
                int yy = oy + fit.h - 1 - i * fit.h / samples;
                g.fill(barX + 1, yy, barX + 1 + ww, yy + 1, 0xCC3CFF6A);
            }
        }
    }

    private static void drawSolidSilhouette(GuiGraphics g, int ox, int oy, int dw, int dh,
                                            byte[] bits, int gw, int gh,
                                            ShipEchoProjector.Bounds b, int revealCols,
                                            boolean preview, boolean burnThrough, long seed) {
        int bw = b.width();
        int bh = b.height();
        int fill = preview ? 0x663CFF6A : 0x8830D060;
        int edgeCol = burnThrough ? 0xD0FF6644 : (preview ? 0xAA88FFCC : 0xD03CFF6A);
        int core = preview ? 0x401A8038 : 0x501A6040;
        long tick = System.currentTimeMillis() / 90;

        for (int sr = b.minRow(); sr <= b.maxRow(); sr++) {
            for (int sc = b.minCol(); sc <= b.maxCol(); sc++) {
                if (sc >= revealCols) continue;
                if (!ShipEchoProjector.getBit(bits, sc, sr, gw)) continue;

                int relC = sc - b.minCol();
                int relR = sr - b.minRow();
                int invR = bh - 1 - relR;

                int x0 = ox + relC * dw / bw;
                int x1 = ox + (relC + 1) * dw / bw;
                int y0 = oy + invR * dh / bh;
                int y1 = oy + (invR + 1) * dh / bh;
                if (x1 <= x0) x1 = x0 + 1;
                if (y1 <= y0) y1 = y0 + 1;

                boolean isEdge =
                        !occupied(bits, gw, gh, sc - 1, sr, revealCols)
                                || !occupied(bits, gw, gh, sc + 1, sr, revealCols)
                                || !occupied(bits, gw, gh, sc, sr - 1, revealCols)
                                || !occupied(bits, gw, gh, sc, sr + 1, revealCols);

                if (isEdge && !preview) {
                    int n = hash(seed ^ tick, sc, sr) & 0xFF;
                    if (n < 35) continue;
                    if (n < 85) {
                        int jx = ((n >> 2) & 1) - ((n >> 3) & 1);
                        int jy = ((n >> 4) & 1) - ((n >> 5) & 1);
                        x0 += jx;
                        x1 += jx;
                        y0 += jy;
                        y1 += jy;
                    }
                    int alpha = 0x70 + (n & 0x4F);
                    g.fill(x0, y0, x1, y1, (alpha << 24) | (edgeCol & 0xFFFFFF));
                    continue;
                }

                g.fill(x0, y0, x1, y1, isEdge ? edgeCol : fill);
                if (!isEdge && !preview) {
                    int ix0 = x0 + 1, iy0 = y0 + 1, ix1 = x1 - 1, iy1 = y1 - 1;
                    if (ix1 > ix0 && iy1 > iy0) {
                        g.fill(ix0, iy0, ix1, iy1, core);
                    }
                    // 蓝区内条形雪花（短横线），削弱实心块感
                    paintCellStripSnow(g, x0, y0, x1, y1, seed, sc, sr, tick);
                } else if (!isEdge && preview) {
                    paintCellStripSnow(g, x0, y0, x1, y1, seed, sc, sr, tick);
                }
            }
        }
    }

    /** 单个占用格内的水平条形噪点 */
    private static void paintCellStripSnow(GuiGraphics g, int x0, int y0, int x1, int y1,
                                           long seed, int sc, int sr, long tick) {
        int cellH = y1 - y0;
        int cellW = x1 - x0;
        if (cellW < 2 || cellH < 1) return;
        for (int dy = 0; dy < cellH; dy++) {
            int n = hash(seed ^ tick, sc * 31 + dy, sr * 17) & 0xFF;
            // 约每 2～3 行一条，且随机跳过，形成断续横条
            if ((dy + (sr & 1)) % 2 != 0) continue;
            if (n < 90) continue;
            int barLen = 2 + (n & 3);
            if (barLen > cellW) barLen = cellW;
            int start = x0 + ((n >> 3) % Math.max(1, cellW - barLen + 1));
            int a = 0x28 + (n & 0x30);
            int rgb = (n & 2) == 0 ? 0xAAEEFF : 0x66FFCC;
            g.fill(start, y0 + dy, start + barLen, y0 + dy + 1, (a << 24) | rgb);
        }
    }

    /** 回退剪影整块区域的条形雪花 */
    private static void paintStripSnowInRect(GuiGraphics g, int ox, int oy, int w, int h, long seed, boolean preview) {
        long tick = System.currentTimeMillis() / 80;
        int rows = Math.max(1, h / 2);
        for (int i = 0; i < rows * 3; i++) {
            int n = hash(seed, i, (int) tick);
            int y = oy + ((n & 0x7FFF) % Math.max(1, h));
            if ((y - oy) % 2 != 0) continue;
            int len = 3 + (n & 7);
            int x = ox + ((n >> 4) & 0x7FFF) % Math.max(1, Math.max(1, w - len));
            int a = preview ? 0x20 : 0x30 + (n & 0x28);
            g.fill(x, y, Math.min(ox + w, x + len), y + 1, (a << 24) | 0x88DDFF);
        }
    }

    /** 轮廓外围点状雪花（淡） */
    private static void paintEdgeSnow(GuiGraphics g, int ox, int oy, int w, int h, long seed, int count) {
        long tick = System.currentTimeMillis() / 55;
        for (int i = 0; i < count; i++) {
            int n = hash(seed, i, (int) tick);
            double t = (n & 0xFFFF) / 65535.0;
            double ring = 0.4 + 0.6 * ((hash(seed, i, 3) & 0xFF) / 255.0);
            int sx = ox + (int) (w * (0.5 + (t - 0.5) * ring * 1.55));
            int sy = oy + (int) (h * (0.5 + (((hash(seed, i, 7) & 0xFF) / 255.0) - 0.5) * ring * 1.55));
            if (sx < ox - 2 || sy < oy - 2 || sx >= ox + w + 2 || sy >= oy + h + 2) continue;
            int a = 0x14 + (n & 0x28);
            g.fill(sx, sy, sx + 1, sy + 1, (a << 24) | 0x88AACC);
        }
    }

    /** 无占用图时的损伤红斑（HIT 合成） */
    private static void paintFallbackDamage(GuiGraphics g, int ox, int oy, int w, int h) {
        long now = System.currentTimeMillis();
        double pulse = 0.55 + 0.45 * Math.sin(now / 70.0);
        int a = (int) (0x90 * pulse);
        int cx = ox + w / 2;
        int cy = oy + h / 2;
        int rw = Math.max(4, w / 5);
        int rh = Math.max(3, h / 4);
        g.fill(cx - rw, cy - rh, cx + rw, cy + rh, (a << 24) | 0xFF2200);
        g.fill(cx - rw / 2, cy - rh - 2, cx + rw / 2, cy - rh / 2, ((a * 2 / 3) << 24) | 0xFF6633);
    }

    private static boolean occupied(byte[] bits, int gw, int gh, int c, int r, int revealCols) {
        if (c < 0 || r < 0 || c >= gw || r >= gh || c >= revealCols) return false;
        return ShipEchoProjector.getBit(bits, c, r, gw);
    }

    private record Fit(int w, int h) {}

    /** zoom=1 时装入面板；stretchX>1 时 SIDE 横向拉长（高度比例相应变矮）。 */
    private static Fit fitAspect(int availW, int availH, double major, double minor, float stretchX) {
        double aspect = Math.max(0.02, Math.min(6.0, (minor / Math.max(0.001, major)) / Math.max(0.5f, stretchX)));
        int w = (int) (availW * 0.92);
        int h = Math.max(2, (int) Math.round(w * aspect));
        if (h > availH * 0.92) {
            h = (int) (availH * 0.92);
            w = Math.max(2, (int) Math.round(h / aspect));
        }
        // 再把宽度按 stretch 拉长（若超出可用宽则压回并同比缩高）
        if (stretchX > 1.01f) {
            int stretched = Math.round(w * stretchX);
            if (stretched > availW) {
                float s = availW / (float) stretched;
                stretched = availW;
                h = Math.max(2, Math.round(h * s));
            }
            w = stretched;
        }
        if (w < 10) {
            w = Math.min(availW, 10);
            h = Math.max(2, (int) Math.round(w * aspect));
        }
        return new Fit(Math.max(2, w), Math.max(2, Math.min(availH, h)));
    }

    private static Fit scaleFit(Fit base, float zoom, int maxW, int maxH) {
        int w = Math.max(2, Math.round(base.w * zoom));
        int h = Math.max(2, Math.round(base.h * zoom));
        // 硬上限防止极端放大卡死
        w = Math.min(w, Math.max(maxW, base.w * 4));
        h = Math.min(h, Math.max(maxH, base.h * 4));
        return new Fit(w, h);
    }

    private static void paintSide(GuiGraphics g, int originX, int originY, int cols, int rows,
                                  long seed, double length, double height, double distance,
                                  boolean preview, boolean burnThrough, int revealCols) {
        for (int c = 0; c < revealCols; c++) {
            double t = c / (double) Math.max(1, cols - 1);
            double hull = hullProfile(t, seed);
            double superstructure = superstructureProfile(t, seed, height / length);
            int hullH = Math.max(2, (int) (rows * 0.28 * hull));
            int superH = Math.max(0, (int) (rows * 0.55 * superstructure));
            for (int r = 0; r < hullH + superH; r++) {
                int py = originY + rows - 1 - r;
                int px = originX + c;
                int noise = hash(seed, c, r) & 0xFF;
                if (noise > 210) continue;
                int alpha = preview ? 0x50 : 0x88;
                g.fill(px, py, px + 1, py + 1, (alpha << 24) | 0x00E5FF);
            }
        }
    }

    private static void paintTop(GuiGraphics g, int originX, int originY, int cols, int rows,
                                 long seed, double length, double beam, double distance,
                                 boolean preview, boolean burnThrough, int revealCols) {
        double aspect = Math.max(0.08, Math.min(0.95, beam / Math.max(0.001, length)));
        int midY = originY + rows / 2;
        for (int c = 0; c < revealCols; c++) {
            double t = c / (double) Math.max(1, cols - 1);
            double hullW = hullProfile(t, seed) * aspect;
            int half = Math.max(1, (int) ((rows / 2.0) * hullW));
            for (int dy = -half; dy <= half; dy++) {
                int noise = hash(seed, c, dy + 64) & 0xFF;
                if (noise > 210) continue;
                int alpha = preview ? 0x50 : 0x88;
                g.fill(originX + c, midY + dy, originX + c + 1, midY + dy + 1, (alpha << 24) | 0x00E5FF);
            }
        }
    }

    private static void paintPointTarget(GuiGraphics g, Font font, int x, int y, int w, int h,
                                         long shipId, double distance, boolean preview) {
        int cx = x + w / 2;
        int cy = y + h / 2 - 4;
        int col = preview ? 0x8800E5FF : 0xAA00E5FF;
        for (int i = -16; i <= 16; i++) {
            g.fill(cx + i, cy, cx + i + 1, cy + 1, col);
            g.fill(cx, cy + i, cx + 1, cy + i + 1, col);
        }
        g.fill(cx - 2, cy - 2, cx + 3, cy + 3, RadarGuiTheme.C_AMBER);
        g.drawCenteredString(font, preview ? "PREVIEW POINT" : "POINT / VIRTUAL", cx, y + h - 22, RadarGuiTheme.C_AMBER);
        g.drawCenteredString(font, String.format("#%d  %.0fm", Math.abs(shipId), distance), cx, y + h - 12, RadarGuiTheme.C_MUTED);
    }

    private static double hullProfile(double t, long seed) {
        double bow = smoothstep(0, 0.18, t);
        double stern = 1.0 - smoothstep(0.82, 1.0, t);
        double mid = 0.75 + 0.25 * Math.sin(t * Math.PI);
        double wobble = 0.05 * Math.sin(t * 9 + (seed & 7));
        return Math.max(0.15, bow * stern * mid + wobble);
    }

    private static double superstructureProfile(double t, long seed, double aspect) {
        double bridge = 0.35 + 0.2 * ((seed & 0xFF) / 255.0);
        double bridgeW = 0.12 + 0.08 * (((seed >> 8) & 0xFF) / 255.0);
        double bridgeH = Math.max(0.2, Math.min(0.9, aspect * 2.5)) * gaussian(t, bridge, bridgeW);
        double stack = 0.55 + 0.15 * (((seed >> 16) & 0xFF) / 255.0);
        double stackH = 0.55 * gaussian(t, stack, 0.05) * (0.5 + 0.5 * aspect);
        double mast = 0.28 * gaussian(t, bridge - 0.05, 0.03);
        return Math.min(1.0, bridgeH + stackH + mast);
    }

    private static double gaussian(double x, double mu, double sigma) {
        double d = (x - mu) / Math.max(0.01, sigma);
        return Math.exp(-0.5 * d * d);
    }

    private static double smoothstep(double a, double b, double x) {
        double t = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    private static int hash(long seed, int a, int b) {
        long h = seed ^ (a * 374761393L) ^ (b * 668265263L);
        h = (h ^ (h >>> 13)) * 1274126177L;
        return (int) (h ^ (h >>> 16));
    }
}
