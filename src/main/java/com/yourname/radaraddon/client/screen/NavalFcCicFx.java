package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.client.hmd.HmdSymbology;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 射击计算机 PPI 视效。独立顶层类：禁止做成 painter / Screen 内部类。
 */
public final class NavalFcCicFx {

    private static final int[] CLIP = new int[4];

    private NavalFcCicFx() {}

    public static void glowSeg(GuiGraphics g, NavalFcCicPlot plot,
                                int x0, int y0, int x1, int y1, int col) {
        if (!plot.clipToDisk(x0, y0, x1, y1, 3, CLIP)) return;
        int a = CLIP[0], b = CLIP[1], c = CLIP[2], d = CLIP[3];
        HmdSymbology.line(g, a, b, c, d, HmdSymbology.withAlpha(col, 0.22f));
        int nx = Integer.signum(d - b);
        int ny = Integer.signum(a - c);
        if (nx != 0 || ny != 0) {
            HmdSymbology.line(g, a + nx, b + ny, c + nx, d + ny, HmdSymbology.withAlpha(col, 0.16f));
        }
        HmdSymbology.line(g, a, b, c, d, col);
    }

    public static void dashedSeg(GuiGraphics g, NavalFcCicPlot plot,
                                 int x0, int y0, int x1, int y1, int col) {
        if (!plot.clipToDisk(x0, y0, x1, y1, 3, CLIP)) return;
        HmdSymbology.dashedLine(g, CLIP[0], CLIP[1], CLIP[2], CLIP[3], col);
    }

    public static void bloomPipper(GuiGraphics g, int cx, int cy, int r, int col, float pulse) {
        int rr = Math.max(6, r);
        HmdSymbology.drawCircle(g, cx, cy, rr + 8 + (int) (5 * pulse),
                HmdSymbology.withAlpha(col, 0.10f + 0.20f * pulse), 20);
        HmdSymbology.drawCircle(g, cx, cy, rr + 3,
                HmdSymbology.withAlpha(col, 0.30f + 0.25f * pulse), 16);
        HmdSymbology.drawPipper(g, cx, cy, rr, col);
    }

    public static void ownShip(GuiGraphics g, int ox, int oy, float headingDeg, int col) {
        HmdSymbology.drawDiamond(g, ox, oy, 5, col);
        HmdSymbology.hLine(g, ox - 7, ox + 7, oy, col);
        g.fill(ox - 1, oy - 1, ox + 2, oy + 2, 0xFFE8FFE8);
        double yaw = Math.toRadians(headingDeg);
        int hx = ox + (int) (-Math.sin(yaw) * 12);
        int hy = oy + (int) (Math.cos(yaw) * 12);
        HmdSymbology.line(g, ox, oy, hx, hy, RadarWorkstationUi.MIL_AMBER);
        HmdSymbology.drawCircle(g, ox, oy, 8, HmdSymbology.withAlpha(col, 0.35f), 16);
    }

    public static void shellBlip(GuiGraphics g, int px, int pz, int col, float pulse, boolean rocket) {
        int r = rocket ? 4 : 3;
        HmdSymbology.drawCircle(g, px, pz, r + 3 + (int) (2 * pulse),
                HmdSymbology.withAlpha(col, 0.22f + 0.25f * pulse), 12);
        HmdSymbology.drawCircle(g, px, pz, r, col, 10);
        g.fill(px - 1, pz - 1, px + 2, pz + 2, 0xFFFFF8D0);
    }

    public static void persistDots(GuiGraphics g, NavalFcCicPlot plot) {
        NavalFcPlotFxClient.drawPersist(g, plot);
    }

    public static void rhFill(GuiGraphics g, int x0, int y0, int x1, int y1, int bot, int col) {
        if (x1 < x0) {
            int t = x0;
            x0 = x1;
            x1 = t;
            t = y0;
            y0 = y1;
            y1 = t;
        }
        int dx = Math.max(1, x1 - x0);
        for (int i = 0; i <= dx; i++) {
            int x = x0 + i;
            int y = y0 + (y1 - y0) * i / dx;
            if (y < bot) {
                g.fill(x, y, x + 1, bot, HmdSymbology.withAlpha(col, 0.14f));
            }
        }
    }

    public static void solDigit(GuiGraphics g, Font font, String tag, String val, int x, int y, int col) {
        g.drawString(font, tag, x, y, RadarWorkstationUi.MIL_MUTED, false);
        HmdSymbology.textScaled(g, font, val, x, y + 9, col, 1.75f);
    }
}
