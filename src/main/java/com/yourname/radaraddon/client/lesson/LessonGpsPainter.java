package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 思索坐标指示器：布局跟 {@code CoordinateDesignatorScreen} 540×340 同一套。必须顶层类。
 */
public final class LessonGpsPainter {

    public static final int NW = 540;
    public static final int NH = 340;
    private static final int MAP = 240;
    private static final int MAP_X = 10;
    private static final int MAP_Y = 26;

    private LessonGpsPainter() {}

    public static boolean uses(LessonPlayer p) {
        if (p == null || p.gui == null) return false;
        return "gps".equals(p.gui) || "designator".equals(p.gui);
    }

    public static void paintNative(GuiGraphics g, Font font, LessonPlayer p) {
        RadarWorkstationUi.drawMilFrame(g, 0, 0, NW, NH);
        boolean lock = p.gpsDesignated || p.locked;
        RadarGuiTheme.drawLamp(g, 8, 5, 6, RadarGuiTheme.C_GREEN, lock);
        RadarGuiTheme.drawTitle(g, font, "垂发目标指示器", 0, 0, NW);
        String chip = p.gpsDesignated ? (p.gpsManual ? "MANUAL" : "TRACK") : "STANDBY";
        int chipCol = p.gpsDesignated ? (p.gpsManual ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_GREEN)
                : RadarGuiTheme.C_MUTED;
        RadarGuiTheme.drawChip(g, font, chip, NW - 12 - font.width(chip) - 8, 4, chipCol);

        drawMap(g, font, p);
        drawSide(g, font, p);

        int by = NH - 48;
        int hy = NH - 24;
        btn(g, font, 10, by, 40, 18, "关闭", p.powered);
        btn(g, font, 54, by, 40, 18, "清除", false);
        btn(g, font, 98, by, 72, 18, "GPS地图", true);
        btn(g, font, NW - 92, by, 82, 18, "发送到火控", p.gpsDesignated);
        btn(g, font, 10, hy, 34, 16, "-25", false);
        btn(g, font, 48, hy, 30, 16, "-5", false);
        btn(g, font, 82, hy, 30, 16, "+5", false);
        btn(g, font, 116, hy, 34, 16, "+25", false);
        g.drawString(font, "表层+0m", 158, NH - 20, RadarWorkstationUi.MIL_TEXT, false);
    }

    private static void drawMap(GuiGraphics g, Font font, LessonPlayer p) {
        int x = MAP_X;
        int y = MAP_Y;
        int s = MAP;
        RadarGuiTheme.drawScopeWell(g, x, y, s);
        int cx = x + s / 2;
        int cy = y + s / 2;
        int r = s / 2 - 4;
        for (int ring = 1; ring <= 4; ring++) {
            RadarGuiTheme.drawCircle(g, cx, cy, r * ring / 4, 0xFF1A4A32);
        }
        g.fill(cx, y + 4, cx + 1, y + s - 4, 0xFF1A4A32);
        g.fill(x + 4, cy, x + s - 4, cy + 1, 0xFF1A4A32);
        g.drawString(font, "A", cx - 3, cy - 10, RadarWorkstationUi.MIL_PHOS, false);
        g.fill(cx - 2, cy - 2, cx + 3, cy + 3, 0xFF3CFF6A);

        LessonContact foe = foe(p);
        int bx = cx + 54;
        int by = cy - 38;
        if (foe != null) {
            int col = p.gpsDesignated ? RadarGuiTheme.C_GREEN : RadarWorkstationUi.MIL_AMBER;
            g.fill(bx - 3, by - 3, bx + 4, by + 4, col);
            g.drawString(font, "B GOLIATH", bx + 6, by - 4, col, false);
            if (p.gpsDesignated) {
                g.fill(bx - 6, by - 1, bx + 7, by + 2, col);
                g.fill(bx - 1, by - 6, bx + 2, by + 7, col);
                RadarGuiTheme.drawCircle(g, bx, by, 10, col);
            }
        }
        g.drawString(font, "GPS  点击装定  滚轮缩放", x + 4, y + s - 12, RadarGuiTheme.C_MUTED, false);
        RadarGuiTheme.drawBorder(g, x, y, s, s, 0x662A6078);
    }

