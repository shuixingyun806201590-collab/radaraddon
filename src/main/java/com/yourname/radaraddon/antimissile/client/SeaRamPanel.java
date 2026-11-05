package com.yourname.radaraddon.antimissile.client;

import com.yourname.radaraddon.antimissile.SeaRamBlockEntity;
import com.yourname.radaraddon.antimissile.SeaRamControl;
import com.yourname.radaraddon.antimissile.SeaRamGeometry;
import com.yourname.radaraddon.antimissile.SeaRamMode;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * RAM-1 SeaRAM panel paint, RadarWorkstationUi phosphor palette (as the CIWS / RCWS consoles). Only GuiGraphics.fill /
 * drawString and Font.width / plainSubstrByWidth, so the layout test paints it with an AWT fixture. Every string is cut to
 * its column; nothing is drawn outside W x H. Top-level (Screen path).
 * <p>
 * Left: range scope (north up) with the interceptor seek circle (400), the ECS minimum launch distance (30), the box
 * pointing and the last target. Right: 11-cell magazine 4-3-4, cooldown, pointing, ECS hold, last target / result.
 * Bottom: the four mode buttons (vanilla container button ids = SeaRamMode codes).
 */
public final class SeaRamPanel {
    private SeaRamPanel() {}

    public static final int W = 280, H = 186;
    static final int HEAD = 16;
    static final int SCOPE_CX = 64, SCOPE_CY = 86, SCOPE_R = 54;
    static final int COL_X = 130, COL_W = W - COL_X - 8;
    public static final int BTN_Y = H - 24, BTN_H = 16, BTN_W = 62, BTN_GAP = 6;
    /** Seek reach drawn as the outer ring (ApsInterceptorGuidance.MAX_SEEK_M for the plain interceptor). */
    public static final int REACH = 400, MIN_ECS = 30;

    private static final int BG = RadarWorkstationUi.MIL_BG, PANEL = RadarWorkstationUi.MIL_PANEL, PHOS = RadarWorkstationUi.MIL_PHOS,
            DIM = RadarWorkstationUi.MIL_PHOS_DIM, AMBER = RadarWorkstationUi.MIL_AMBER, TEXT = RadarWorkstationUi.MIL_TEXT,
            MUTED = RadarWorkstationUi.MIL_MUTED, WARN = RadarWorkstationUi.MIL_WARN, FRIEND = RadarWorkstationUi.MIL_FRIEND;

    /** Mode button i rectangle relative to the panel: {x, y, w, h}. */
    public static int[] modeRect(int i) {
        int total = 4 * BTN_W + 3 * BTN_GAP;
        int x0 = (W - total) / 2;
        return new int[]{x0 + i * (BTN_W + BTN_GAP), BTN_Y, BTN_W, BTN_H};
    }

    /** Mode button under a panel-relative point, or -1. */
    public static int modeAt(double rx, double ry) {
        for (int i = 0; i < 4; i++) {
            int[] r = modeRect(i);
            if (rx >= r[0] && rx < r[0] + r[2] && ry >= r[1] && ry < r[1] + r[3]) return i;
        }
        return -1;
    }

    public static void paint(GuiGraphics g, Font f, int x, int y, SeaRamView v, long ms, int hover) {
        g.fill(x, y, x + W, y + H, BG);
        frame(g, x, y, W, H, DIM);
        g.fill(x + 1, y + 1, x + W - 1, y + HEAD, PANEL);
        text(g, f, "SeaRAM 海拉姆近程反导", x + 6, y + 4, 150, PHOS);
        String tag = "模式 " + v.mode().label;
        text(g, f, tag, x + W - 6 - Math.min(110, f.width(tag)), y + 4, 110, v.mode() == SeaRamMode.OFF ? WARN : AMBER);

        scope(g, f, x, y, v, ms);
        column(g, f, x + COL_X, y + HEAD + 4, v);
        buttons(g, f, x, y, v.mode(), hover);
    }

