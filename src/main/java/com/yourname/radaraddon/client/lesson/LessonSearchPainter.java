package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 思索搜索页：布局跟 {@code SearchRadarScreen} 560×340 同一套。必须顶层类。
 */
public final class LessonSearchPainter {

    public static final int NW = 560;
    public static final int NH = 340;

    private static final int RADAR_X = 8;
    private static final int RADAR_Y = 20;
    private static final int RADAR_SIZE = 274;
    private static final int PANEL_X = 290;
    private static final int PANEL_W = 262;
    private static final int MODE_Y = 20;
    private static final int IDENT_Y = 56;
    private static final int LIST_Y = 94;
    private static final int BTN_Y = 304;
    private static final int NATO = 0xFF3D8BFF;
    private static final int NATO_DIM = 0xFF2450A0;
    private static final int WELL = 0xFF02040A;

    private LessonSearchPainter() {}

    public static void paintNative(GuiGraphics g, Font font, LessonPlayer p) {
        RadarWorkstationUi.drawMilFrame(g, 0, 0, NW, NH);
        String title = "ASR  " + p.band + "-" + p.mode
                + (p.iffBound ? "  IFF " + String.format("%04d", p.iffCode) : "");
        g.drawString(font, title, 8, 4, RadarWorkstationUi.MIL_PHOS, false);
        RadarGuiTheme.drawLamp(g, NW - 38, 5, 5,
                p.powered ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_WARN, p.powered);
        RadarGuiTheme.drawLamp(g, NW - 28, 5, 5, RadarWorkstationUi.MIL_PHOS, p.dlActive || p.feedOk);
        RadarGuiTheme.drawLamp(g, NW - 18, 5, 5, RadarWorkstationUi.MIL_AMBER, p.locked);

        RadarWorkstationUi.drawSoftKeyRail(g, 2, BTN_Y - 2, NW - 4, NH - BTN_Y);
        if (!p.powered) {
            RadarWorkstationUi.drawStandbyOverlay(g, font, 4, 18, NW - 8, BTN_Y - 20,
                    false, false, 0f, "RADAR OFFLINE");
            drawSoftKeys(g, font, p);
            return;
        }

        drawPpi(g, font, p);
        int half = Math.max(90, (PANEL_W - 6) / 2);
        RadarWorkstationUi.drawGroupBox(g, font, PANEL_X - 2, MODE_Y - 2, half, 18, "RF");
        RadarWorkstationUi.drawGroupBox(g, font, PANEL_X + half + 2, MODE_Y - 2, PANEL_W - half, 18, "MODE");
        RadarWorkstationUi.drawGroupBox(g, font, PANEL_X - 2, MODE_Y + 16, PANEL_W + 4, 18, "RANGE");
        g.drawString(font, "max 9000m", PANEL_X + 170, MODE_Y + 20, RadarWorkstationUi.MIL_MUTED, false);

        g.drawString(font, (p.band != null ? p.band : "S") + " 3.00 GHz", PANEL_X + 4, MODE_Y + 2, RadarWorkstationUi.MIL_PHOS, false);
        int modeX = PANEL_X + half + 4;
        drawSel(g, font, modeX, MODE_Y, 40, 14, "SCAN", "SCAN".equals(p.mode));
        drawSel(g, font, modeX + 42, MODE_Y, 36, 14, "TWS", "TWS".equals(p.mode));
        drawSel(g, font, modeX + 80, MODE_Y, 36, 14, "SEC", false);

        int yRng = MODE_Y + 18;
        String[] labs = {"75", "500", "1.5k", "5k", "9k"};
        int[] vals = {75, 500, 1500, 5000, 9000};
        for (int i = 0; i < labs.length; i++) {
            drawSel(g, font, PANEL_X + i * 34, yRng, 32, 14, labs[i], p.rangeM == vals[i]);
        }
        drawSel(g, font, PANEL_X + 170, yRng, 28, 14, "m", true);

        drawIdent(g, font, p);

        g.fill(PANEL_X - 2, LIST_Y - 14, NW - 4, BTN_Y - 4, 0x44040A06);
        int n = acquiredCount(p);
        if (p.antPage) {
            g.drawString(font, "ANTENNA  IDENT / DISH", PANEL_X, LIST_Y - 12, RadarWorkstationUi.MIL_MUTED, false);
            LessonAntennaPainter.paint(g, font, p, PANEL_X, LIST_Y, PANEL_W, BTN_Y - LIST_Y - 10, false);
        } else {
            g.drawString(font, "TRACKS " + n, PANEL_X, LIST_Y - 12, RadarWorkstationUi.MIL_MUTED, false);
            if (p.dlActive || p.iffBound) {
                g.drawString(font, "DL " + (p.dlActive ? p.dlCallsign : "BRAVO"),
                        PANEL_X + 90, LIST_Y - 12, RadarWorkstationUi.MIL_PHOS, false);
            }
            drawShipList(g, font, p);
        }

        int sx = 56;
        int sw = NW - 140;
        String status = String.format("%s-%s  RNG %dm  TK %d%s%s",
                p.band, p.mode, p.rangeM, n,
                p.feedOk ? "" : "  NO FEED",
                p.iffBound ? "  IFF " + String.format("%04d", p.iffCode) : "");
        g.drawCenteredString(font, status, sx + sw / 2, BTN_Y + 16, RadarWorkstationUi.MIL_TEXT);
        drawSoftKeys(g, font, p);
    }

