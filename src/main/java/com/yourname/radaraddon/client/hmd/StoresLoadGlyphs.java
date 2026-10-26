package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.munition.MunitionLoad;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/**
 * STORES / FCR 武器栏装填示意：齿、待发管、垂发侧视油面。不是一条读条。
 */
public final class StoresLoadGlyphs {

    private StoresLoadGlyphs() {}

    public static void draw(GuiGraphics g, Font font, int x, int y, int w, int h,
                            byte kind, int armingPct, int ready, int tubes,
                            int fuelPct, int fuelTgt, float alpha) {
        draw(g, font, x, y, w, h, kind, armingPct, ready, tubes, fuelPct, fuelTgt, alpha, true);
    }

    public static void draw(GuiGraphics g, Font font, int x, int y, int w, int h,
                            byte kind, int armingPct, int ready, int tubes,
                            int fuelPct, int fuelTgt, float alpha, boolean labels) {
        int k = kind & 0xFF;
        boolean compact = h < 16 || w < 28;
        boolean showText = labels && !compact;
        // Fleet SAM batteries report ready rounds / cells (MunitionLoad.hud), not VLS fuel.
        if (k == 21 || (com.yourname.radaraddon.fleet.FleetRackKinds.isFleet(k)
                && com.yourname.radaraddon.fleet.FleetRackKinds.base(k) == 12)) {
            drawTubes(g, x, y, w, h, ready, Math.max(tubes, 1), alpha, compact);
            return;
        }
        if (MunitionLoad.isVlsKind(k)) {
            if (compact) {
                drawFuelBar(g, x, y, w, h, fuelPct, fuelTgt, alpha);
            } else {
                drawVls(g, font, x, y, w, h, fuelPct, fuelTgt, alpha, showText, k);
            }
            return;
        }
        drawChevrons(g, font, x, y, w, h, armingPct, alpha, showText);
    }

    public static void drawChevrons(GuiGraphics g, Font font, int x, int y, int w, int h, int pct, float alpha) {
        drawChevrons(g, font, x, y, w, h, pct, alpha, h >= 14 && w >= 32);
    }

    public static void drawChevrons(GuiGraphics g, Font font, int x, int y, int w, int h, int pct, float alpha,
                                   boolean labels) {
        pct = Mth.clamp(pct, 0, 100);
        int n = 5;
        int lit = pct >= 100 ? n : pct / 20;
        int pipH = Math.max(3, Math.min(6, h - (labels ? 8 : 2)));
        int pipW = Math.max(2, Math.min(4, (w - 4) / (n * 2)));
        int gap = Math.max(1, (w - 4 - n * pipW) / Math.max(1, n - 1));
        int gx = x + 2;
        int gy = y + (labels ? h - pipH - 1 : (h - pipH) / 2);
        for (int i = 0; i < n; i++) {
            int px = gx + i * (pipW + gap);
            int col = i < lit
                    ? HmdSymbology.withAlpha(pct >= 100 ? HmdSymbology.PHOS : HmdSymbology.AMBER, alpha)
                    : HmdSymbology.withAlpha(HmdSymbology.DIM, alpha * 0.55f);
            if (i < lit) {
                g.fill(px, gy, px + pipW, gy + pipH, col);
            } else {
                g.fill(px, gy, px + pipW, gy + 1, col);
                g.fill(px, gy + pipH - 1, px + pipW, gy + pipH, col);
                g.fill(px, gy, px + 1, gy + pipH, col);
                g.fill(px + pipW - 1, gy, px + pipW, gy + pipH, col);
            }
        }
        if (labels && font != null && h >= 14) {
            String tag = pct >= 100 ? "RDY" : (pct <= 0 ? "SAFE" : "LOAD");
            int tc = pct >= 100 ? HmdSymbology.PHOS : HmdSymbology.AMBER;
            HmdSymbology.textScaled(g, font, tag, x + 1, y, HmdSymbology.withAlpha(tc, alpha), 0.65f);
        }
    }

    public static void drawTubes(GuiGraphics g, int x, int y, int w, int h, int ready, int tubes, float alpha) {
        drawTubes(g, x, y, w, h, ready, tubes, alpha, h < 16 || w < 28);
    }

