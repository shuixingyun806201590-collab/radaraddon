package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import com.yourname.radaraddon.munition.MunitionLoad;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/**
 * 思索注油机：布局跟注油界面 400×236 同一套。必须顶层类，不引用注油屏。
 */
public final class LessonFuelerPainter {

    public static final int NW = 400;
    public static final int NH = 236;

    private LessonFuelerPainter() {}

    public static boolean uses(LessonPlayer p) {
        return p != null && "fueler".equals(p.gui);
    }

    public static void paintNative(GuiGraphics g, Font font, LessonPlayer p) {
        g.fill(0, 0, NW, NH, 0xFF0C100E);
        int edge = RadarWorkstationUi.MIL_PHOS_DIM;
        g.fill(0, 0, NW, 1, edge);
        g.fill(0, NH - 1, NW, NH, edge);
        g.fill(0, 0, 1, NH, edge);
        g.fill(NW - 1, 0, NW, NH, edge);
        g.fill(6, 6, NW - 6, 58, 0xFF121816);
        g.fill(6, 62, NW - 6, 172, 0xFF070A08);
        corner(g, 7, 7, 1);
        corner(g, NW - 7, 7, 2);
        corner(g, 7, NH - 7, 3);
        corner(g, NW - 7, NH - 7, 4);

        int fuel = p.vlsFuelPct;
        g.fill(13, 11, 27, 25, 0xFF0A100C);
        stroke(g, 13, 11, 14, 14, edge);
        g.fill(17, 15, 23, 21, RadarWorkstationUi.MIL_PHOS);
        g.drawString(font, "已通电", 32, 14, RadarWorkstationUi.MIL_PHOS, false);
        g.fill(12, 34, 34, 46, 0xFF143018);
        g.fill(12, 34, 34, 35, RadarWorkstationUi.MIL_PHOS);
        g.drawCenteredString(font, "2x", 23, 36, RadarWorkstationUi.MIL_PHOS);
        g.fill(38, 36, 110, 40, 0xFF0A100C);
        g.fill(38, 36, 110, 40, RadarWorkstationUi.MIL_PHOS);
        g.fill(38, 40, 39, 43, edge);
        g.fill(74, 40, 75, 43, edge);
        g.fill(110, 40, 111, 43, edge);
        g.drawString(font, "100%", 114, 34, RadarWorkstationUi.MIL_PHOS, false);

        g.fill(168, 8, 188, 11, 0xFFC4A24A);
        g.fill(168, 11, 188, 52, 0xFF101410);
        stroke(g, 168, 11, 20, 41, 0xFF3A4038);
        g.fill(170, 28, 186, 50, 0xFF8A6420);
        g.fill(170, 28, 186, 29, 0xFFE4C56A);
        g.fill(173, 36, 175, 38, 0x66E4C56A);
        g.fill(180, 42, 182, 44, 0x66E4C56A);
        g.drawString(font, "柴油", 192, 16, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, "6400 mB", 192, 30, RadarWorkstationUi.MIL_TEXT, false);

        plate(g, font, 250, 8, 140, 20, "本发", p.vlsFueling ? "12秒" : "—");
        plate(g, font, 250, 32, 140, 20, "全部", "约 4分");

        int x0 = 8;
        int y0 = 70;
        int w = 48;
        int gh = 92;
        int pipeY = y0 - 8;
        g.fill(x0 + 6, pipeY, x0 + 8 * w - 8, pipeY + 5, 0xFF070A08);
        g.fill(x0 + 6, pipeY + 2, x0 + 8 * w - 8, pipeY + 3, 0xFF8A6420);
        int head = x0 + (w - 4) / 2;
        for (int i = 0; i < 6; i++) {
            int bx = x0 + 10 + i * 18;
            if (bx > head) break;
            g.fill(bx, pipeY + 1, bx + 2, pipeY + 4, i % 2 == 0 ? 0xFFE4C56A : 0xFFC4A24A);
        }
        for (int i = 0; i < 8; i++) {
            int bx = x0 + i * w;
            boolean active = i == 0 && p.vlsFueling;
            int shown = i == 0 ? fuel : (i < 3 ? Math.max(0, fuel - 18) : 0);
            float fade = i < 3 ? 1f : 0.22f;
            if (active) stroke(g, bx, y0, w - 4, gh, RadarWorkstationUi.MIL_AMBER);
            missile(g, bx + 2, y0 + 2, w - 8, gh - 14, shown, 100, fade, active);
            if (active) {
                int hx = bx + (w - 4) / 2;
                g.fill(hx, pipeY + 3, hx + 1, y0 + 6, 0xFF3A4038);
                g.fill(hx - 2, pipeY, hx + 3, pipeY + 3, 0xFFC4A24A);
                g.fill(hx, pipeY + 8, hx + 1, pipeY + 10, 0xFFE4C56A);
            }
            g.drawCenteredString(font, shown + "%", bx + (w - 4) / 2, y0 + gh - 11,
                    active ? RadarWorkstationUi.MIL_AMBER : RadarWorkstationUi.MIL_PHOS);
        }

        int by = NH - 36;
        g.drawString(font, "垂发防空弹", 12, by, RadarWorkstationUi.MIL_TEXT, false);
        g.drawString(font, "油量 " + fuel + "%  目标 100%  射程 "
                        + MunitionLoad.rangeOfFuelPct(fuel) + "/" + MunitionLoad.rangeOfFuelPct(100),
                12, by + 12, RadarWorkstationUi.MIL_PHOS, false);
        chip(g, font, NW - 168, NH - 22, 36, 14, "-10");
        chip(g, font, NW - 128, NH - 22, 36, 14, "+10");
        chip(g, font, NW - 88, NH - 22, 72, 14, "全部同调");
    }