    private static void drawIdent(GuiGraphics g, Font font, LessonPlayer p) {
        int x = PANEL_X;
        int y = IDENT_Y;
        int w = 148;
        int h = 16;
        boolean live = p.iffBound;
        int accent = live ? NATO : NATO_DIM;
        g.fill(x, y, x + w, y + h, 0xE0050A14);
        g.fill(x, y, x + w, y + 1, accent);
        g.fill(x, y + h - 1, x + w, y + h, 0xFF1A3060);
        g.fill(x + 3, y + 6, x + 6, y + 10, accent);
        g.fill(x + 4, y + 5, x + 5, y + 11, accent);
        g.drawString(font, "IFF", x + 8, y + 4, accent, false);
        String digits = live ? String.format("%04d", p.iffCode) : "----";
        int cellX = x + 25;
        int cellY = y + 2;
        int cellW = 12;
        int cellH = 12;
        int gap = 2;
        for (int i = 0; i < 4; i++) {
            int cx0 = cellX + i * (cellW + gap);
            g.fill(cx0, cellY, cx0 + cellW, cellY + cellH, WELL);
            g.fill(cx0, cellY + cellH - 1, cx0 + cellW, cellY + cellH, accent);
            String ch = String.valueOf(digits.charAt(i));
            int col = ch.equals("-") ? 0xFF2A4068 : 0xFFB8D8FF;
            g.drawString(font, ch, cx0 + (cellW - font.width(ch)) / 2, cellY + 2, col, false);
        }
        int kx = cellX + 4 * (cellW + gap) + 2;
        fillTiny(g, font, kx, y + 2, 24, 12, "SET", live);
        fillTiny(g, font, kx + 26, y + 2, 24, 12, "CLR", false);
        if (live) g.fill(x + w - 5, y + 2, x + w - 2, y + 5, NATO);

        int dlX = x + w + 6;
        g.drawString(font, "DL", dlX + 2, y + 3, RadarWorkstationUi.MIL_MUTED, false);
        g.fill(dlX + 16, y, dlX + 64, y + 14, 0xFF040A06);
        RadarGuiTheme.drawBorder(g, dlX + 16, y, 48, 14,
                p.dlActive ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_PHOS_DIM);
        String cs = p.dlActive ? p.dlCallsign : "BRAVO";
        g.drawCenteredString(font, cs, dlX + 40, y + 3,
                p.dlActive ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_MUTED);
        fillTiny(g, font, dlX + 66, y, 24, 14, "SET", p.dlActive);
    }

