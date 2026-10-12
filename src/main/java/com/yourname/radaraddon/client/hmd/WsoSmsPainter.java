package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.client.screen.WsoTheme;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.List;

/**
 * F-15E SMS 式机背挂架图：机头向上，左右挂点。
 */
public final class WsoSmsPainter {

    private WsoSmsPainter() {}

    public static int hitStore(int mx, int my, int x, int y, int w, int h,
                               List<AirbornePylonSnap> pylons, int selectedStore) {
        List<StoresVisuals.Group> groups = StoresVisuals.group(pylons);
        if (groups.isEmpty()) return -1;
        int[] box = new int[4];
        for (int i = 0; i < groups.size(); i++) {
            stationBox(x, y, w, h, i, groups.size(), box);
            if (mx >= box[0] && mx < box[2] && my >= box[1] && my < box[3]) {
                return groups.get(i).selectIndex();
            }
        }
        return -1;
    }

    public static void paintGui(GuiGraphics g, Font font, int x, int y, int w, int h,
                                List<AirbornePylonSnap> pylons, int selectedStore, int mx, int my) {
        g.fill(x, y, x + w, y + h, WsoTheme.WELL);
        List<StoresVisuals.Group> groups = StoresVisuals.group(pylons);
        drawAirframe(g, x, y, w, h, WsoTheme.AMBER_DIM);
        if (groups.isEmpty()) {
            g.drawCenteredString(font, "NO STORES", x + w / 2, y + h / 2 - 4, WsoTheme.MUTED);
            return;
        }
        int giSel = StoresVisuals.groupIndexOf(groups, selectedStore);
        int[] box = new int[4];
        for (int i = 0; i < groups.size(); i++) {
            StoresVisuals.Group gp = groups.get(i);
            stationBox(x, y, w, h, i, groups.size(), box);
            boolean hover = mx >= box[0] && mx < box[2] && my >= box[1] && my < box[3];
            boolean sel = i == giSel;
            int bw = box[2] - box[0];
            int bh = box[3] - box[1];
            int fill = !gp.loaded() ? 0xFF181410
                    : (sel ? 0xAA8A6020 : (hover ? 0x55E8A830 : 0xFF1A140E));
            g.fill(box[0], box[1], box[2], box[3], fill);
            g.fill(box[0], box[1], box[2], box[1] + 1, sel ? WsoTheme.AMBER : WsoTheme.AMBER_DIM);
            g.fill(box[0], box[3] - 1, box[2], box[3], sel ? WsoTheme.AMBER : WsoTheme.AMBER_DIM);
            g.fill(box[0], box[1], box[0] + 1, box[3], sel ? WsoTheme.AMBER : WsoTheme.AMBER_DIM);
            g.fill(box[2] - 1, box[1], box[2], box[3], sel ? WsoTheme.AMBER : WsoTheme.AMBER_DIM);
            int icon = Math.min(16, Math.min(bw, bh) - 4);
            StoresVisuals.blitIcon(g, gp.kind(), box[0] + (bw - icon) / 2, box[1] + 2, icon, !gp.loaded());
            String tag = tagOf(gp);
            int col = gp.loaded() ? (sel ? 0xFF120E0A : WsoTheme.TEXT) : WsoTheme.MUTED;
            if (sel) {
                g.drawString(font, tag, box[0] + Math.max(1, (bw - font.width(tag)) / 2),
                        box[3] - 10, WsoTheme.AMBER, false);
            } else {
                g.drawString(font, tag, box[0] + Math.max(1, (bw - font.width(tag)) / 2),
                        box[3] - 10, col, false);
            }
        }
    }

    public static void paintHud(GuiGraphics g, Font font, int x, int y, int w, int h,
                                List<AirbornePylonSnap> pylons, int selectedStore, float alpha) {
        int col = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.7f);
        HmdSymbology.corners(g, x, y, w, h, 5, col);
        drawAirframe(g, x, y, w, h, col);
        List<StoresVisuals.Group> groups = StoresVisuals.group(pylons);
        if (groups.isEmpty()) return;
        int giSel = StoresVisuals.groupIndexOf(groups, selectedStore);
        int[] box = new int[4];
        for (int i = 0; i < groups.size(); i++) {
            StoresVisuals.Group gp = groups.get(i);
            stationBox(x, y, w, h, i, groups.size(), box);
            int c = i == giSel
                    ? HmdSymbology.withAlpha(HmdSymbology.CUE, alpha)
                    : HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * (gp.loaded() ? 0.85f : 0.35f));
            g.fill(box[0], box[1], box[2], box[3], HmdSymbology.withAlpha(0xFF1A140E, alpha * 0.35f));
            HmdSymbology.hLine(g, box[0], box[2] - 1, box[1], c);
            HmdSymbology.hLine(g, box[0], box[2] - 1, box[3] - 1, c);
            if (i == giSel) {
                String tag = tagOf(gp);
                HmdSymbology.text(g, font, tag, box[0], box[3] + 1, c);
            }
        }
    }

    private static String tagOf(StoresVisuals.Group gp) {
        String t = StoresVisuals.typeName(gp.kind());
        if (t.length() > 4) t = t.substring(0, 4);
        if (gp.ammo() > 1) t = t + "x" + gp.ammo();
        return t;
    }

    private static void drawAirframe(GuiGraphics g, int x, int y, int w, int h, int col) {
        int cx = x + w / 2;
        int nose = y + 8;
        int tail = y + h - 10;
        int wingY = y + h / 2 - 2;
        g.fill(cx - 1, nose, cx + 2, tail, col);
        g.fill(cx - 10, wingY, cx + 11, wingY + 2, col);
        g.fill(cx - 4, tail - 6, cx + 5, tail - 4, col);
        g.fill(cx - 2, nose, cx + 3, nose + 3, col);
    }

    private static void stationBox(int x, int y, int w, int h, int i, int n, int[] out) {
        int cx = x + w / 2;
        int wingY = y + h / 2 - 10;
        int slotW = Math.max(16, Math.min(28, (w - 20) / Math.max(2, (n + 1) / 2)));
        int slotH = 22;
        boolean left = i % 2 == 0;
        int row = i / 2;
        int dx = 12 + row * (slotW + 3);
        int sx = left ? cx - dx - slotW : cx + dx;
        int sy = wingY - slotH / 2 + (row % 2) * 2;
        out[0] = sx;
        out[1] = sy;
        out[2] = sx + slotW;
        out[3] = sy + slotH;
    }
}