    private static void drawSide(GuiGraphics g, Font font, LessonPlayer p) {
        int x = MAP_X + MAP + 10;
        int w = NW - 10 - x;
        int y = MAP_Y;
        RadarGuiTheme.drawSectionLabel(g, font, "DESIGNATE", x, y - 14, w);
        int desH = 58;
        g.fillGradient(x, y, x + w, y + desH, 0xE0081828, 0xE0040C14);
        RadarGuiTheme.drawBorder(g, x, y, w, desH, 0x662A6078);
        g.fill(x, y, x + 3, y + desH, RadarGuiTheme.C_ACCENT);
        int tx = x + 7;
        int ty = y + 6;
        if (p.gpsDesignated) {
            RadarGuiTheme.drawChip(g, font, p.gpsManual ? "手动" : "跟踪", tx, ty,
                    p.gpsManual ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_GREEN);
            ty += 15;
            g.drawString(font, p.gpsManual ? "GRID B" : "B GOLIATH", tx, ty, 0xFFFFFFFF, false);
            ty += 11;
            LessonContact foe = foe(p);
            g.drawString(font, foe == null ? "1180m" : String.format("%.0fm", foe.rng),
                    tx, ty, RadarGuiTheme.C_MUTED, false);
        } else {
            RadarGuiTheme.drawChip(g, font, "待机", tx, ty, RadarGuiTheme.C_MUTED);
            ty += 15;
            g.drawString(font, "X 12", tx, ty, RadarWorkstationUi.MIL_TEXT, false);
            ty += 11;
            g.drawString(font, "Z 12", tx, ty, RadarWorkstationUi.MIL_TEXT, false);
            ty += 11;
            g.drawString(font, "点击地图装定", tx, ty, RadarGuiTheme.C_AMBER, false);
        }

        int listY = y + desH + 16;
        int listH = Math.max(40, NH - 54 - listY);
        if (p.gpsDesignated) {
            RadarGuiTheme.drawSectionLabel(g, font, "SAT FEED", x, listY - 14, w);
            g.fill(x, listY, x + w, listY + listH, 0xFF040A10);
            RadarGuiTheme.drawBorder(g, x, listY, w, listH, 0x662A6078);
            int cx = x + w / 2;
            int cy = listY + listH / 2;
            RadarGuiTheme.drawCircle(g, cx, cy, Math.min(w, listH) / 2 - 8, 0xFF1A4A32);
            g.fill(cx - 3, cy - 3, cx + 4, cy + 4, RadarGuiTheme.C_GREEN);
            g.drawCenteredString(font, "B", cx, cy - 16, RadarGuiTheme.C_GREEN);
            g.drawCenteredString(font, "SAT LOCK", cx, listY + listH - 16, RadarWorkstationUi.MIL_PHOS);
        } else {
            RadarGuiTheme.drawSectionLabel(g, font, "CONTACTS 1", x, listY - 14, w);
            RadarGuiTheme.drawInsetPanel(g, x, listY, w, listH);
            g.fill(x + 2, listY + 4, x + w - 2, listY + 16, RadarGuiTheme.C_ROW_SEL);
            g.drawString(font, "#B  GOLIATH", x + 7, listY + 6, RadarWorkstationUi.MIL_TEXT, false);
        }
    }

    private static void btn(GuiGraphics g, Font font, int x, int y, int w, int h, String lab, boolean on) {
        g.fill(x, y, x + w, y + h, on ? 0x883CFF6A : 0x44040A06);
        RadarGuiTheme.drawBorder(g, x, y, w, h, on ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_PHOS_DIM);
        g.drawCenteredString(font, lab, x + w / 2, y + Math.max(2, (h - 8) / 2),
                on ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_MUTED);
    }

    private static LessonContact foe(LessonPlayer p) {
        for (LessonContact c : p.contacts) {
            if (!c.ally) return c;
        }
        return null;
    }
}
