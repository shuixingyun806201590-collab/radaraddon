package com.yourname.radaraddon.client.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** White outlined HUD strokes for the RCWS station, matching the TGP tile. */
public final class RcwsHudPaint {
    public static final int SYM = 0xFFF2F2F2;
    public static final int SYM_DIM = 0xB0F2F2F2;
    public static final int SHADOW = 0xB4000000;
    public static final int CAUTION = 0xFFFFC14D;
    public static final int CONN = 0xFF7DFF9A;
    public static final int RAIL = 0xFF12161A;
    public static final int RAIL_EDGE = 0xFF2B3136;
    public static final int INK = 0xFF111111;

    private RcwsHudPaint() {}

    public static void hLine(GuiGraphics g, int x0, int x1, int y, int c) {
        if (x1 < x0) { int t = x0; x0 = x1; x1 = t; }
        g.fill(x0 - 1, y - 1, x1 + 2, y + 2, SHADOW);
        g.fill(x0, y, x1 + 1, y + 1, c);
    }

    public static void vLine(GuiGraphics g, int x, int y0, int y1, int c) {
        if (y1 < y0) { int t = y0; y0 = y1; y1 = t; }
        g.fill(x - 1, y0 - 1, x + 2, y1 + 2, SHADOW);
        g.fill(x, y0, x + 1, y1 + 1, c);
    }

    public static void box(GuiGraphics g, int x0, int y0, int x1, int y1, int c) {
        hLine(g, x0, x1, y0, c);
        hLine(g, x0, x1, y1, c);
        vLine(g, x0, y0, y1, c);
        vLine(g, x1, y0, y1, c);
    }

    public static void text(GuiGraphics g, Font font, String s, int x, int y, int c) {
        if (s == null || s.isEmpty()) return;
        g.drawString(font, s, x - 1, y, SHADOW, false);
        g.drawString(font, s, x + 1, y, SHADOW, false);
        g.drawString(font, s, x, y - 1, SHADOW, false);
        g.drawString(font, s, x, y + 1, SHADOW, false);
        g.drawString(font, s, x, y, c, false);
    }

    public static void centered(GuiGraphics g, Font font, String s, int cx, int y, int c) {
        if (s != null && !s.isEmpty()) text(g, font, s, cx - font.width(s) / 2, y, c);
    }

    public static void invertText(GuiGraphics g, Font font, String s, int x, int y) {
        if (s == null || s.isEmpty()) return;
        int w = font.width(s);
        g.fill(x - 1, y - 1, x + w + 1, y + font.lineHeight, SYM);
        g.drawString(font, s, x, y, INK, false);
    }

    public static void cautionBadge(GuiGraphics g, Font font, String s, int x, int y) {
        if (s == null || s.isEmpty()) return;
        int w = font.width(s);
        g.fill(x - 1, y - 1, x + w + 1, y + font.lineHeight, CAUTION);
        g.drawString(font, s, x, y, INK, false);
    }

    public static void rail(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, RAIL);
        g.fill(x, y, x + w, y + 1, RAIL_EDGE);
        g.fill(x, y + h - 1, x + w, y + h, RAIL_EDGE);
        g.fill(x, y, x + 1, y + h, RAIL_EDGE);
        g.fill(x + w - 1, y, x + w, y + h, RAIL_EDGE);
    }

    public static int keycap(GuiGraphics g, Font font, int x, int y, String key) {
        int w = Math.max(10, font.width(key) + 6);
        box(g, x, y, x + w, y + 10, SYM_DIM);
        text(g, font, key, x + 3, y + 2, SYM);
        return w;
    }

    /** Outlined text drawn at {@code scale} (big ammo count, IFF digits). x/y are the top-left in GUI pixels. */
    public static void bigText(GuiGraphics g, Font font, String s, int x, int y, int c, float scale) {
        if (s == null || s.isEmpty()) return;
        if (scale <= 1.01F) {
            text(g, font, s, x, y, c);
            return;
        }
        g.pose().pushPose();
        g.pose().translate(x, y, 0.0F);
        g.pose().scale(scale, scale, 1.0F);
        text(g, font, s, 0, 0, c);
        g.pose().popPose();
    }

    /**
     * UI-002 mode cell: key letter on the left, "action state" on the right.
     * kind 1 = on (white, dark text), 2 = lasing (amber frame and text), else off (dark grey).
     */
    public static void modeCell(GuiGraphics g, Font font, int x, int y, int w, int h, String key, String label, int kind) {
        int fg;
        if (kind == 1) {
            g.fill(x, y, x + w, y + h, SYM);
            fg = INK;
        } else if (kind == 2) {
            g.fill(x, y, x + w, y + h, 0xCC140E00);
            box(g, x, y, x + w - 1, y + h - 1, CAUTION);
            fg = CAUTION;
        } else {
            g.fill(x, y, x + w, y + h, 0xFF1A1E22);
            fg = 0xFF5A6066;
        }
        int ty = y + (h - 8) / 2;
        int kw = key == null ? 0 : font.width(key);
        if (kw > 0) g.drawString(font, key, x + 3, ty, fg, false);
        String s = label == null ? "" : label;
        int room = w - 6 - (kw > 0 ? kw + 4 : 0);
        if (font.width(s) > room) {
            int space = s.indexOf(' ');
            if (space > 0) s = s.substring(0, space);
        }
        g.drawString(font, s, x + w - 3 - font.width(s), ty, fg, false);
    }

    public static void modeCell(GuiGraphics g, Font font, int x, int y, int w, int h, String s, int kind) {
        if (kind == 1) {
            g.fill(x, y, x + w, y + h, SYM);
            g.drawString(font, s, x + (w - font.width(s)) / 2, y + 3, INK, false);
        } else if (kind == 2) {
            g.fill(x, y, x + w, y + h, 0xCC140E00);
            box(g, x, y, x + w - 1, y + h - 1, CAUTION);
            centered(g, font, s, x + w / 2, y + 3, CAUTION);
        } else {
            g.fill(x, y, x + w, y + h, 0xFF1A1E22);
            centered(g, font, s, x + w / 2, y + 3, 0xFF5A6066);
        }
    }
}