    private static void drawShipList(GuiGraphics g, Font font, LessonPlayer p) {
        int listX = PANEL_X;
        int listTop = LIST_Y;
        int listW = PANEL_W;
        int detailH = 78;
        int bottom = BTN_Y - 6;
        int listBodyH = Math.max(33, bottom - listTop - detailH - 8);
        g.fill(listX - 2, listTop - 14, listX + listW, listTop - 2, 0xFF06140C);
        g.drawString(font, "ID", listX + 2, listTop - 12, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, "BRG", listX + 28, listTop - 12, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, "RNG", listX + 58, listTop - 12, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, "TYP", listX + 96, listTop - 12, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, "CRS", listX + 124, listTop - 12, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, "SPD", listX + 156, listTop - 12, RadarWorkstationUi.MIL_MUTED, false);
        g.fill(listX - 2, listTop - 2, listX + listW, listTop + listBodyH + 2, 0xFF040A06);
        g.fill(listX - 2, listTop - 2, listX + listW, listTop - 1, RadarWorkstationUi.MIL_PHOS_DIM);

        int row = 0;
        int lineH = 11;
        int rows = Math.max(3, listBodyH / lineH);
        LessonContact hook = null;
        for (LessonContact c : p.contacts) {
            if (!c.acquired) continue;
            if (row >= rows) break;
            int ry = listTop + row * lineH;
            boolean sel = c.locked;
            if (sel) hook = c;
            int color = c.iffFriend ? RadarWorkstationUi.MIL_FRIEND
                    : (sel ? RadarWorkstationUi.MIL_AMBER : RadarWorkstationUi.MIL_PHOS);
            if (sel) {
                g.fill(listX - 1, ry - 1, listX + listW - 1, ry + lineH - 1, 0x3322AA44);
                g.fill(listX - 1, ry - 1, listX + 1, ry + lineH - 1, RadarWorkstationUi.MIL_PHOS);
            }
            g.drawString(font, String.format("%02d", row + 1), listX + 2, ry, color, false);
            g.drawString(font, String.format("%03.0f", c.brg), listX + 28, ry, color, false);
            g.drawString(font, String.format("%.0f", c.rng), listX + 58, ry, RadarWorkstationUi.MIL_TEXT, false);
            String typ = c.iffFriend ? "FND" : ("AIR".equals(c.kind) ? "AIR" : "SURF");
            g.drawString(font, typ, listX + 96, ry, color, false);
            g.drawString(font, String.format("%03.0f", c.brg), listX + 124, ry, RadarWorkstationUi.MIL_TEXT, false);
            g.drawString(font, "AIR".equals(c.kind) ? "42.0" : "8.2", listX + 156, ry, RadarWorkstationUi.MIL_TEXT, false);
            row++;
        }
        if (row == 0) {
            g.drawCenteredString(font, p.feedOk ? "SCANNING…" : "NO FEED",
                    listX + listW / 2, listTop + listBodyH / 2 - 4,
                    p.feedOk ? RadarWorkstationUi.MIL_MUTED : RadarWorkstationUi.MIL_WARN);
            if (p.feedOk) {
                g.drawCenteredString(font, "等待扫线照射", listX + listW / 2, listTop + listBodyH / 2 + 8,
                        RadarWorkstationUi.MIL_MUTED);
            }
        }

        int dy = listTop + listBodyH + 6;
        RadarWorkstationUi.drawGroupBox(g, font, listX - 2, dy, listW + 4, detailH, "HOOK");
        g.fill(listX, dy + 8, listX + listW, dy + detailH - 2, 0xFF040A06);
        if (hook != null) {
            int tx = listX + 4;
            int ty = dy + 12;
            int lw = 28;
            RadarWorkstationUi.drawReadout(g, font, tx, ty, lw, "TK", hook.callsign,
                    hook.iffFriend ? RadarWorkstationUi.MIL_FRIEND : RadarWorkstationUi.MIL_AMBER);
            ty += 11;
            RadarWorkstationUi.drawReadout(g, font, tx, ty, lw, "BRG",
                    String.format("%03.0f°", hook.brg), RadarWorkstationUi.MIL_TEXT);
            ty += 11;
            RadarWorkstationUi.drawReadout(g, font, tx, ty, lw, "RNG",
                    String.format("%.0fm", hook.rng), RadarWorkstationUi.MIL_TEXT);
            ty += 11;
            RadarWorkstationUi.drawReadout(g, font, tx, ty, lw, "CRS",
                    String.format("%03.0f°", hook.brg), RadarWorkstationUi.MIL_TEXT);
            int tx2 = listX + listW / 2;
            ty = dy + 12;
            RadarWorkstationUi.drawReadout(g, font, tx2, ty, lw, "SPD",
                    "AIR".equals(hook.kind) ? "42.0m/s" : "8.2m/s", RadarWorkstationUi.MIL_TEXT);
            ty += 11;
            RadarWorkstationUi.drawReadout(g, font, tx2, ty, lw, "ALT",
                    "AIR".equals(hook.kind) ? "180" : "4", RadarWorkstationUi.MIL_TEXT);
            ty += 11;
            RadarWorkstationUi.drawReadout(g, font, tx2, ty, lw, "CLS",
                    hook.iffFriend ? hook.kind + "/FND" : hook.kind,
                    hook.iffFriend ? RadarWorkstationUi.MIL_FRIEND : RadarWorkstationUi.MIL_AMBER);
        } else {
            g.drawCenteredString(font, "选择航迹查看详情", listX + listW / 2, dy + detailH / 2,
                    RadarWorkstationUi.MIL_MUTED);
            g.drawCenteredString(font, "或点 PPI 目标 / TO FC 移交", listX + listW / 2, dy + detailH / 2 + 12,
                    RadarWorkstationUi.MIL_MUTED);
        }
    }

