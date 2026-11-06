package com.yourname.radaraddon.beampd.client;

import com.yourname.radaraddon.antimissile.SeaRamMode;
import com.yourname.radaraddon.beampd.BeamPdStatus;
import com.yourname.radaraddon.beampd.BeamPdTuning;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * LZ-1 panel paint in the SeaRAM panel style (RadarWorkstationUi phosphor palette; only fill / drawString / Font.width /
 * plainSubstrByWidth, so the layout test paints it with an AWT fixture; every string cut to its column). Left: range scope
 * (600 ring, the 128 mob ring when "also mobs" is on, pointing, last target). Right: FE bar and draw per second, weather
 * efficiency, phase / dose, ECS hold and station, last target / result / kills. Bottom: four modes + the mobs switch.
 */
public final class BeamPdPanel {
    private BeamPdPanel() {}

    public static final int W = 280, H = 198;
    static final int HEAD = 16;
    static final int SCOPE_CX = 64, SCOPE_CY = 88, SCOPE_R = 54;
    static final int COL_X = 130, COL_W = W - COL_X - 8;
    public static final int BTN_Y = H - 24, BTN_H = 16, BTN_W = 50, BTN_GAP = 4, BUTTONS = 5;

    private static final int BG = RadarWorkstationUi.MIL_BG, PANEL = RadarWorkstationUi.MIL_PANEL, PHOS = RadarWorkstationUi.MIL_PHOS,
            DIM = RadarWorkstationUi.MIL_PHOS_DIM, AMBER = RadarWorkstationUi.MIL_AMBER, TEXT = RadarWorkstationUi.MIL_TEXT,
            MUTED = RadarWorkstationUi.MIL_MUTED, WARN = RadarWorkstationUi.MIL_WARN, FRIEND = RadarWorkstationUi.MIL_FRIEND;

    /** Button i (0..3 modes, 4 mobs) rectangle relative to the panel: {x, y, w, h}. */
    public static int[] buttonRect(int i) {
        int total = BUTTONS * BTN_W + (BUTTONS - 1) * BTN_GAP;
        return new int[]{(W - total) / 2 + i * (BTN_W + BTN_GAP), BTN_Y, BTN_W, BTN_H};
    }

    public static int buttonAt(double rx, double ry) {
        for (int i = 0; i < BUTTONS; i++) {
            int[] r = buttonRect(i);
            if (rx >= r[0] && rx < r[0] + r[2] && ry >= r[1] && ry < r[1] + r[3]) return i;
        }
        return -1;
    }

    public static void paint(GuiGraphics g, Font f, int x, int y, BeamPdView v, long ms, int hover) {
        g.fill(x, y, x + W, y + H, BG);
        frame(g, x, y, W, H, DIM);
        g.fill(x + 1, y + 1, x + W - 1, y + HEAD, PANEL);
        text(g, f, "小型光束近防塔 LZ", x + 6, y + 4, 150, PHOS);
        String tag = "模式 " + v.mode().label;
        text(g, f, tag, x + W - 6 - Math.min(110, f.width(tag)), y + 4, 110, v.mode() == SeaRamMode.OFF ? WARN : AMBER);
        scope(g, f, x, y, v, ms);
        column(g, f, x + COL_X, y + HEAD + 4, v);
        buttons(g, f, x, y, v, hover);
    }

    private static void scope(GuiGraphics g, Font f, int x, int y, BeamPdView v, long ms) {
        int cx = x + SCOPE_CX, cy = y + SCOPE_CY;
        g.fill(cx - SCOPE_R - 2, cy - SCOPE_R - 2, cx + SCOPE_R + 3, cy + SCOPE_R + 3, PANEL);
        ring(g, cx, cy, SCOPE_R, PHOS);
        ring(g, cx, cy, SCOPE_R / 2, DIM);
        if (v.mobs()) ring(g, cx, cy, Math.max(2, (int) Math.round(SCOPE_R * BeamPdTuning.MOB_RANGE / BeamPdTuning.RANGE)), AMBER);
        g.fill(cx - SCOPE_R, cy, cx + SCOPE_R + 1, cy + 1, 0x403CFF6A);
        g.fill(cx, cy - SCOPE_R, cx + 1, cy + SCOPE_R + 1, 0x403CFF6A);
        text(g, f, "N", cx - 2, cy - SCOPE_R + 1, 8, MUTED);
        double b = Math.toRadians(BeamPdView.bearing(v.yaw()));
        int lit = v.phase() == BeamPdTuning.P_LASING ? WARN : PHOS;
        for (int r = 3; r <= SCOPE_R - 3; r += 2) dot(g, cx + (int) Math.round(Math.sin(b) * r), cy - (int) Math.round(Math.cos(b) * r), lit);
        g.fill(cx - 2, cy - 2, cx + 3, cy + 3, TEXT);
        if (v.targetDist() >= 0) {
            double tb = Math.toRadians(BeamPdView.bearing(v.targetYaw()));
            double rr = Math.min(1.0, v.targetDist() / BeamPdTuning.RANGE) * (SCOPE_R - 3);
            int tx = cx + (int) Math.round(Math.sin(tb) * rr), ty = cy - (int) Math.round(Math.cos(tb) * rr);
            int c = v.phase() == BeamPdTuning.P_LASING && (ms / 250) % 2 == 0 ? WARN : AMBER;
            g.fill(tx - 2, ty - 2, tx + 3, ty + 3, c);
        }
        String foot = "射程 " + (int) BeamPdTuning.RANGE + (v.mobs() ? " · 生物 " + (int) BeamPdTuning.MOB_RANGE : "");
        text(g, f, foot, x + 8, cy + SCOPE_R + 6, SCOPE_CX * 2 - 10, MUTED);
    }

