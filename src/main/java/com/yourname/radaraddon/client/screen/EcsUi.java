package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.ecs2.EcsShooterKind;
import com.yourname.radaraddon.ecs2.EcsThreatClass;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * ECS-2 drawing kit on the radar workstation palette ({@link RadarWorkstationUi}: phosphor green, amber,
 * warning red, friend blue on near-black). Only fill / text / scissor: works under shaders and in the
 * layout fixture.
 */
public final class EcsUi {
    public static final int BG = RadarWorkstationUi.MIL_BG, PANEL = RadarWorkstationUi.MIL_PANEL;
    public static final int PHOS = RadarWorkstationUi.MIL_PHOS, PHOS_DIM = RadarWorkstationUi.MIL_PHOS_DIM;
    public static final int AMBER = RadarWorkstationUi.MIL_AMBER, WARN = RadarWorkstationUi.MIL_WARN;
    public static final int TEXT = RadarWorkstationUi.MIL_TEXT, MUTED = RadarWorkstationUi.MIL_MUTED;
    public static final int FRIEND = RadarWorkstationUi.MIL_FRIEND;
    public static final int CYAN = 0xFF4FE3E0, VIOLET = 0xFFB98CFF, GRID = 0x3330A050, SCOPE = 0xFF020805;

    private EcsUi() {}

    public static int alpha(int argb, int a) {
        return (Math.max(0, Math.min(255, a)) << 24) | (argb & 0x00FFFFFF);
    }

    /** Threat colour by value: green, amber, red. */
    public static int threatColor(int value) {
        return value >= 85 ? WARN : value >= 55 ? AMBER : PHOS;
    }

    public static int kindColor(EcsShooterKind k) {
        return switch (k) {
            case VLS -> CYAN;
            case FLEET_SAM -> FRIEND;
            case CIWS -> AMBER;
            case RCWS -> VIOLET;
        };
    }

    public static String kindLetter(EcsShooterKind k) {
        return switch (k) {
            case VLS -> "V";
            case FLEET_SAM -> "S";
            case CIWS -> "C";
            case RCWS -> "R";
        };
    }

    public static void text(GuiGraphics g, Font font, String s, int x, int y, int max, int color) {
        if (s == null || max <= 0) return;
        g.drawString(font, font.plainSubstrByWidth(s, max), x, y, color, false);
    }

    public static void textRight(GuiGraphics g, Font font, String s, int right, int y, int color) {
        g.drawString(font, s, right - font.width(s), y, color, false);
    }

    public static void frame(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    /** Workstation frame: shadow, dark body, header strip, phosphor corners (same look as the FCR consoles). */
    public static void milFrame(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x + 3, y + 3, x + w + 3, y + h + 3, 0x80000000);
        g.fill(x, y, x + w, y + h, BG);
        g.fill(x, y, x + w, y + 16, 0xFF050C08);
        g.fill(x + 1, y + 15, x + w - 1, y + 16, PHOS_DIM);
        frame(g, x, y, w, h, PHOS_DIM);
        int l = 10;
        for (int[] c : new int[][]{{x + 2, y + 2, 1, 1}, {x + w - 3, y + 2, -1, 1}, {x + 2, y + h - 3, 1, -1}, {x + w - 3, y + h - 3, -1, -1}}) {
            int cx = c[0], cy = c[1];
            g.fill(Math.min(cx, cx + c[2] * l), cy, Math.max(cx, cx + c[2] * l) + 1, cy + 1, PHOS);
            g.fill(cx, Math.min(cy, cy + c[3] * l), cx + 1, Math.max(cy, cy + c[3] * l) + 1, PHOS);
        }
    }

    /** Titled group box. */
    public static void group(GuiGraphics g, Font font, int x, int y, int w, int h, String title) {
        g.fill(x, y, x + w, y + h, 0x66040A06);
        frame(g, x, y, w, h, PHOS_DIM);
        if (title != null && !title.isEmpty()) {
            int tw = font.width(title) + 4;
            g.fill(x + 6, y, x + 6 + tw, y + 1, BG);
            g.drawString(font, title, x + 8, y - 4, MUTED, false);
        }
    }

    public static void bar(GuiGraphics g, int x, int y, int w, int h, double frac, int color) {
        g.fill(x, y, x + w, y + h, 0xFF0A1810);
        int f = (int) Math.round(Math.max(0, Math.min(1, frac)) * w);
        if (f > 0) g.fill(x, y, x + f, y + h, color);
    }

    /** Lamp with label: filled when lit. */
    public static int lamp(GuiGraphics g, Font font, int x, int y, String label, int color, boolean lit) {
        int w = font.width(label) + 8;
        g.fill(x, y, x + w, y + 11, lit ? alpha(color, 0x40) : 0xFF07100B);
        frame(g, x, y, w, 11, lit ? color : PHOS_DIM);
        g.drawString(font, label, x + 4, y + 2, lit ? color : MUTED, false);
        return w + 3;
    }

