package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 思索机载雷达屏：640×380 布局按 {@code AirborneRadarScreen.relayout}（PPI 318、右侧攻击条 / 航迹表 / RWR、底栏 36 高），
 * 底栏软键顺序与宽度照 init：PWR 模式 2 4 8 ANT CH BIND AUTO HMD NORM EO 制导 ARM 格式。ANT 页复用
 * {@link LessonAntennaPainter}（同一套 AntennaBindUi）。状态：{@link LessonPlayer#powered}/antPage/locked 与
 * vals mode、rng、slew(AUTO|MAN)、hmd、az、el。必须顶层类。
 */
public final class LessonAirRadarPainter {

    public static final int NW = 640;
    public static final int NH = 380;

    private static final int RAIL_Y = NH - 36;
    private static final int PPI_X = 8;
    private static final int PPI_Y = 30;
    private static final int PPI = 318;
    private static final int SIDE_X = PPI_X + PPI + 8;
    private static final int SIDE_W = NW - 8 - SIDE_X;
    private static final int TRK_Y = 30 + 70 + 4 + 16 + 14;
    private static final int TRK_LH = 11;
    private static final int TRK_LINES = 8;

    private LessonAirRadarPainter() {}

    public static boolean uses(LessonPlayer p) {
        return p != null && "air_radar".equals(p.gui);
    }

    public static void paintNative(GuiGraphics g, Font font, LessonPlayer p) {
        RadarWorkstationUi.drawMilFrame(g, 0, 0, NW, NH);
        for (int i = 2; i < NH - 2; i += 3) g.fill(1, i, NW - 1, i + 1, 0x103CFF6A);
        RadarWorkstationUi.drawSoftKeyRail(g, 1, RAIL_Y, NW - 2, NH - RAIL_Y - 1);
        g.fill(198, RAIL_Y + 6, 199, RAIL_Y + 30, RadarWorkstationUi.MIL_PHOS_DIM);
        g.fill(322, RAIL_Y + 6, 323, RAIL_Y + 30, RadarWorkstationUi.MIL_PHOS_DIM);
        String mode = p.val("mode", "TWS");
        g.drawString(font, "PLT  AIR RDR  " + mode + "  HDG↑", 8, 4, RadarWorkstationUi.MIL_PHOS, false);
        lamps(g, font, p);
        rail(g, font, p, mode);
        if (!p.powered) {
            RadarWorkstationUi.drawStandbyOverlay(g, font, 4, 17, NW - 8, RAIL_Y - 18,
                    false, false, 0f, "RADAR STANDBY");
            LessonUiKit.keycap(g, font, p, NW);
            return;
        }
        if (p.antPage) {
            RadarWorkstationUi.drawGroupBox(g, font, PPI_X, PPI_Y, PPI, PPI - 40, "ANTENNA  IDENT / DISH");
            LessonAntennaPainter.paint(g, font, p, PPI_X + 6, PPI_Y + 14, PPI - 12, PPI - 80, false);
            int dy = PPI_Y + PPI - 70;
            g.fill(PPI_X + 4, dy - 4, PPI_X + PPI - 4, dy - 3, RadarWorkstationUi.MIL_PHOS_DIM);
            g.drawString(font, "DL", PPI_X + 8, dy + 2, RadarWorkstationUi.MIL_MUTED, false);
            LessonUiKit.edit(g, font, PPI_X + 24, dy, 52, 12, "", false);
            LessonUiKit.styled(g, font, PPI_X + 80, dy, 32, 12, "BIND", false, true);
            LessonUiKit.styled(g, font, PPI_X + 114, dy, 32, 12, "AUTO", true, true);
            g.drawString(font, "AUTO", PPI_X + 152, dy + 2, RadarWorkstationUi.MIL_MUTED, false);
        } else {
            ppi(g, font, p);
        }
        attack(g, font, p);
        tracks(g, font, p);
        rwr(g);
        LessonUiKit.keycap(g, font, p, NW);
    }

    private static void lamps(GuiGraphics g, Font font, LessonPlayer p) {
        int x = NW - 148;
        lamp(g, font, x, 3, "RWR", false, RadarWorkstationUi.MIL_AMBER);
        lamp(g, font, x + 36, 3, "MSL", false, RadarWorkstationUi.MIL_WARN);
        lamp(g, font, x + 72, 3, "BT", false, RadarWorkstationUi.MIL_AMBER);
        lamp(g, font, x + 108, 3, "HMD", p.on("hmd"), RadarWorkstationUi.MIL_PHOS);
    }

    private static void lamp(GuiGraphics g, Font font, int x, int y, String lab, boolean on, int col) {
        RadarGuiTheme.drawLamp(g, x, y, 10, col, on);
        g.drawString(font, lab, x + 12, y + 1, on ? col : RadarWorkstationUi.MIL_MUTED, false);
    }

    /** 底栏：x 从 8 起，间距照 AirborneRadarScreen.init。 */
    private static void rail(GuiGraphics g, Font font, LessonPlayer p, String mode) {
        int by = RAIL_Y + 8;
        int x = 8;
        int rng = p.num("rng", 8);
        LessonUiKit.ddi(g, font, x, by, 32, 18, "PWR", p.powered);
        x += 36;
        LessonUiKit.ddi(g, font, x, by, 36, 18, mode, false);
        x += 40;
        LessonUiKit.ddi(g, font, x, by, 20, 18, "2", rng == 2);
        x += 22;
        LessonUiKit.ddi(g, font, x, by, 20, 18, "4", rng == 4);
        x += 22;
        LessonUiKit.ddi(g, font, x, by, 20, 18, "8", rng == 8);
        x += 26;
        LessonUiKit.ddi(g, font, x, by, 32, 18, "ANT", p.antPage);
        x += 40;
        LessonUiKit.edit(g, font, x, by + 1, 50, 16, "", false);
        x += 54;
        LessonUiKit.ddi(g, font, x, by, 28, 18, "BIND", false);
        x += 32;
        LessonUiKit.ddi(g, font, x, by, 28, 18, "AUTO", false);
        x += 36;
        LessonUiKit.ddi(g, font, x, by, 32, 18, "HMD", p.on("hmd"));
        x += 36;
        LessonUiKit.ddi(g, font, x, by, 32, 18, "NORM", false);
        x += 36;
        LessonUiKit.ddi(g, font, x, by, 28, 18, "EO", false);
        x += 32;
        LessonUiKit.ddi(g, font, x, by, 36, 18, "PN", false);
        x += 40;
        LessonUiKit.ddi(g, font, x, by, 36, 18, "ARM", false);
        x += 40;
        LessonUiKit.ddi(g, font, x, by, 40, 18, "PPI", false);
    }

    private static void ppi(GuiGraphics g, Font font, LessonPlayer p) {
        boolean auto = "AUTO".equals(p.val("slew", "MAN"));
        String slew = auto ? "SLEW AUTO" : "SLEW MAN";
        int sx = PPI_X + PPI - font.width(slew) - 4;
        int sy = PPI_Y - 12;
        g.drawString(font, slew, sx, sy, auto ? RadarWorkstationUi.MIL_AMBER : RadarWorkstationUi.MIL_MUTED, false);
        String az = "AZ±" + p.num("az", 60);
        String el = "EL±" + p.num("el", 20) + " +0";
        int elx = sx - font.width(el) - 10;
        g.drawString(font, az, elx - font.width(az) - 8, sy, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, el, elx, sy, RadarWorkstationUi.MIL_MUTED, false);
        RadarGuiTheme.drawScopeWell(g, PPI_X, PPI_Y, PPI);
        int cx = PPI_X + PPI / 2;
        int cy = PPI_Y + PPI - 14;
        int r = PPI - 28;
        int half = Math.min(60, p.num("az", 60));
        RadarGuiTheme.drawArc(g, cx, cy, r, -90 - half, -90 + half, RadarWorkstationUi.MIL_PHOS_DIM);
        RadarGuiTheme.drawArc(g, cx, cy, r / 2, -90 - half, -90 + half, 0x553CFF6A);
        RadarGuiTheme.drawLine(g, cx, cy, cx + (int) (r * Math.cos(Math.toRadians(-90 - half))),
                cy + (int) (r * Math.sin(Math.toRadians(-90 - half))), RadarWorkstationUi.MIL_PHOS_DIM);
        RadarGuiTheme.drawLine(g, cx, cy, cx + (int) (r * Math.cos(Math.toRadians(-90 + half))),
                cy + (int) (r * Math.sin(Math.toRadians(-90 + half))), RadarWorkstationUi.MIL_PHOS_DIM);
        double sweep = -90 - half + ((p.tick * 3) % (half * 2));
        RadarGuiTheme.drawLine(g, cx, cy, cx + (int) (r * Math.cos(Math.toRadians(sweep))),
                cy + (int) (r * Math.sin(Math.toRadians(sweep))), 0x883CFF6A);
        RadarGuiTheme.drawOwnship(g, cx, cy, RadarWorkstationUi.MIL_PHOS);
        int i = 0;
        for (LessonContact c : p.contacts) {
            if (!c.acquired) continue;
            int bx = cx + (i == 0 ? 40 : -56);
            int byy = cy - r * (i == 0 ? 62 : 44) / 100;
            int col = c.locked ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_AMBER;
            if (c.locked) {
                RadarWorkstationUi.drawTdBox(g, bx, byy, 6, col, true, false);
                g.drawString(font, "LCK", bx + 8, byy - 4, col, false);
            } else {
                g.fill(bx - 2, byy - 2, bx + 3, byy + 3, col);
            }
            i++;
        }
        g.drawString(font, p.num("rng", 8) + "KM", PPI_X + 6, PPI_Y + 4, RadarWorkstationUi.MIL_MUTED, false);
    }

    private static void attack(GuiGraphics g, Font font, LessonPlayer p) {
        RadarWorkstationUi.drawGroupBox(g, font, SIDE_X, PPI_Y, SIDE_W, 70, "ATTK");
        String line = p.locked ? "STT  R 2.4  VC +45" : "NO LOCK";
        g.drawString(font, line, SIDE_X + 8, PPI_Y + 14, p.locked ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, p.locked ? "IN RNG" : "OUT RNG", SIDE_X + 8, PPI_Y + 28,
                p.locked ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, "IFF ----", SIDE_X + 4, PPI_Y + 76, RadarWorkstationUi.MIL_MUTED, false);
    }

    private static void tracks(GuiGraphics g, Font font, LessonPlayer p) {
        RadarGuiTheme.drawSectionLabel(g, font, "ID  AZ  EL  R  VC  ALT  IFF  ST", SIDE_X - 2, TRK_Y - 14, SIDE_W + 2);
        int tableH = TRK_LINES * TRK_LH + 6;
        RadarGuiTheme.drawInsetPanel(g, SIDE_X - 2, TRK_Y, SIDE_W + 2, tableH);
        int n = 0;
        for (LessonContact c : p.contacts) {
            if (!c.acquired) continue;
            int rowY = TRK_Y + 2 + n * TRK_LH;
            int col = c.locked ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_AMBER;
            RadarGuiTheme.drawRowAccent(g, SIDE_X - 2, rowY - 1, TRK_LH, col);
            String row = n == 0 ? "1 +012 +03 2.4 +45 820 UNK " : "2 -018 -01 3.1 -12 6 UNK ";
            g.drawString(font, row + (c.locked ? "LCK" : "CUE"), SIDE_X + 4, rowY, col, false);
            n++;
        }
        if (n == 0) {
            g.drawString(font, "NO TRACKS — LMB ON PPI", SIDE_X + 6, TRK_Y + 3 * TRK_LH,
                    RadarWorkstationUi.MIL_MUTED, false);
        }
    }

    private static void rwr(GuiGraphics g) {
        int r = 44;
        int cx = SIDE_X + SIDE_W - r - 4;
        int cy = 18 + (NH - 16 - 36 - 4) - r - 10;
        RadarGuiTheme.drawRwrSectorBase(g, cx, cy, r);
    }

    /** 底栏软键中心（归一化）。 */
    public static float[] at(String id) {
        int y = RAIL_Y + 17;
        return switch (id) {
            case "pwr" -> n(24, y);
            case "mode" -> n(62, y);
            case "r4" -> n(116, y);
            case "ant" -> n(178, y);
            case "hmd" -> n(326, y);
            case "eo" -> n(398, y);
            case "set" -> n(PPI_X + 6 + 76 + 14, PPI_Y + 14 + 6);
            case "shr" -> n(PPI_X + 6 + 106 + 14, PPI_Y + 14 + 6);
            case "ppi" -> n(PPI_X + PPI / 2 + 40, PPI_Y + PPI - 14 - (PPI - 28) * 62 / 100);
            case "slew" -> n(PPI_X + PPI - 30, PPI_Y - 8);
            default -> new float[]{-1f, -1f};
        };
    }

    private static float[] n(int x, int y) {
        return new float[]{x / (float) NW, y / (float) NH};
    }
}
