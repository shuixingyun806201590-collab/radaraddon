package com.yourname.radaraddon.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * 武器官 MPD：F-15E / DCS WSO 琥珀磷光 + 灰框，不用驾驶员青绿 CRT。
 */
public final class WsoTheme {

    public static final int BG = 0xFF0A0806;
    public static final int PANEL = 0xFF14100C;
    public static final int WELL = 0xFF080604;
    public static final int AMBER = 0xFFE8A830;
    public static final int AMBER_DIM = 0xFF8A6020;
    public static final int AMBER_GLOW = 0x44E8A830;
    public static final int TEXT = 0xFFE8D8B0;
    public static final int MUTED = 0xFF8A7860;
    public static final int WARN = 0xFFFF6040;
    public static final int FRIEND = 0xFF3D8BFF;
    public static final int BRASS = 0xFFC4A35A;
    public static final int ROW_HOVER = 0x33E8A830;
    public static final int ROW_SEL = 0x55A07020;

    private WsoTheme() {}

    public static void drawFrame(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x + 3, y + 3, x + w + 3, y + h + 3, 0x80000000);
        g.fill(x, y, x + w, y + h, BG);
        for (int i = 18; i < h - 2; i += 3) {
            g.fill(x + 2, y + i, x + w - 2, y + i + 1, 0x12E8A830);
        }
        g.fill(x + 4, y + 18, x + w / 5, y + 20, 0x28FFFFFF);
        g.fill(x, y, x + w, y + 16, 0xFF120E0A);
        g.fill(x + 1, y + 15, x + w - 1, y + 16, AMBER_DIM);
        g.fill(x, y, x + w, y + 1, BRASS);
        g.fill(x, y + h - 1, x + w, y + h, BRASS);
        g.fill(x, y, x + 1, y + h, BRASS);
        g.fill(x + w - 1, y, x + w, y + h, BRASS);
        int L = 10;
        g.fill(x + 2, y + 2, x + 2 + L, y + 3, AMBER);
        g.fill(x + 2, y + 2, x + 3, y + 2 + L, AMBER);
        g.fill(x + w - 2 - L, y + 2, x + w - 2, y + 3, AMBER);
        g.fill(x + w - 3, y + 2, x + w - 2, y + 2 + L, AMBER);
        g.fill(x + 2, y + h - 3, x + 2 + L, y + h - 2, AMBER);
        g.fill(x + 2, y + h - 2 - L, x + 3, y + h - 2, AMBER);
        g.fill(x + w - 2 - L, y + h - 3, x + w - 2, y + h - 2, AMBER);
        g.fill(x + w - 3, y + h - 2 - L, x + w - 2, y + h - 2, AMBER);
        g.fill(x + 2, y + 17, x + w - 2, y + 18, 0x33E8A830);
    }

    public static void drawOsbRail(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, PANEL);
        g.fill(x, y, x + w, y + 1, AMBER_DIM);
        g.fill(x + 8, y + 3, x + 9, y + h - 3, AMBER_DIM);
        g.fill(x + w - 9, y + 3, x + w - 8, y + h - 3, AMBER_DIM);
    }

    public static void drawMpd(GuiGraphics g, Font font, int x, int y, int w, int h, String title) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF2A2014);
        g.fill(x, y, x + w, y + h, WELL);
        g.fill(x + 2, y + 2, x + w / 4, y + 4, 0x22FFFFFF);
        for (int i = 4; i < h - 2; i += 4) {
            g.fill(x + 2, y + i, x + w - 2, y + i + 1, 0x10E8A830);
        }
        long t = System.currentTimeMillis();
        int sweep = 4 + (int) ((t / 18) % Math.max(1, h - 8));
        g.fill(x + 2, y + sweep, x + w - 2, y + sweep + 2, 0x28E8A830);
        g.fill(x, y, x + w, y + 1, AMBER);
        g.fill(x, y + h - 1, x + w, y + h, AMBER_DIM);
        g.fill(x, y, x + 1, y + h, AMBER_DIM);
        g.fill(x + w - 1, y, x + w, y + h, AMBER);
        int ticks = 5;
        for (int i = 0; i < ticks; i++) {
            int tx = x + 8 + i * Math.max(8, (w - 16) / Math.max(1, ticks - 1));
            g.fill(tx, y - 2, tx + 4, y, AMBER);
            g.fill(tx, y + h, tx + 4, y + h + 2, AMBER_DIM);
        }
        for (int i = 0; i < 4; i++) {
            int ty = y + 10 + i * Math.max(8, (h - 20) / 3);
            g.fill(x - 2, ty, x, ty + 4, AMBER_DIM);
            g.fill(x + w, ty, x + w + 2, ty + 4, AMBER);
        }
        if (title != null && !title.isEmpty() && font != null) {
            g.drawString(font, title, x + 4, y + 3, MUTED, false);
        }
    }

    public static void drawSection(GuiGraphics g, Font font, String label, int x, int y, int w) {
        g.fill(x, y, x + w, y + 11, 0x880E0A06);
        g.fill(x, y, x + 2, y + 11, AMBER);
        g.drawString(font, label, x + 5, y + 2, AMBER, false);
    }

    public static void drawStandby(GuiGraphics g, Font font, int x, int y, int w, int h, String detail) {
        g.fill(x, y, x + w, y + h, 0xEE080604);
        for (int i = 0; i < h; i += 4) {
            g.fill(x + 2, y + i, x + w - 2, y + i + 1, 0x12E8A830);
        }
        g.drawCenteredString(font, "WSO STANDBY", x + w / 2, y + h / 2 - 10, MUTED);
        if (detail != null && !detail.isEmpty()) {
            g.drawCenteredString(font, detail, x + w / 2, y + h / 2 + 2, TEXT);
        }
        g.drawCenteredString(font, "PWR TO START", x + w / 2, y + h / 2 + 16, AMBER_DIM);
    }

    public static void lamp(GuiGraphics g, Font font, int x, int y, String lab, boolean on, int col) {
        int fill = on ? col : 0xFF1A1410;
        g.fill(x, y, x + 10, y + 10, fill);
        g.fill(x, y, x + 10, y + 1, on ? 0x88FFFFFF : AMBER_DIM);
        g.fill(x, y, x + 1, y + 10, AMBER_DIM);
        g.fill(x + 9, y, x + 10, y + 10, AMBER_DIM);
        g.fill(x, y + 9, x + 10, y + 10, AMBER_DIM);
        g.drawString(font, lab, x + 12, y + 1, on ? col : MUTED, false);
    }

    public static void progressBar(GuiGraphics g, int x, int y, int w, int h, float t01, int col) {
        float t = t01 < 0f ? 0f : Math.min(1f, t01);
        g.fill(x, y, x + w, y + h, 0xFF1A1410);
        g.fill(x, y, x + w, y + 1, AMBER_DIM);
        g.fill(x, y + h - 1, x + w, y + h, AMBER_DIM);
        int fw = Math.max(0, Math.round(w * t));
        if (fw > 0) g.fill(x, y, x + fw, y + h, col);
        g.fill(x + Math.max(0, fw - 1), y, x + fw + 1, y + h, 0x66FFFFFF);
    }

    public static void hdgNeedle(GuiGraphics g, Font font, int x, int y, int w, int h, float errDeg) {
        g.fill(x, y, x + w, y + h, WELL);
        g.fill(x, y, x + w, y + 1, AMBER_DIM);
        int mid = x + w / 2;
        g.fill(mid, y + 2, mid + 1, y + h - 2, AMBER_DIM);
        int nx = mid + Math.round(Math.max(-1f, Math.min(1f, errDeg / 40f)) * (w / 2f - 6));
        g.fill(nx - 3, y + 3, nx + 4, y + h - 3, AMBER);
        if (font != null && h >= 18) {
            String lab = Math.abs(errDeg) < 1.5f ? "OK" : (errDeg > 0 ? "R" : "L");
            g.drawCenteredString(font, lab, x + w / 2, y + 2, MUTED);
        }
    }

    public static void altTape(GuiGraphics g, Font font, int x, int y, int w, int h, float now, float want) {
        g.fill(x, y, x + w, y + h, WELL);
        float span = Math.max(80f, Math.abs(want - now) * 2f + 40f);
        float lo = Math.min(now, want) - span * 0.25f;
        float hi = Math.max(now, want) + span * 0.25f;
        float den = Math.max(1f, hi - lo);
        int ny = y + h - 2 - Math.round((now - lo) / den * (h - 4));
        int wy = y + h - 2 - Math.round((want - lo) / den * (h - 4));
        g.fill(x + 2, wy, x + w - 2, wy + 2, AMBER);
        g.fill(x + 3, ny - 1, x + w - 3, ny + 2, TEXT);
        g.drawString(font, String.format("%.0f", (double) now), x + 3, Math.max(y + 1, ny - 10), TEXT, false);
    }

    public static void statusLamp(GuiGraphics g, Font font, int x, int y, int w, int h, String lab, int fill, int text) {
        g.fill(x, y, x + w, y + h, fill);
        g.fill(x, y, x + w, y + 1, 0x66FFFFFF);
        g.fill(x, y, x + 1, y + h, AMBER_DIM);
        g.fill(x + w - 1, y, x + w, y + h, AMBER);
        g.drawCenteredString(font, lab, x + w / 2, y + Math.max(1, (h - 8) / 2), text);
    }

    /** F-15 OSB：直角琥珀软键。 */
    public static class OsbKey extends RadarGuiTheme.StyledButton {
        private final java.util.function.BooleanSupplier selectedSupplier;
        private long invertUntil;

        public OsbKey(int x, int y, int w, int h, Component msg, Button.OnPress onPress) {
            this(x, y, w, h, msg, onPress, null);
        }

        public OsbKey(int x, int y, int w, int h, Component msg, Button.OnPress onPress,
                      java.util.function.BooleanSupplier selectedSupplier) {
            super(x, y, w, h, msg, btn -> {
                if (btn instanceof OsbKey osb) osb.invertUntil = System.currentTimeMillis() + 100L;
                onPress.onPress(btn);
            });
            this.selectedSupplier = selectedSupplier;
        }

        @Override
        protected boolean isSelected() {
            return selectedSupplier != null && selectedSupplier.getAsBoolean();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            if (!this.visible) return;
            boolean hovered = this.isHoveredOrFocused();
            boolean selected = isSelected();
            boolean invert = System.currentTimeMillis() < invertUntil;
            int x = this.getX(), y = this.getY(), w = this.getWidth(), h = this.getHeight();
            int fill;
            int border;
            int textCol;
            if (!this.active) {
                fill = 0xFF14110E;
                border = 0xFF3A3A44;
                textCol = 0xFF666666;
            } else if (invert) {
                fill = AMBER;
                border = 0xFFFFFFFF;
                textCol = 0xFF120E0A;
            } else if (selected) {
                fill = 0xFF5A3810;
                border = AMBER;
                textCol = 0xFFFFFFFF;
            } else if (hovered) {
                fill = 0xFF2A2014;
                border = AMBER;
                textCol = 0xFFFFFFFF;
            } else {
                fill = 0xFF14100C;
                border = 0xFF6A5030;
                textCol = TEXT;
            }
            g.fill(x, y, x + w, y + h, fill);
            g.fill(x, y, x + w, y + 1, border);
            g.fill(x, y + h - 1, x + w, y + h, border);
            g.fill(x, y, x + 1, y + h, border);
            g.fill(x + w - 1, y, x + w, y + h, border);
            if (selected && !invert) {
                g.fill(x + 2, y + h - 3, x + w - 2, y + h - 1, AMBER);
            }
            g.drawCenteredString(Minecraft.getInstance().font, this.getMessage(),
                    x + w / 2, y + (h - 8) / 2, textCol);
        }
    }
}