    private static void scope(GuiGraphics g, Font f, int x, int y, SeaRamView v, long ms) {
        int cx = x + SCOPE_CX, cy = y + SCOPE_CY;
        g.fill(cx - SCOPE_R - 2, cy - SCOPE_R - 2, cx + SCOPE_R + 3, cy + SCOPE_R + 3, PANEL);
        ring(g, cx, cy, SCOPE_R, PHOS);
        ring(g, cx, cy, SCOPE_R / 2, DIM);
        ring(g, cx, cy, Math.max(2, Math.round(SCOPE_R * (float) MIN_ECS / REACH)), AMBER);
        g.fill(cx - SCOPE_R, cy, cx + SCOPE_R + 1, cy + 1, 0x403CFF6A);
        g.fill(cx, cy - SCOPE_R, cx + 1, cy + SCOPE_R + 1, 0x403CFF6A);
        text(g, f, "N", cx - 2, cy - SCOPE_R - 1 + 2, 8, MUTED);
        text(g, f, REACH + "", cx + SCOPE_R - 18, cy + 3, 20, DIM);
        // Box pointing.
        double b = Math.toRadians(SeaRamView.bearing(v.yaw()));
        for (int r = 3; r <= SCOPE_R - 3; r += 2) dot(g, cx + (int) Math.round(Math.sin(b) * r), cy - (int) Math.round(Math.cos(b) * r), PHOS);
        g.fill(cx - 2, cy - 2, cx + 3, cy + 3, TEXT);
        // Last target.
        if (v.targetDist() >= 0) {
            double tb = Math.toRadians(SeaRamView.bearing(v.targetYaw()));
            double rr = Math.min(1.0, v.targetDist() / (double) REACH) * (SCOPE_R - 3);
            int tx = cx + (int) Math.round(Math.sin(tb) * rr), ty = cy - (int) Math.round(Math.cos(tb) * rr);
            int c = v.shotAge() >= 0 && v.shotAge() < 60 && (ms / 250) % 2 == 0 ? WARN : AMBER;
            g.fill(tx - 2, ty - 2, tx + 3, ty + 3, c);
        }
        text(g, f, "射程 " + REACH + " · 内圈 " + MIN_ECS, x + 8, cy + SCOPE_R + 6, SCOPE_CX * 2 - 10, MUTED);
    }

    private static void column(GuiGraphics g, Font f, int x, int y, SeaRamView v) {
        int line = 11;
        int ammo = Math.max(0, Math.min(SeaRamGeometry.CELLS, v.ammo()));
        text(g, f, "弹仓 " + ammo + "/" + SeaRamGeometry.CELLS, x, y, 60, ammo == 0 ? WARN : TEXT);
        magazine(g, x + 64, y - 1, ammo);
        y += 30;
        float cdS = v.cooldown() / 20f, maxS = SeaRamBlockEntity.COOLDOWN_TICKS / 20f;
        text(g, f, String.format("冷却 %.1fs", cdS), x, y, 60, v.cooldown() > 0 ? AMBER : PHOS);
        int bx = x + 64, bw = COL_W - 64;
        g.fill(bx, y + 2, bx + bw, y + 7, PANEL);
        frame(g, bx, y + 2, bw, 5, DIM);
        int fillW = v.cooldown() > 0 ? Math.round(bw * Math.min(1f, cdS / maxS)) : bw;
        g.fill(bx + 1, y + 3, bx + Math.max(1, fillW - 1), y + 6, v.cooldown() > 0 ? AMBER : PHOS);
        y += line;
        text(g, f, "指向 " + String.format("%03d° 俯仰 %d°", SeaRamView.bearing(v.yaw()), Math.round(v.pitch())), x, y, COL_W, TEXT);
        y += line + 3;
        if (v.leased()) {
            text(g, f, String.format("ECS 接管 · 剩 %.1fs", v.leaseLeft() / 20f), x, y, COL_W, FRIEND);
            y += line;
            text(g, f, String.format("交战站 Δ%+d,%+d,%+d", v.ecsDx(), v.ecsDy(), v.ecsDz()), x, y, COL_W, FRIEND);
        } else {
            text(g, f, "ECS 未接管", x, y, COL_W, MUTED);
            y += line;
            text(g, f, "本地 " + v.mode().label + " · " + hint(v.mode()), x, y, COL_W, v.mode() == SeaRamMode.ECS ? WARN : TEXT);
        }
        y += line + 3;
        if (v.targetDist() >= 0) {
            text(g, f, String.format("最近目标 %d 格 %03d°", v.targetDist(), SeaRamView.bearing(v.targetYaw())), x, y, COL_W, AMBER);
        } else {
            text(g, f, "最近目标 —", x, y, COL_W, MUTED);
        }
        y += line;
        int rc = v.result() == SeaRamControl.R_LAUNCHED ? PHOS : v.result() == SeaRamControl.R_NONE ? MUTED
                : v.result() == SeaRamControl.R_FRIENDLY ? FRIEND : AMBER;
        text(g, f, "结果 " + SeaRamControl.resultLabel(v.result()), x, y, COL_W, rc);
        y += line;
        String age = v.shotAge() >= 0 ? String.format(" · 上发 %.1fs 前", v.shotAge() / 20f) : "";
        text(g, f, "来源 " + SeaRamControl.sourceLabel(v.source()) + age, x, y, COL_W, MUTED);
        y += line;
        text(g, f, "红石 " + (v.powered() ? "有信号" : "无信号"), x, y, COL_W, v.powered() ? AMBER : MUTED);
    }

