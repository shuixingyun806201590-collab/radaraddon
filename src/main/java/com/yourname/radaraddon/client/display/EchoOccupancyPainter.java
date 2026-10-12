package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.vs2.ShipEchoProjector;
import net.minecraft.client.Minecraft;

/**
 * 火控墙屏：左态势 SA + 右 SIDE/TOP 回波，逻辑对齐 {@link com.yourname.radaraddon.client.screen.RadarEchoPainter}。
 */
public final class EchoOccupancyPainter {

    private static final int C_BG = 0xFF0A1820;
    private static final int C_BORDER = 0xFF334455;
    private static final int C_TEXT = 0xFFB8FFD0;
    private static final int C_MUTED = 0xFF556677;
    private static final int C_LABEL = 0xFF8899AA;
    private static final int C_ECHO = 0xFF66AAFF;
    /** SIDE 轻微横向夸张，与 RadarEchoPainter 一致 */
    private static final float SIDE_STRETCH_X = 1.2f;

    private enum ViewMode { SIDE, TOP }

    private EchoOccupancyPainter() {}

    /** 左约 58% 态势 SA，右上 SIDE、右下 TOP。无锁仍画队列/弹迹。 */
    public static void paintDual(PixelCanvas c, SensorFeedCache.TrackingFeed f) {
        c.clear(0xFF07140F);
        int pad = Math.max(6, c.size / 40);

        if (f == null) {
            drawStandby(c, "NO SIGNAL");
            return;
        }
        if (!f.powered) {
            drawStandby(c, "OFF");
            return;
        }

        int availH = c.size - pad * 2;
        int saSide = Math.min((int) (c.size * 0.58f) - pad, availH);
        saSide = Math.max(32, saSide);
        int saX = pad;
        int saY = pad + Math.max(0, (availH - saSide) / 2);
        FcrSaWallPainter.paint(c, saX, saY, saSide, f);

        int rightX = saX + saSide + 5;
        int rightW = c.size - rightX - pad;
        int gap = 4;
        int halfH = Math.max(16, (availH - gap) / 2);
        if (rightW >= 28) {
            float progress = f.echoComplete ? 1f : Math.min(1f, f.echoProgress + clientEchoNudge());
            if (f.lockedShipId != 0) {
                paintHalf(c, rightX, pad, rightW, halfH, ViewMode.SIDE, f, progress);
                paintHalf(c, rightX, pad + halfH + gap, rightW, halfH, ViewMode.TOP, f, progress);
            } else {
                c.fill(rightX, pad, rightX + rightW, pad + halfH, C_BG);
                c.fill(rightX, pad + halfH + gap, rightX + rightW, pad + halfH + gap + halfH, C_BG);
                frame(c, rightX, pad, rightW, halfH);
                frame(c, rightX, pad + halfH + gap, rightW, halfH);
                drawLabel(c, "NO LOCK", rightX + 4, pad + halfH / 2 - 2, C_MUTED);
            }
            drawLabel(c, "SIDE", rightX, c.size - 14, C_LABEL);
            drawLabel(c, "TOP", rightX, pad + halfH + gap - 8, C_LABEL);
        }

        drawLabel(c, "FC", rightW >= 28 ? rightX : 8, 4, C_ECHO);
        if (f.lockedShipId != 0) {
            int dx = rightW >= 28 ? rightX : 8;
            drawLabel(c, String.format("%.0fM", f.distance), dx, rightW >= 28 ? 12 : c.size - 14, C_TEXT);
        }
        if (f.trackMode != null) {
            drawLabel(c, f.trackMode.name(), c.size - f.trackMode.name().length() * 4 - 4, 4, C_TEXT);
        }
    }

    private static void paintHalf(PixelCanvas c, int x, int y, int w, int h,
                                  ViewMode view, SensorFeedCache.TrackingFeed f, float progress) {
        c.fill(x, y, x + w, y + h, C_BG);

        byte[] bits = view == ViewMode.SIDE ? f.echoSide : f.echoTop;
        int gw = ShipEchoProjector.GRID_W;
        int gh = ShipEchoProjector.GRID_H;

        if (bits == null || bits.length == 0
                || bits.length < (gw * gh + 7) / 8) {
            drawLabel(c, "...", x + w / 2 - 6, y + h / 2, C_MUTED);
            frame(c, x, y, w, h);
            return;
        }

        double length = Math.max(f.dx, f.dz);
        double height = Math.max(1.0, f.dy);
        double beam = Math.min(f.dx, f.dz);
        if (length < 1) length = 28;
        if (beam < 1) beam = 12;
        if (f.dx <= 0 && f.dy <= 0 && f.dz <= 0) {
            length = 40;
            height = 12;
            beam = 14;
        }

        double cross = view == ViewMode.TOP ? beam : height;
        float scan = f.echoComplete ? 1f : Math.max(0.05f, progress);
        paintOccupancy(c, x + 2, y + 2, w - 4, h - 4, view, bits, gw, gh,
                length, cross, f.burnThrough, scan, f.lockedShipId);
        frame(c, x, y, w, h);
    }