    private static void drawPpi(GuiGraphics g, Font font, LessonPlayer p) {
        int rx = RADAR_X;
        int ry = RADAR_Y;
        int size = RADAR_SIZE;
        RadarGuiTheme.drawScopeWell(g, rx, ry, size);
        int cx = rx + size / 2;
        int cy = ry + size / 2;
        int r = size / 2 - 2;
        RadarGuiTheme.drawCircle(g, cx, cy, r - 1, 0xFF3CFF6A);
        RadarGuiTheme.drawCircle(g, cx, cy, r, 0xFF1A4A32);
        int[] rings = {25, 50, 75, 100};
        for (int ring : rings) {
            int rr = (int) (ring / 100.0 * r);
            RadarGuiTheme.drawCircle(g, cx, cy, rr, 0xFF1A4A32);
            int meters = p.rangeM * ring / 100;
            String lab = meters >= 1000 ? String.format("%.1fk", meters / 1000.0) : Integer.toString(meters);
            g.drawString(font, lab, cx + 3, cy - rr + 2, RadarGuiTheme.C_MUTED, false);
        }
        g.fill(cx, ry + 2, cx + 1, ry + size - 2, 0xFF1A4A32);
        g.fill(rx + 2, cy, rx + size - 2, cy + 1, 0xFF1A4A32);
        g.fill(cx - 2, cy - 2, cx + 3, cy + 3, 0xFF3CFF6A);
        g.drawCenteredString(font, "N", cx, ry + 4, RadarGuiTheme.C_MUTED);
        if (p.scanning) {
            RadarGuiTheme.drawSweepTrail(g, cx, cy, r - 2, p.sweepDeg, 52);
        }

        String mode = p.band + "/" + p.mode + " AP" + p.aperture + " ±40";
        g.drawString(font, mode, rx + 6, ry + 4, RadarWorkstationUi.MIL_PHOS, false);
        String range = p.rangeM + "m";
        g.drawString(font, range, rx + size - font.width(range) - 6, ry + 4, RadarWorkstationUi.MIL_TEXT, false);
        int footY = ry + size - 12;
        g.drawString(font, "TRK " + acquiredCount(p), rx + 6, footY, RadarWorkstationUi.MIL_TEXT, false);
        g.drawCenteredString(font, String.format("%03.0f", p.sweepDeg), rx + size / 2, footY, RadarWorkstationUi.MIL_PHOS);
        String ok = !p.feedOk ? "NO FEED" : (p.locked ? "LOCK" : "RDY");
        int okCol = !p.feedOk ? RadarWorkstationUi.MIL_WARN : RadarWorkstationUi.MIL_PHOS;
        g.drawString(font, ok, rx + size - font.width(ok) - 6, footY, okCol, false);

        float ox = p.originX();
        float oz = p.originZ();
        double scale = r / (double) Math.max(1, p.rangeM);
        for (LessonContact c : p.contacts) {
            if (!c.acquired || c.glow < 0.08f) continue;
            LessonActor a = p.actor(c.actorId);
            if (a == null || !a.shown) continue;
            double relX = (a.x - ox) * 92.0;
            double relZ = (a.z - oz) * 92.0;
            int px = cx + (int) (relX * scale);
            int py = cy + (int) (relZ * scale);
            if (Math.hypot(px - cx, py - cy) > r - 6) continue;
            if (c.iffFriend) {
                RadarWorkstationUi.drawIffFriendBlip(g, font, px, py);
                if (c.locked) RadarGuiTheme.drawCircle(g, px, py, 8, 0xFF3CFF6A);
                continue;
            }
            int blip = "AIR".equals(c.kind) ? 3 : 4;
            int aCol = (int) (0x40 + 0xBF * c.glow);
            int col = (aCol << 24) | (("AIR".equals(c.kind) ? 0x3D8BFF : 0x3CFF6A) & 0xFFFFFF);
            g.fill(px - blip / 2, py - blip / 2, px + blip / 2 + 1, py + blip / 2 + 1, col);
            if (c.locked) RadarGuiTheme.drawCircle(g, px, py, blip + 3, 0xFF3CFF6A);
            String l1 = String.format("%03.0f/%.0f", c.brg, c.rng);
            String l2 = "AIR".equals(c.kind) ? "AIR" : "SURF";
            int tw = Math.max(font.width(l1), font.width(l2)) + 4;
            int tx = Math.min(rx + size - tw - 2, Math.max(rx + 2, px + 8));
            int ty = Math.min(ry + size - 22, Math.max(ry + 14, py - 8));
            g.fill(tx - 1, ty - 1, tx + tw, ty + 18, 0xCC020805);
            g.drawString(font, l1, tx, ty, c.locked ? RadarWorkstationUi.MIL_AMBER : RadarWorkstationUi.MIL_PHOS, false);
            g.drawString(font, l2, tx, ty + 9, RadarWorkstationUi.MIL_TEXT, false);
        }
    }