    static String hint(SeaRamMode m) {
        return switch (m) {
            case AUTO -> "自己拦截";
            case ECS -> "未接管不开火";
            case REDSTONE -> "脉冲发射";
            case OFF -> "不发射";
        };
    }

    /** 11 cells as on the box, 4-3-4, fired from the top-left; loaded cells lit. */
    private static void magazine(GuiGraphics g, int x, int y, int ammo) {
        int cw = 12, ch = 7, gap = 2;
        int[] rows = {4, 3, 4};
        int cell = 0;
        for (int r = 0; r < rows.length; r++) {
            int off = (4 - rows[r]) * (cw + gap) / 2;
            for (int c = 0; c < rows[r]; c++, cell++) {
                int cx = x + off + c * (cw + gap), cy = y + r * (ch + gap);
                boolean loaded = SeaRamControl.cellLoaded(cell, ammo);
                g.fill(cx, cy, cx + cw, cy + ch, loaded ? DIM : PANEL);
                frame(g, cx, cy, cw, ch, loaded ? PHOS : MUTED);
                if (cell == SeaRamGeometry.CELLS - ammo && ammo > 0) g.fill(cx + 4, cy + 2, cx + cw - 4, cy + ch - 2, AMBER);
            }
        }
    }

    private static void buttons(GuiGraphics g, Font f, int x, int y, SeaRamMode cur, int hover) {
        for (SeaRamMode m : SeaRamMode.values()) {
            int[] r = modeRect(m.code);
            int bx = x + r[0], by = y + r[1];
            boolean sel = m == cur;
            g.fill(bx, by, bx + r[2], by + r[3], sel ? 0xFF0A2818 : hover == m.code ? 0xFF142820 : 0xFF0C1810);
            frame(g, bx, by, r[2], r[3], sel ? PHOS : DIM);
            String s = m.label;
            int tw = Math.min(r[2] - 4, f.width(s));
            text(g, f, s, bx + (r[2] - tw) / 2, by + 4, r[2] - 4, sel ? PHOS : TEXT);
        }
    }

    private static void text(GuiGraphics g, Font f, String s, int x, int y, int maxW, int color) {
        String cut = f.width(s) <= maxW ? s : f.plainSubstrByWidth(s, maxW);
        g.drawString(f, cut, x, y, color, false);
    }

    private static void frame(GuiGraphics g, int x, int y, int w, int h, int c) {
        g.fill(x, y, x + w, y + 1, c);
        g.fill(x, y + h - 1, x + w, y + h, c);
        g.fill(x, y, x + 1, y + h, c);
        g.fill(x + w - 1, y, x + w, y + h, c);
    }

    private static void dot(GuiGraphics g, int x, int y, int c) {
        g.fill(x, y, x + 1, y + 1, c);
    }

    private static void ring(GuiGraphics g, int cx, int cy, int r, int c) {
        int n = Math.max(24, r * 4);
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n;
            dot(g, cx + (int) Math.round(Math.cos(a) * r), cy + (int) Math.round(Math.sin(a) * r), c);
        }
    }
}