    private static void paintOccupancy(PixelCanvas c, int panelX, int panelY, int availW, int availH,
                                       ViewMode view, byte[] bits, int gw, int gh,
                                       double worldLength, double worldCross,
                                       boolean burnThrough, float scanProgress, long shipId) {
        int revealCols = Math.max(1, (int) (gw * Math.min(1f, scanProgress)));
        ShipEchoProjector.Bounds b = ShipEchoProjector.Bounds.of(bits, gw, gh, revealCols);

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
        Fit fit = scaleFit(base, 1f, availW * 4, availH * 4);
        int ox = panelX + (availW - fit.w) / 2;
        int oy = panelY + (availH - fit.h) / 2;

        drawSolidSilhouette(c, ox, oy, fit.w, fit.h, bits, gw, gh, b, revealCols,
                false, burnThrough, shipId);
        paintEdgeSnow(c, ox, oy, fit.w, fit.h, shipId, 55);

        if (scanProgress < 0.999f) {
            int edge = ox + Math.max(1, (int) (fit.w * scanProgress));
            c.fill(edge, oy, ox + fit.w, oy + fit.h, 0x55000810);
            c.fill(edge, oy, Math.min(ox + fit.w, edge + 2), oy + fit.h, 0xAA00FFAA);
        }

        int sweep = (int) ((System.currentTimeMillis() / 40) % Math.max(1, fit.w));
        c.vLine(ox + sweep, oy, oy + fit.h - 1, 0x2200FFAA);
    }

    private static void drawSolidSilhouette(PixelCanvas c, int ox, int oy, int dw, int dh,
                                            byte[] bits, int gw, int gh,
                                            ShipEchoProjector.Bounds b, int revealCols,
                                            boolean preview, boolean burnThrough, long seed) {
        int bw = b.width();
        int bh = b.height();
        int fill = preview ? 0x6600C8E0 : 0x8800E5FF;
        int edgeCol = burnThrough ? 0xD0FF6644 : (preview ? 0xAA88FFCC : 0xD066FFCC);
        int core = preview ? 0x40008899 : 0x50009ABB;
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
                    c.fill(x0, y0, x1, y1, (alpha << 24) | (edgeCol & 0xFFFFFF));
                    continue;
                }