    public static void drawTubes(GuiGraphics g, int x, int y, int w, int h, int ready, int tubes, float alpha,
                                boolean compact) {
        tubes = Mth.clamp(tubes, 1, 8);
        ready = Mth.clamp(ready, 0, tubes);
        int gap = compact ? 1 : 2;
        int tw = Math.max(compact ? 2 : 3, (w - 4 - (tubes - 1) * gap) / tubes);
        int th = Math.max(compact ? 4 : 5, h - (compact ? 2 : 4));
        int ox = x + 2;
        int oy = y + (h - th) / 2;
        long t = System.currentTimeMillis();
        for (int i = 0; i < tubes; i++) {
            int x0 = ox + i * (tw + gap);
            int x1 = x0 + tw;
            int y0 = oy;
            int y1 = oy + th;
            boolean hot = i < ready;
            boolean next = i == ready;
            int col = hot ? HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha)
                    : HmdSymbology.withAlpha(HmdSymbology.DIM, alpha * 0.8f);
            if (compact) {
                if (hot) {
                    g.fill(x0, y0, x1, y1, col);
                } else {
                    g.fill(x0, y0, x1, y0 + 1, col);
                    g.fill(x0, y1 - 1, x1, y1, col);
                    g.fill(x0, y0, x0 + 1, y1, col);
                    g.fill(x1 - 1, y0, x1, y1, col);
                }
            } else {
                diamond(g, x0, y0, x1, y1, col, hot);
            }
            if (next && !hot && (t / 280L) % 2L == 0L) {
                int flash = HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha * 0.85f);
                if (compact) {
                    g.fill(x0 + 1, y0 + 1, Math.max(x0 + 2, x1 - 1), Math.max(y0 + 2, y1 - 1), flash);
                } else {
                    diamond(g, x0 + 1, y0 + 1, x1 - 1, y1 - 1, flash, false);
                }
            }
        }
    }

    public static void drawVls(GuiGraphics g, Font font, int x, int y, int w, int h,
                               int fuelPct, int fuelTgt, float alpha) {
        drawVls(g, font, x, y, w, h, fuelPct, fuelTgt, alpha, h >= 16 && w >= 28, 10);
    }

    public static void drawVls(GuiGraphics g, Font font, int x, int y, int w, int h,
                               int fuelPct, int fuelTgt, float alpha, boolean labels) {
        drawVls(g, font, x, y, w, h, fuelPct, fuelTgt, alpha, labels, 10);
    }

    public static void drawVls(GuiGraphics g, Font font, int x, int y, int w, int h,
                               int fuelPct, int fuelTgt, float alpha, boolean labels, int kind) {
        fuelPct = Mth.clamp(fuelPct == 255 ? 0 : fuelPct, 0, 100);
        int bodyX = x + 3;
        int bodyW = Math.max(6, w - 10);
        int nose = Math.max(4, h / 5);
        int bodyY = y + 2 + nose;
        int bodyH = Math.max(6, h - nose - 6);
        int colFrame = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.85f);
        int colFuel = HmdSymbology.withAlpha(0xFFE8A830, alpha);
        int colEmpty = HmdSymbology.withAlpha(0xFF102018, alpha);
        triangle(g, bodyX, y + 2, bodyW, nose, colFrame);
        g.fill(bodyX, bodyY, bodyX + bodyW, bodyY + bodyH, colEmpty);
        g.fill(bodyX, bodyY, bodyX + 1, bodyY + bodyH, colFrame);
        g.fill(bodyX + bodyW - 1, bodyY, bodyX + bodyW, bodyY + bodyH, colFrame);
        g.fill(bodyX, bodyY + bodyH - 1, bodyX + bodyW, bodyY + bodyH, colFrame);
        int fillH = Math.round(bodyH * (fuelPct / 100f));
        if (fillH > 0) {
            g.fill(bodyX + 1, bodyY + bodyH - fillH, bodyX + bodyW - 1, bodyY + bodyH - 1, colFuel);
        }
        int tgtY = bodyY + bodyH - Math.round(bodyH * (Mth.clamp(fuelTgt, 0, 100) / 100f));
        g.fill(bodyX - 2, tgtY, bodyX + bodyW + 2, tgtY + 1,
                HmdSymbology.withAlpha(HmdSymbology.WHITE, alpha * 0.55f));
        if (labels && font != null) {
            String rng = MunitionLoad.rangeOfFuelPct(kind, fuelPct) + "m";
            HmdSymbology.textScaled(g, font, rng, x + 1, y + h - 7,
                    HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha), 0.6f);
        }
    }

    public static void drawFuelBar(GuiGraphics g, int x, int y, int w, int h, int fuelPct, int fuelTgt, float alpha) {
        fuelPct = Mth.clamp(fuelPct == 255 ? 0 : fuelPct, 0, 100);
        int bh = Math.max(3, Math.min(6, h - 2));
        int bx = x + 1;
        int by = y + (h - bh) / 2;
        int bw = Math.max(6, w - 2);
        int frame = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.7f);
        g.fill(bx, by, bx + bw, by + 1, frame);
        g.fill(bx, by + bh - 1, bx + bw, by + bh, frame);
        g.fill(bx, by, bx + 1, by + bh, frame);
        g.fill(bx + bw - 1, by, bx + bw, by + bh, frame);
        int fill = Math.round((bw - 2) * (fuelPct / 100f));
        if (fill > 0) {
            g.fill(bx + 1, by + 1, bx + 1 + fill, by + bh - 1,
                    HmdSymbology.withAlpha(0xFFE8A830, alpha));
        }
        int tx = bx + 1 + Math.round((bw - 2) * (Mth.clamp(fuelTgt, 0, 100) / 100f));
        g.fill(tx, by - 1, tx + 1, by + bh + 1, HmdSymbology.withAlpha(HmdSymbology.WHITE, alpha * 0.6f));
    }

    private static void diamond(GuiGraphics g, int x0, int y0, int x1, int y1, int col, boolean fill) {
        int cx = (x0 + x1) / 2;
        int cy = (y0 + y1) / 2;
        if (fill) {
            g.fill(x0 + 1, cy - 1, x1 - 1, cy + 2, col);
            g.fill(cx - 1, y0 + 1, cx + 2, y1 - 1, col);
        }
        g.fill(x0, cy, x1, cy + 1, col);
        g.fill(cx, y0, cx + 1, y1, col);
    }

    private static void triangle(GuiGraphics g, int x, int y, int w, int h, int col) {
        for (int i = 0; i < h; i++) {
            int half = Math.max(1, (w * (i + 1)) / (h * 2));
            int cx = x + w / 2;
            g.fill(cx - half, y + i, cx + half, y + i + 1, col);
        }
    }
}
