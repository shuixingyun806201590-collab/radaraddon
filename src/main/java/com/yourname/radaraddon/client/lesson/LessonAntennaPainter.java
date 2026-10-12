package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 思索 ANT 页：跟真机 {@code AntennaBindUi} 同一套 ID / SET / SHR / EXC / CLR。必须顶层类。
 */
public final class LessonAntennaPainter {

    private static final int NATO = 0xFF3D8BFF;
    private static final int WELL = 0xFF02040A;
    private static final int ROW_H = 22;

    private LessonAntennaPainter() {}

    public static void paint(GuiGraphics g, Font font, LessonPlayer p, int x, int y, int w, int h, boolean fcr) {
        int toolY = y;
        g.drawString(font, "ID", x + 2, toolY + 2, RadarWorkstationUi.MIL_MUTED, false);
        g.fill(x + 18, toolY, x + 72, toolY + 12, WELL);
        RadarGuiTheme.drawBorder(g, x + 18, toolY, 54, 12,
                p.dishBound ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_PHOS_DIM);
        String id = p.dishBound ? "BRAVO" : "----";
        g.drawCenteredString(font, id, x + 45, toolY + 2,
                p.dishBound ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_MUTED);
        chip(g, font, x + 76, toolY, 28, 12, "SET", p.dishBound, true);
        chip(g, font, x + 106, toolY, 28, 12, "SHR", p.antShare, p.dishBound);
        chip(g, font, x + 136, toolY, 28, 12, "EXC", false, p.dishBound);

        int headY = y + 16;
        int listY = y + 28;
        int listH = Math.max(ROW_H * 2, h - 30);
        g.fill(x - 2, headY, x + w, listY - 2, 0xFF06140C);
        g.drawString(font, "ID", x + 2, headY + 2, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, "RNG", x + 42, headY + 2, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, "SHIP", x + 78, headY + 2, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, "DRV", x + 128, headY + 2, RadarWorkstationUi.MIL_MUTED, false);
        if (fcr && p.antRemoteRf) {
            g.drawString(font, "REMOTE", x + w - 44, headY + 2, RadarWorkstationUi.MIL_AMBER, false);
        } else if (p.dishBound) {
            String ack = p.antShare ? "SHR" : "OK";
            g.drawString(font, ack, x + w - font.width(ack) - 4, headY + 2, RadarWorkstationUi.MIL_PHOS, false);
        } else {
            g.drawString(font, "DISH", x + w - 28, headY + 2, RadarWorkstationUi.MIL_MUTED, false);
        }
        g.fill(x - 2, listY - 2, x + w, listY + listH + 2, 0xFF040A06);
        g.fill(x - 2, listY - 2, x + w, listY - 1, RadarWorkstationUi.MIL_PHOS_DIM);

        if (!p.powered) {
            g.drawCenteredString(font, "NO DISH ≤96m", x + w / 2, listY + listH / 2 - 10, RadarWorkstationUi.MIL_MUTED);
            return;
        }

        int ry = listY;
        g.fill(x - 1, ry, x + w - 1, ry + ROW_H - 1, 0x3322AA44);
        int lamp = p.antShare || p.dishBound ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_MUTED;
        g.fill(x + 1, ry + 6, x + 5, ry + 14, lamp);
        int col = p.dishBound ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_TEXT;
        g.drawString(font, "BRAVO", x + 8, ry + 2, col, false);
        String rng = fcr ? (p.antRemoteRf ? "1180" : "----") : "0";
        g.drawString(font, rng, x + 42, ry + 2, col, false);
        g.drawString(font, fcr ? "BRAVO" : "OWN", x + 78, ry + 2, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, "SPIN", x + 128, ry + 2, col, false);
        String occ = !p.dishBound ? "UNBOUND"
                : (fcr && p.antRemoteRf ? "REMOTE" : (p.antShare ? "SHARED" : "GROUND"));
        g.drawString(font, occ, x + 8, ry + 12, RadarWorkstationUi.MIL_MUTED, false);

        int bx = x + w - 92;
        chip(g, font, bx, ry + 4, 28, 12, "SHR", p.antShare, p.dishBound);
        chip(g, font, bx + 30, ry + 4, 28, 12, "EXC", false, p.dishBound);
        chip(g, font, bx + 60, ry + 4, 24, 12, "CLR", false, p.dishBound);

        int noteY = listY + ROW_H + 6;
        if (!p.dishBound) {
            g.drawCenteredString(font, "点 SET 绑本舰碟", x + w / 2, noteY, RadarWorkstationUi.MIL_AMBER);
            g.drawCenteredString(font, "远程绑 ≤10km", x + w / 2, noteY + 12, RadarWorkstationUi.MIL_MUTED);
        } else if (fcr && p.antRemoteRf) {
            g.drawString(font, "RF ORIGIN REMOTE", x + 8, noteY, RadarWorkstationUi.MIL_AMBER, false);
        } else if (p.antShare) {
            g.drawString(font, "已 SHR，对面可远程绑", x + 8, noteY, RadarWorkstationUi.MIL_PHOS, false);
        }
    }

    private static void chip(GuiGraphics g, Font font, int x, int y, int w, int h,
                             String lab, boolean on, boolean enabled) {
        int bg = on ? 0x553CFF6A : 0x22061A10;
        int fg = !enabled ? RadarWorkstationUi.MIL_MUTED
                : (on ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_TEXT);
        g.fill(x, y, x + w, y + h, bg);
        g.fill(x, y, x + w, y + 1, enabled ? RadarWorkstationUi.MIL_PHOS_DIM : 0x22000000);
        if ("SET".equals(lab) && on) {
            RadarGuiTheme.drawBorder(g, x, y, w, h, NATO);
            g.drawCenteredString(font, lab, x + w / 2, y + 2, 0xFFB8D8FF);
            return;
        }
        g.drawCenteredString(font, lab, x + w / 2, y + 2, fg);
    }
}