    private static void drawSoftKeys(GuiGraphics g, Font font, LessonPlayer p) {
        int by = BTN_Y + 12;
        fillBtn(g, font, 6, by, 44, 16, p.powered ? "PWR" : "OFF", p.powered);
        fillBtn(g, font, NW - 150, by, 32, 16, "ANT", p.antPage);
        fillBtn(g, font, NW - 96, by, 56, 16, "TO FC", "track".equals(p.gui) || p.locked);
        g.fill(NW - 114, by, NW - 98, by + 16, 0x44040A06);
        g.drawCenteredString(font, "<", NW - 106, by + 4, RadarWorkstationUi.MIL_MUTED);
        g.fill(NW - 38, by, NW - 22, by + 16, 0x44040A06);
        g.drawCenteredString(font, ">", NW - 30, by + 4, RadarWorkstationUi.MIL_MUTED);
    }

    private static void drawSel(GuiGraphics g, Font font, int x, int y, int w, int h, String lab, boolean on) {
        g.fill(x, y, x + w, y + h, on ? 0x883CFF6A : 0x44040A06);
        RadarGuiTheme.drawBorder(g, x, y, w, h, on ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_PHOS_DIM);
        g.drawCenteredString(font, lab, x + w / 2, y + 3,
                on ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_MUTED);
    }

    private static void fillBtn(GuiGraphics g, Font font, int x, int y, int w, int h, String lab, boolean on) {
        g.fill(x, y, x + w, y + h, on ? 0x663CFF6A : 0x44040A06);
        RadarGuiTheme.drawBorder(g, x, y, w, h, on ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_WARN);
        g.drawCenteredString(font, lab, x + w / 2, y + 4,
                on ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_TEXT);
    }

    private static void fillTiny(GuiGraphics g, Font font, int x, int y, int w, int h, String lab, boolean on) {
        g.fill(x, y, x + w, y + h, on ? 0xFF122038 : 0xFF081018);
        RadarGuiTheme.drawBorder(g, x, y, w, h, on ? NATO : NATO_DIM);
        g.drawCenteredString(font, lab, x + w / 2, y + 2, on ? 0xFFB8D8FF : 0xFF9EC8FF);
    }

    private static int acquiredCount(LessonPlayer player) {
        int n = 0;
        for (LessonContact c : player.contacts) if (c.acquired) n++;
        return n;
    }
}