    private static void column(GuiGraphics g, Font f, int x, int y, BeamPdView v) {
        int line = 11;
        boolean power = v.energyK() * 1000 >= BeamPdTuning.FE_FIRE;
        text(g, f, "电量 " + v.energyK() + "k/" + v.capK() + "k", x, y, 82, power ? TEXT : WARN);
        int bx = x + 86, bw = COL_W - 86;
        g.fill(bx, y + 2, bx + bw, y + 7, PANEL);
        frame(g, bx, y + 2, bw, 5, DIM);
        int fw = v.capK() > 0 ? Math.round(bw * Math.min(1f, v.energyK() / (float) v.capK())) : 0;
        if (fw > 2) g.fill(bx + 1, y + 3, bx + fw - 1, y + 6, power ? PHOS : WARN);
        y += line;
        text(g, f, "耗电 " + v.drawPerSec() + " FE/s", x, y, COL_W, v.drawPerSec() > 0 ? AMBER : MUTED);
        y += line;
        int wp = v.weatherPct();
        text(g, f, "天气 " + BeamPdStatus.weatherLabel(wp) + " · 效能 " + wp + "%", x, y, COL_W, wp >= 100 ? PHOS : wp >= 50 ? AMBER : WARN);
        y += line;
        String st = "状态 " + BeamPdStatus.phaseLabel(v.phase()) + (v.phase() == BeamPdTuning.P_LASING && v.dosePct() > 0 ? " · 毁伤 " + v.dosePct() + "%" : "");
        text(g, f, st, x, y, COL_W, v.phase() == BeamPdTuning.P_LASING ? WARN : TEXT);
        y += line;
        text(g, f, "指向 " + String.format("%03d° 俯仰 %d°", BeamPdView.bearing(v.yaw()), Math.round(v.pitch())), x, y, COL_W, TEXT);
        y += line + 3;
        if (v.leased()) {
            text(g, f, String.format("ECS 接管 · 剩 %.1fs", v.leaseLeft() / 20f), x, y, COL_W, FRIEND);
            y += line;
            text(g, f, String.format("交战站 Δ%+d,%+d,%+d", v.ecsDx(), v.ecsDy(), v.ecsDz()), x, y, COL_W, FRIEND);
        } else {
            text(g, f, "ECS 未接管", x, y, COL_W, MUTED);
            y += line;
            text(g, f, "本地 " + v.mode().label + " · " + hint(v.mode()), x, y, COL_W, TEXT);
        }
        y += line + 3;
        if (v.targetDist() >= 0) {
            text(g, f, String.format("最近目标 %d 格 %03d°", v.targetDist(), BeamPdView.bearing(v.targetYaw())), x, y, COL_W, AMBER);
        } else {
            text(g, f, "最近目标 —", x, y, COL_W, MUTED);
        }
        y += line;
        int rc = v.result() == BeamPdStatus.R_KILLED ? PHOS : v.result() == BeamPdStatus.R_NONE ? MUTED
                : v.result() == BeamPdStatus.R_FRIENDLY ? FRIEND : AMBER;
        text(g, f, "结果 " + BeamPdStatus.resultLabel(v.result()), x, y, COL_W, rc);
        y += line;
        text(g, f, "来源 " + BeamPdStatus.sourceLabel(v.source()) + " · 击毁 " + v.kills(), x, y, COL_W, MUTED);
    }

    static String hint(SeaRamMode m) {
        return switch (m) {
            case AUTO -> "自主拦截";
            case ECS -> "等交战站";
            case REDSTONE -> "脉冲照射";
            case OFF -> "不照射";
        };
    }

    private static void buttons(GuiGraphics g, Font f, int x, int y, BeamPdView v, int hover) {
        for (int i = 0; i < BUTTONS; i++) {
            int[] r = buttonRect(i);
            int bx = x + r[0], by = y + r[1];
            boolean sel = i < 4 ? v.mode().code == i : v.mobs();
            g.fill(bx, by, bx + r[2], by + r[3], sel ? 0xFF0A2818 : hover == i ? 0xFF142820 : 0xFF0C1810);
            frame(g, bx, by, r[2], r[3], sel ? (i < 4 ? PHOS : AMBER) : DIM);
            String s = i < 4 ? SeaRamMode.fromCode(i).label : (v.mobs() ? "生物:开" : "生物:关");
            int tw = Math.min(r[2] - 4, f.width(s));
            text(g, f, s, bx + (r[2] - tw) / 2, by + 4, r[2] - 4, sel ? (i < 4 ? PHOS : AMBER) : TEXT);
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

    private static void dot(GuiGraphics g, int x, int y, int c) { g.fill(x, y, x + 1, y + 1, c); }

    private static void ring(GuiGraphics g, int cx, int cy, int r, int c) {
        int n = Math.max(24, r * 4);
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n;
            dot(g, cx + (int) Math.round(Math.cos(a) * r), cy + (int) Math.round(Math.sin(a) * r), c);
        }
    }
}