                c.fill(x0, y0, x1, y1, isEdge ? edgeCol : fill);
                if (!isEdge && !preview) {
                    int ix0 = x0 + 1, iy0 = y0 + 1, ix1 = x1 - 1, iy1 = y1 - 1;
                    if (ix1 > ix0 && iy1 > iy0) {
                        c.fill(ix0, iy0, ix1, iy1, core);
                    }
                    paintCellStripSnow(c, x0, y0, x1, y1, seed, sc, sr, tick);
                } else if (!isEdge && preview) {
                    paintCellStripSnow(c, x0, y0, x1, y1, seed, sc, sr, tick);
                }
            }
        }
    }

    private static void paintCellStripSnow(PixelCanvas c, int x0, int y0, int x1, int y1,
                                           long seed, int sc, int sr, long tick) {
        int cellH = y1 - y0;
        int cellW = x1 - x0;
        if (cellW < 2 || cellH < 1) return;
        for (int dy = 0; dy < cellH; dy++) {
            int n = hash(seed ^ tick, sc * 31 + dy, sr * 17) & 0xFF;
            if ((dy + (sr & 1)) % 2 != 0) continue;
            if (n < 90) continue;
            int barLen = 2 + (n & 3);
            if (barLen > cellW) barLen = cellW;
            int start = x0 + ((n >> 3) % Math.max(1, cellW - barLen + 1));
            int a = 0x28 + (n & 0x30);
            int rgb = (n & 2) == 0 ? 0xAAEEFF : 0x66FFCC;
            c.hLine(start, start + barLen - 1, y0 + dy, (a << 24) | rgb);
        }
    }

    private static void paintEdgeSnow(PixelCanvas c, int ox, int oy, int w, int h, long seed, int count) {
        long tick = System.currentTimeMillis() / 55;
        for (int i = 0; i < count; i++) {
            int n = hash(seed, i, (int) tick);
            double t = (n & 0xFFFF) / 65535.0;
            double ring = 0.4 + 0.6 * ((hash(seed, i, 3) & 0xFF) / 255.0);
            int sx = ox + (int) (w * (0.5 + (t - 0.5) * ring * 1.55));
            int sy = oy + (int) (h * (0.5 + (((hash(seed, i, 7) & 0xFF) / 255.0) - 0.5) * ring * 1.55));
            if (sx < ox - 2 || sy < oy - 2 || sx >= ox + w + 2 || sy >= oy + h + 2) continue;
            int a = 0x14 + (n & 0x28);
            c.set(sx, sy, (a << 24) | 0x88AACC);
        }
    }

    private static boolean occupied(byte[] bits, int gw, int gh, int col, int row, int revealCols) {
        if (col < 0 || row < 0 || col >= gw || row >= gh || col >= revealCols) return false;
        return ShipEchoProjector.getBit(bits, col, row, gw);
    }

    private record Fit(int w, int h) {}

    private static Fit fitAspect(int availW, int availH, double major, double minor, float stretchX) {
        double aspect = Math.max(0.02, Math.min(6.0, (minor / Math.max(0.001, major)) / Math.max(0.5f, stretchX)));
        int w = (int) (availW * 0.92);
        int h = Math.max(2, (int) Math.round(w * aspect));
        if (h > availH * 0.92) {
            h = (int) (availH * 0.92);
            w = Math.max(2, (int) Math.round(h / aspect));
        }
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
        w = Math.min(w, Math.max(maxW, base.w * 4));
        h = Math.min(h, Math.max(maxH, base.h * 4));
        return new Fit(w, h);
    }

    private static int hash(long seed, int a, int b) {
        long h = seed ^ (a * 374761393L) ^ (b * 668265263L);
        h = (h ^ (h >>> 13)) * 1274126177L;
        return (int) (h ^ (h >>> 16));
    }

    private static float clientEchoNudge() {
        long t = Minecraft.getInstance().level != null ? Minecraft.getInstance().level.getGameTime() : 0;
        return (t % 20) * 0.005f;
    }

    private static void frame(PixelCanvas c, int x, int y, int w, int h) {
        c.hLine(x, x + w - 1, y, C_BORDER);
        c.hLine(x, x + w - 1, y + h - 1, C_BORDER);
        c.vLine(x, y, y + h - 1, C_BORDER);
        c.vLine(x + w - 1, y, y + h - 1, C_BORDER);
    }

    private static void drawStandby(PixelCanvas c, String msg) {
        int cx = c.size / 2, cy = c.size / 2;
        c.circle(cx, cy, c.size / 2 - 8, C_BORDER);
        drawLabelCentered(c, msg, cx, cy - 2, C_TEXT);
    }

    private static void drawLabelCentered(PixelCanvas c, String text, int cx, int y, int color) {
        int w = text.length() * 4 - 1;
        drawLabel(c, text, cx - w / 2, y, color);
    }

    private static void drawLabel(PixelCanvas c, String text, int x, int y, int color) {
        int cx = x;
        for (int i = 0; i < text.length(); i++) {
            char ch = Character.toUpperCase(text.charAt(i));
            int[] glyph = glyph(ch);
            for (int row = 0; row < 5; row++) {
                int bits = glyph[row];
                for (int col = 0; col < 3; col++) {
                    if (((bits >> (2 - col)) & 1) != 0) c.set(cx + col, y + row, color);
                }
            }
            cx += 4;
        }
    }

    private static int[] glyph(char ch) {
        return switch (ch) {
            case 'A' -> new int[]{2, 5, 7, 5, 5};
            case 'B' -> new int[]{6, 5, 6, 5, 6};
            case 'C' -> new int[]{3, 4, 4, 4, 3};
            case 'D' -> new int[]{6, 5, 5, 5, 6};
            case 'E' -> new int[]{7, 4, 6, 4, 7};
            case 'F' -> new int[]{7, 4, 6, 4, 4};
            case 'G' -> new int[]{3, 4, 5, 5, 3};
            case 'H' -> new int[]{5, 5, 7, 5, 5};
            case 'I' -> new int[]{7, 2, 2, 2, 7};
            case 'J' -> new int[]{7, 1, 1, 5, 2};
            case 'K' -> new int[]{5, 5, 6, 5, 5};
            case 'L' -> new int[]{4, 4, 4, 4, 7};
            case 'M' -> new int[]{5, 7, 5, 5, 5};
            case 'N' -> new int[]{5, 7, 7, 5, 5};
            case 'O' -> new int[]{2, 5, 5, 5, 2};
            case 'P' -> new int[]{6, 5, 6, 4, 4};
            case 'R' -> new int[]{6, 5, 6, 5, 5};
            case 'S' -> new int[]{3, 4, 2, 1, 6};
            case 'T' -> new int[]{7, 2, 2, 2, 2};
            case 'U' -> new int[]{5, 5, 5, 5, 7};
            case 'V' -> new int[]{5, 5, 5, 5, 2};
            case 'W' -> new int[]{5, 5, 5, 7, 5};
            case 'X' -> new int[]{5, 5, 2, 5, 5};
            case 'Y' -> new int[]{5, 5, 2, 2, 2};
            case '0' -> new int[]{7, 5, 5, 5, 7};
            case '1' -> new int[]{2, 6, 2, 2, 7};
            case '2' -> new int[]{7, 1, 7, 4, 7};
            case '3' -> new int[]{7, 1, 3, 1, 7};
            case '4' -> new int[]{5, 5, 7, 1, 1};
            case '5' -> new int[]{7, 4, 7, 1, 7};
            case '6' -> new int[]{7, 4, 7, 5, 7};
            case '7' -> new int[]{7, 1, 2, 2, 2};
            case '8' -> new int[]{7, 5, 7, 5, 7};
            case '9' -> new int[]{7, 5, 7, 1, 7};
            case ' ' -> new int[]{0, 0, 0, 0, 0};
            case '-' -> new int[]{0, 0, 7, 0, 0};
            case '.' -> new int[]{0, 0, 0, 0, 2};
            default -> new int[]{7, 5, 5, 5, 7};
        };
    }
}
