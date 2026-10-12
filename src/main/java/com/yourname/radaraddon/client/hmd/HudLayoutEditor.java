package com.yourname.radaraddon.client.hmd;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

import java.util.EnumMap;

/**
 * /hmdhud 打开时：点选 HUD 元件、拖动位置、画选中框。
 */
public final class HudLayoutEditor {

    private static final EnumMap<HudLayoutPrefs.Piece, int[]> BOX = new EnumMap<>(HudLayoutPrefs.Piece.class);
    private static HudLayoutPrefs.Piece selected = HudLayoutPrefs.Piece.MASTER;
    private static HudLayoutPrefs.Piece dragging;
    private static int dragOffX;
    private static int dragOffY;
    private static int dragW;
    private static int dragH;

    private HudLayoutEditor() {}

    public static HudLayoutPrefs.Piece selected() {
        return selected;
    }

    public static void select(HudLayoutPrefs.Piece p) {
        selected = p == null ? HudLayoutPrefs.Piece.MASTER : p;
    }

    public static void cycle(int dir) {
        HudLayoutPrefs.Piece[] all = HudLayoutPrefs.Piece.values();
        int i = selected == null ? 0 : selected.ordinal();
        selected = all[Math.floorMod(i + dir, all.length)];
    }

    public static boolean isDragging() {
        return dragging != null;
    }

    public static void clearBoxes() {
        BOX.clear();
    }

    public static void record(HudLayoutPrefs.Piece p, int x, int y, int w, int h) {
        if (p == null || w <= 0 || h <= 0) return;
        BOX.put(p, new int[]{x, y, w, h});
    }

    public static void recordCenter(HudLayoutPrefs.Piece p, int cx, int cy, int r) {
        int rad = Math.max(8, r);
        record(p, cx - rad, cy - rad, rad * 2, rad * 2);
    }

    public static HudLayoutPrefs.Piece hit(int mx, int my) {
        HudLayoutPrefs.Piece[] order = {
                HudLayoutPrefs.Piece.FOOTER,
                HudLayoutPrefs.Piece.STORES,
                HudLayoutPrefs.Piece.INFO,
                HudLayoutPrefs.Piece.WSOCCRP,
                HudLayoutPrefs.Piece.WSOARM,
                HudLayoutPrefs.Piece.WSOMAP,
                HudLayoutPrefs.Piece.WSOSLAVE,
                HudLayoutPrefs.Piece.RADAR,
                HudLayoutPrefs.Piece.ALT,
                HudLayoutPrefs.Piece.IAS,
                HudLayoutPrefs.Piece.HEADING,
                HudLayoutPrefs.Piece.RWR,
                HudLayoutPrefs.Piece.CROSS
        };
        for (HudLayoutPrefs.Piece p : order) {
            int[] b = BOX.get(p);
            if (b == null) continue;
            if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) {
                if (p == HudLayoutPrefs.Piece.RWR && !inRwrAnnulus(mx, my, b)) continue;
                return p;
            }
        }
        return null;
    }

    private static boolean inRwrAnnulus(int mx, int my, int[] b) {
        int cx = b[0] + b[2] / 2;
        int cy = b[1] + b[3] / 2;
        int r = b[2] / 2;
        double d = Math.hypot(mx - cx, my - cy);
        return d >= r - 18 && d <= r + 14;
    }

    public static boolean beginDrag(int mx, int my) {
        HudLayoutPrefs.Piece p = selected;
        if (p == null || !p.movable) return false;
        int[] b = BOX.get(p);
        if (b == null) return false;
        if (mx < b[0] || mx >= b[0] + b[2] || my < b[1] || my >= b[1] + b[3]) return false;
        if (p == HudLayoutPrefs.Piece.RADAR && HudRadarScope.hitCorner(mx, my) >= 0) return false;
        if (p == HudLayoutPrefs.Piece.WSOMAP && HudFcrMapPanel.hitCorner(mx, my) >= 0) return false;
        dragging = p;
        if (p == HudLayoutPrefs.Piece.RWR) {
            dragOffX = mx - (b[0] + b[2] / 2);
            dragOffY = my - (b[1] + b[3] / 2);
            dragW = 0;
            dragH = 0;
        } else {
            dragOffX = mx - b[0];
            dragOffY = my - b[1];
            dragW = b[2];
            dragH = b[3];
        }
        return true;
    }

    public static void drag(int mx, int my, int sw, int sh) {
        if (dragging == null) return;
        if (dragging == HudLayoutPrefs.Piece.RWR) {
            int cx = Mth.clamp(mx - dragOffX, 24, sw - 24);
            int cy = Mth.clamp(my - dragOffY, 24, sh - 24);
            HudLayoutPrefs.setPiecePos(dragging, cx, cy);
            return;
        }
        int w = Math.max(8, dragW);
        int h = Math.max(8, dragH);
        int x = Mth.clamp(mx - dragOffX, 0, Math.max(0, sw - w));
        int y = Mth.clamp(my - dragOffY, 0, Math.max(0, sh - h));
        HudLayoutPrefs.setPiecePos(dragging, x, y);
    }

    public static void endDrag() {
        if (dragging == null) return;
        dragging = null;
        HudLayoutPrefs.save();
    }

    public static void drawOverlay(GuiGraphics g, Font font, int mx, int my) {
        HudLayoutPrefs.Piece hover = hit(mx, my);
        for (var e : BOX.entrySet()) {
            HudLayoutPrefs.Piece p = e.getKey();
            int[] b = e.getValue();
            boolean on = p == selected || p == dragging;
            boolean hv = p == hover;
            if (!on && !hv) continue;
            int col = on ? 0xAAFFFFFF : 0x66FFFFFF;
            g.fill(b[0], b[1], b[0] + b[2], b[1] + 1, col);
            g.fill(b[0], b[1] + b[3] - 1, b[0] + b[2], b[1] + b[3], col);
            g.fill(b[0], b[1], b[0] + 1, b[1] + b[3], col);
            g.fill(b[0] + b[2] - 1, b[1], b[0] + b[2], b[1] + b[3], col);
            if (on) {
                String lab = p.label;
                g.fill(b[0], b[1] - 10, b[0] + font.width(lab) + 4, b[1], 0xAA020806);
                g.drawString(font, lab, b[0] + 2, b[1] - 9, 0xFF3CFF6A, false);
            }
        }
    }
}
