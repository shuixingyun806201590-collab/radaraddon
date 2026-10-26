package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.fleet.FleetCellState;
import com.yourname.radaraddon.fleet.HeavySamReadout;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Heavy ship-to-air (SM-6) panel drawn by the ship FCR and the airborne FCR when that round is selected (FCR-W1):
 * name and range, the launcher's cells (loaded / empty / launching), launch progress, guidance, illumination and the
 * intercept estimate for the selected target. Top-level class (Screen helpers must not be nested, see AGENTS.md).
 */
public final class HeavySamPanel {
    /** Height the panel wants at the default line spacing. */
    public static final int PREFERRED_H = 96;
    private static final int LINE = 10;

    private HeavySamPanel() {}

    public static void draw(GuiGraphics g, Font font, int x, int y, int w, int h, HeavySamReadout r, FleetCellState cells,
                            int text, int accent, int muted, int warn, int ok) {
        if (r == null) return;
        int yy = y;
        int bottom = y + h;
        yy = line(g, font, r.title, x, yy, w, accent, bottom);
        yy = line(g, font, r.range, x, yy, w, text, bottom);
        if (yy + 8 <= bottom && cells != null && cells.present()) {
            drawCells(g, x, yy, w, cells, text, muted, warn);
            yy += 9;
        }
        yy = line(g, font, r.cells, x, yy, w, cells != null && cells.launching() ? warn : text, bottom);
        if (cells != null && cells.launching() && yy + 3 <= bottom) {
            int bw = Math.max(10, w - 2);
            g.fill(x, yy, x + bw, yy + 3, 0xFF14100C);
            g.fill(x, yy, x + bw * cells.launchPct / 100, yy + 3, warn);
            yy += 5;
        }
        yy = line(g, font, r.launch, x, yy, w, cells != null && cells.launching() ? warn : text, bottom);
        yy = line(g, font, r.midcourse, x, yy, w, text, bottom);
        yy = line(g, font, r.terminal, x, yy, w, text, bottom);
        yy = line(g, font, r.illumination, x, yy, w, text, bottom);
        int ic = r.envelope == 0 ? ok : r.envelope < 0 ? muted : warn;
        line(g, font, r.intercept, x, yy, w, ic, bottom);
    }

    private static void drawCells(GuiGraphics g, int x, int y, int w, FleetCellState c, int text, int muted, int warn) {
        int n = Math.max(1, c.cells);
        int gap = 2;
        int box = Math.max(4, Math.min(12, (w - (n - 1) * gap) / n));
        for (int i = 0; i < n; i++) {
            int bx = x + i * (box + gap);
            int col = i == c.pendingCell ? warn : c.cellLoaded(i) ? text : muted;
            if (c.cellLoaded(i) || i == c.pendingCell) {
                g.fill(bx, y, bx + box, y + 7, col);
            } else {
                g.fill(bx, y, bx + box, y + 1, col);
                g.fill(bx, y + 6, bx + box, y + 7, col);
                g.fill(bx, y, bx + 1, y + 7, col);
                g.fill(bx + box - 1, y, bx + box, y + 7, col);
            }
        }
    }

    private static int line(GuiGraphics g, Font font, String s, int x, int y, int w, int col, int bottom) {
        if (s == null || y + 8 > bottom) return y + LINE;
        g.drawString(font, trim(font, s, w), x, y, col, false);
        return y + LINE;
    }

    private static String trim(Font font, String s, int maxPx) {
        if (font.width(s) <= maxPx) return s;
        while (s.length() > 1 && font.width(s + "…") > maxPx) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    /** Dotted range ring clipped to a square scope (ship FCR situation display). */
    public static void ring(GuiGraphics g, int cx, int cy, double radiusPx, int x0, int y0, int x1, int y1, int col) {
        if (!(radiusPx > 1)) return;
        int steps = (int) Math.max(48, Math.min(720, radiusPx * 2));
        for (int i = 0; i < steps; i += 2) {
            double a = i * Math.PI * 2 / steps;
            int px = cx + (int) Math.round(Math.cos(a) * radiusPx);
            int py = cy + (int) Math.round(Math.sin(a) * radiusPx);
            if (px < x0 || py < y0 || px >= x1 || py >= y1) continue;
            g.fill(px, py, px + 1, py + 1, col);
        }
    }
}