    public static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
        int n = Math.min(768, Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
        if (n == 0) { g.fill(x0, y0, x0 + 1, y0 + 1, color); return; }
        for (int i = 0; i <= n; i++) {
            int px = x0 + (int) Math.round((x1 - x0) * (i / (double) n));
            int py = y0 + (int) Math.round((y1 - y0) * (i / (double) n));
            g.fill(px, py, px + 1, py + 1, color);
        }
    }

    public static void dashed(GuiGraphics g, int x0, int y0, int x1, int y1, int color, int on, int off) {
        int n = Math.min(768, Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
        if (n == 0) return;
        for (int i = 0; i <= n; i++) {
            if (i % (on + off) >= on) continue;
            int px = x0 + (int) Math.round((x1 - x0) * (i / (double) n));
            int py = y0 + (int) Math.round((y1 - y0) * (i / (double) n));
            g.fill(px, py, px + 1, py + 1, color);
        }
    }

    public static void circle(GuiGraphics g, int cx, int cy, int r, int color) {
        if (r <= 0 || r > 4096) return;
        int steps = Math.max(24, Math.min(720, (int) (r * 6.3)));
        for (int i = 0; i < steps; i++) {
            double a = i * Math.PI * 2 / steps;
            int px = cx + (int) Math.round(Math.cos(a) * r), py = cy + (int) Math.round(Math.sin(a) * r);
            g.fill(px, py, px + 1, py + 1, color);
        }
    }

    public static void dashedCircle(GuiGraphics g, int cx, int cy, int r, int color, int on, int off) {
        if (r <= 0 || r > 4096) return;
        int steps = Math.max(24, Math.min(720, (int) (r * 6.3)));
        for (int i = 0; i < steps; i++) {
            if (i % (on + off) >= on) continue;
            double a = i * Math.PI * 2 / steps;
            int px = cx + (int) Math.round(Math.cos(a) * r), py = cy + (int) Math.round(Math.sin(a) * r);
            g.fill(px, py, px + 1, py + 1, color);
        }
    }

    /** Track symbol by class: diamond missile, square shell, triangle aircraft, circle drone. */
    public static void symbol(GuiGraphics g, EcsThreatClass cls, int x, int y, int color) {
        switch (cls) {
            case SHELL -> { g.fill(x - 2, y - 2, x + 2, y + 2, color); }
            case AIRCRAFT -> {
                for (int i = 0; i < 4; i++) g.fill(x - i, y - 3 + i * 2, x + i + 1, y - 1 + i * 2, color);
            }
            case DRONE -> { circle(g, x, y, 3, color); g.fill(x, y, x + 1, y + 1, color); }
            case FRIENDLY -> { g.fill(x - 2, y - 2, x + 3, y - 1, FRIEND); g.fill(x - 2, y + 2, x + 3, y + 3, FRIEND); }
            default -> {
                for (int i = 0; i <= 3; i++) {
                    g.fill(x - i, y - 3 + i, x + i + 1, y - 2 + i, color);
                    g.fill(x - i, y + 3 - i, x + i + 1, y + 4 - i, color);
                }
            }
        }
    }

    /** Selection brackets. */
    public static void brackets(GuiGraphics g, int x, int y, int r, int color) {
        int l = Math.max(2, r / 2);
        g.fill(x - r, y - r, x - r + l, y - r + 1, color); g.fill(x - r, y - r, x - r + 1, y - r + l, color);
        g.fill(x + r - l + 1, y - r, x + r + 1, y - r + 1, color); g.fill(x + r, y - r, x + r + 1, y - r + l, color);
        g.fill(x - r, y + r, x - r + l, y + r + 1, color); g.fill(x - r, y + r - l + 1, x - r + 1, y + r + 1, color);
        g.fill(x + r - l + 1, y + r, x + r + 1, y + r + 1, color); g.fill(x + r, y + r - l + 1, x + r + 1, y + r + 1, color);
    }

    /** Small weapon-family chip: letter in a coloured box, dim when only planned. */
    public static int chip(GuiGraphics g, Font font, int x, int y, EcsShooterKind k, boolean live) {
        int c = kindColor(k);
        g.fill(x, y, x + 9, y + 9, live ? alpha(c, 0xC0) : alpha(c, 0x30));
        frame(g, x, y, 9, 9, c);
        g.drawString(font, kindLetter(k), x + 2, y + 1, live ? 0xFF020805 : c, false);
        return 11;
    }

    public static String seconds(double s) {
        if (!(s >= 0) || !Double.isFinite(s)) return "--";
        return s >= 100 ? String.format(java.util.Locale.ROOT, "%.0fs", s) : String.format(java.util.Locale.ROOT, "%.1fs", s);
    }

    public static String range(double m) {
        return m >= 1000 ? String.format(java.util.Locale.ROOT, "%.1fk", m / 1000.0) : String.format(java.util.Locale.ROOT, "%.0f", m);
    }
}
