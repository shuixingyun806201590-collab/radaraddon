package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.ew.EwPodSnap;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

public final class EwHudStrip {
    private EwHudStrip() {}

    public static void draw(GuiGraphics g, Font font, EwPodSnap ew, int x, int y, float alpha) {
        if (ew == null || !ew.hasEw) return;
        int a = Math.max(40, Math.min(255, Math.round(alpha * 220)));
        int bg = (a << 24) | 0x101410;
        g.fill(x, y, x + 92, y + 22, bg);
        int col = switch (ew.mode) {
            case EA -> 0xFFFF6644;
            case EP -> 0xFF66FFAA;
            case GST -> 0xFF88CCFF;
            default -> 0xFF888888;
        };
        col = (a << 24) | (col & 0xFFFFFF);
        g.drawString(font, "EW " + ew.mode.hudTag(), x + 3, y + 2, col, false);
        int bar = Math.max(0, Math.min(86, (int) Math.round(86 * ew.fePct / 100.0)));
        g.fill(x + 3, y + 12, x + 89, y + 16, 0x66000000);
        g.fill(x + 3, y + 12, x + 3 + bar, y + 16, 0xFF44CC66);
        if (ew.hasDesignate) {
            g.drawString(font, "SRC", x + 70, y + 2, 0xFFFFEE88, false);
        }
    }
}