    private static void missile(GuiGraphics g, int x, int y, int w, int h, int fuel, int tgt,
                                float fade, boolean live) {
        if (w < 8 || h < 16) return;
        int a = Mth.clamp(Math.round(fade * 255f), 18, 255);
        int frame = (a << 24) | 0x2A4034;
        int noseH = Math.max(4, h / 5);
        int bodyX = x + 4;
        int bodyW = Math.max(6, w - 8);
        int bodyY = y + noseH;
        int bodyH = Math.max(6, h - noseH - 5);
        nose(g, bodyX, y + 1, bodyW, noseH, frame);
        g.fill(bodyX, bodyY, bodyX + bodyW, bodyY + bodyH, (a << 24) | 0x0C1210);
        g.fill(bodyX, bodyY, bodyX + 1, bodyY + bodyH, frame);
        g.fill(bodyX + bodyW - 1, bodyY, bodyX + bodyW, bodyY + bodyH, frame);
        g.fill(bodyX, bodyY + bodyH - 1, bodyX + bodyW, bodyY + bodyH, frame);
        int band = bodyY + bodyH / 2 - 1;
        g.fill(bodyX, band, bodyX + bodyW, band + 2, (a << 24) | 0xB83A3A);
        int fillH = Math.round(bodyH * (Mth.clamp(fuel, 0, 100) / 100f));
        if (fillH > 0) {
            int top = bodyY + bodyH - fillH;
            g.fill(bodyX + 1, top, bodyX + bodyW - 1, bodyY + bodyH - 1, (a << 24) | 0x8A6420);
            int wob = live ? -1 : 0;
            g.fill(bodyX + 1, top + wob, bodyX + bodyW / 2, top + wob + 1, (a << 24) | 0xE4C56A);
            g.fill(bodyX + bodyW / 2, top, bodyX + bodyW - 1, top + 1, (a << 24) | 0xE4C56A);
        }
        g.fill(bodyX - 2, bodyY + bodyH - 3, bodyX, bodyY + bodyH + 1, frame);
        g.fill(bodyX + bodyW, bodyY + bodyH - 3, bodyX + bodyW + 2, bodyY + bodyH + 1, frame);
        int mark = bodyY + bodyH - Math.round(bodyH * (Mth.clamp(tgt, 0, 100) / 100f));
        g.fill(bodyX - 5, mark, bodyX - 2, mark + 1, (a << 24) | 0xE8A830);
    }

    private static void nose(GuiGraphics g, int x, int y, int w, int h, int col) {
        for (int row = 0; row < h; row++) {
            int span = Math.max(1, (row + 1) * w / h);
            int left = x + (w - span) / 2;
            g.fill(left, y + row, left + span, y + row + 1, col);
        }
    }

    private static void plate(GuiGraphics g, Font font, int x, int y, int w, int h, String k, String v) {
        g.fill(x, y, x + w, y + h, 0xFF071210);
        int c = RadarWorkstationUi.MIL_PHOS_DIM;
        g.fill(x, y, x + 2, y + h, RadarWorkstationUi.MIL_PHOS);
        g.fill(x + 2, y, x + w, y + 1, c);
        g.fill(x, y + h - 1, x + w, y + h, c);
        g.fill(x + w - 1, y, x + w, y + h, c);
        g.drawString(font, k, x + 8, y + 6, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, v, x + 36, y + 6, RadarWorkstationUi.MIL_PHOS, false);
    }

    private static void stroke(GuiGraphics g, int x, int y, int w, int h, int c) {
        g.fill(x, y, x + w, y + 1, c);
        g.fill(x, y + h - 1, x + w, y + h, c);
        g.fill(x, y, x + 1, y + h, c);
        g.fill(x + w - 1, y, x + w, y + h, c);
    }

    private static void corner(GuiGraphics g, int x, int y, int which) {
        int c = RadarWorkstationUi.MIL_PHOS;
        int n = 8;
        if (which == 1) {
            g.fill(x, y, x + n, y + 1, c);
            g.fill(x, y, x + 1, y + n, c);
        } else if (which == 2) {
            g.fill(x - n, y, x, y + 1, c);
            g.fill(x - 1, y, x, y + n, c);
        } else if (which == 3) {
            g.fill(x, y, x + n, y + 1, c);
            g.fill(x, y - n, x + 1, y, c);
        } else {
            g.fill(x - n, y, x, y + 1, c);
            g.fill(x - 1, y - n, x, y, c);
        }
    }

    private static void chip(GuiGraphics g, Font font, int x, int y, int w, int h, String lab) {
        g.fill(x, y, x + w, y + h, 0xFF0C1410);
        stroke(g, x, y, w, h, RadarWorkstationUi.MIL_PHOS_DIM);
        g.drawCenteredString(font, lab, x + w / 2, y + 3, RadarWorkstationUi.MIL_TEXT);
    }
}
