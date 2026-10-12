package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.ew.EwMode;
import com.yourname.radaraddon.ew.EwPodSnap;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * ESM / EW 套件绘制。顶层类，禁止塞进 Screen 内部 record。
 */
public final class EsmSuitePainter {
    public static final int EA = 0xFFFF3DAA;
    public static final int EP = 0xFF40F0FF;
    public static final int GST = 0xFFFFCC44;
    public static final int PHOS = 0xFF3CFF9A;
    public static final int DIM = 0xFF3A5A4A;
    public static final int WARN = 0xFFFF5533;
    public static final int TEXT = 0xFFD8FFE8;

    private static final String[] DIRS = {"东", "东南", "南", "西南", "西", "西北", "北", "东北"};
    private static final String[] BANDS = {"HF", "VHF", "UHF", "L", "S", "C", "X", "Ku", "K", "Ka", "mm", "IR"};

    private EsmSuitePainter() {}

    public static void drawHeader(GuiGraphics g, Font font, int x, int y, int w,
                                  boolean powered, boolean alert, String threatChip, int threatCol) {
        g.fill(x + 6, y + 4, x + 12, y + 10, powered ? PHOS : WARN);
        if (alert && blink(90)) {
            g.fill(x + 14, y + 4, x + 20, y + 10, WARN);
        }
        g.drawString(font, "EW SUITE  AN/SLQ-POD", x + 24, y + 4, PHOS, false);
        int tw = font.width(threatChip);
        g.fill(x + w - tw - 18, y + 3, x + w - 8, y + 15, 0x66000000);
        g.drawString(font, threatChip, x + w - tw - 14, y + 4, threatCol, false);
    }

    public static void drawFeRails(GuiGraphics g, Font font, int x, int y, int w, EwPodSnap ew) {
        boolean has = ew != null && ew.hasEw;
        int fe = has ? ew.fePct : 0;
        int ef = has ? ew.effectPct : 0;
        g.drawString(font, has ? "POD FE" : "NO POD", x, y, has ? DIM : WARN, false);
        drawBar(g, x + 42, y + 1, Math.max(40, w / 2 - 78), 7, fe / 100f, has ? PHOS : WARN);
        String remain = has && ew.jamRemainSec > 0
                ? String.format("%d:%02d", ew.jamRemainSec / 60, ew.jamRemainSec % 60)
                : (fe + "%");
        g.drawString(font, remain, x + w / 2 - 28, y, TEXT, false);
        g.drawString(font, "EFF", x + w / 2 + 18, y, DIM, false);
        drawBar(g, x + w / 2 + 40, y + 1, Math.max(36, w / 2 - 88), 7, ef / 100f, modeCol(has ? ew.mode : EwMode.OFF));
        g.drawString(font, ef + "%", x + w - 28, y, TEXT, false);
        if (has && ew.dfLive()) {
            g.drawString(font, "DF " + ew.dfPct + "%", x + w - 72, y + 10, EP, false);
        } else if (has && ew.beamLive()) {
            g.drawString(font, ew.hdn() ? "HDN 雪花保锁" : "BEAM 压制", x + w - 88, y + 10, EA, false);
        } else if (has && ew.spoofLive()) {
            g.drawString(font, "SPOOF 假目标", x + w - 88, y + 10, EP, false);
        }
    }

    public static void drawRwr(GuiGraphics g, Font font,
                               int cx, int cy, int r,
                               int threatDir, int threatLevel,
                               int missileDir, boolean missile,
                               EwPodSnap ew, byte rwrKind, int statusTop, int rwrPacked) {
        long t = System.currentTimeMillis();
        RadarGuiTheme.drawScopeWellClean(g, cx - r, cy - r, r * 2);
        g.fill(cx - r + 3, cy - r + 3, cx + r - 3, cy + r - 3, 0xFF031018);
        for (int pct : new int[]{35, 70, 100}) {
            RadarGuiTheme.drawArc(g, cx, cy, r * pct / 100, 0, 360, 0x3320A070);
        }
        for (int i = 0; i < 8; i++) {
            double a = Math.toRadians(i * 45.0);
            int x0 = cx + (int) (Math.cos(a) * (r - 1));
            int y0 = cy + (int) (Math.sin(a) * (r - 1));
            int x1 = cx + (int) (Math.cos(a) * (r - 9));
            int y1 = cy + (int) (Math.sin(a) * (r - 9));
            RadarGuiTheme.drawLine(g, x0, y0, x1, y1, 0xAA3CFF9A);
        }
        g.fill(cx - r + 10, cy, cx + r - 10, cy + 1, 0x2200E8FF);
        g.fill(cx, cy - r + 10, cx + 1, cy + r - 10, 0x2200E8FF);
        g.fill(cx - 3, cy - 3, cx + 4, cy + 4, 0xFF0A1820);
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, PHOS);

        if (missile) {
            float pulse = (float) (0.4 + 0.35 * Math.sin(t / 90.0));
            int a = (int) (0x18 + 0x28 * pulse) << 24;
            g.fill(cx - r + 4, cy - r + 4, cx + r - 4, cy + r - 4, a | 0xFF2200);
        }

        boolean anySpike = false;
        for (int i = 0; i < 8; i++) {
            int kind = com.yourname.radaraddon.ew.EwRwrSampler.sectorKind(rwrPacked, i);
            boolean isM = missile && missileDir == i || kind == 3;
            boolean isT = kind == 1 || kind == 2 || (threatDir == i && threatLevel > 0);
            int lvl = kind == 2 || (threatDir == i && threatLevel == 2) ? 2 : (isT ? 1 : 0);
            if (isM || isT) {
                anySpike = true;
                drawSector(g, cx, cy, r - 3, i, isM, isM ? 2 : lvl, t);
                double mid = Math.toRadians(i * 45.0 + 22.5);
                int tipX = (int) (cx + (r - 14) * Math.cos(mid));
                int tipY = (int) (cy + (r - 14) * Math.sin(mid));
                int tipColor = isM || lvl == 2 ? WARN : PHOS;
                RadarGuiTheme.drawDiamond(g, tipX, tipY, kind == 1 ? 3 : 4, tipColor);
            }
            String label = DIRS[i];
            double la = Math.toRadians(i * 45.0 + 22.5);
            int lx = (int) (cx + (r + 11) * Math.cos(la));
            int ly = (int) (cy + (r + 11) * Math.sin(la));
            ly = Math.max(cy - r - 14, Math.min(statusTop - 8, ly));
            int tw = font.width(label);
            int col = isM || lvl == 2 ? WARN : (isT ? PHOS : DIM);
            g.drawString(font, label, lx - tw / 2, ly - 3, col, false);
        }

        EwMode mode = ew != null && ew.hasEw ? ew.mode : EwMode.OFF;
        if (ew != null && ew.hasCue) {
            double cue = Math.toRadians(ew.cueDeg);
            int tx = (int) (cx + (r - 8) * Math.cos(cue));
            int ty = (int) (cy + (r - 8) * Math.sin(cue));
            RadarGuiTheme.drawLine(g, cx, cy, tx, ty, mode == EwMode.EA ? EA : (mode == EwMode.OFF ? PHOS : EP));
            if (ew.dfLive()) {
                RadarGuiTheme.drawArc(g, cx, cy, r - 10, ew.cueDeg - 16, ew.cueDeg + 16, EP);
                drawBar(g, cx - 22, cy + r / 3, 44, 4, ew.dfPct / 100f, EP);
            }
            if (mode == EwMode.EA) {
                int sector = (int) (Math.floor((ew.cueDeg + 22.5) / 45.0)) & 7;
                drawEaHash(g, cx, cy, r - 6, sector, t);
            }
        } else if (mode == EwMode.EA && threatDir >= 0 && threatDir < 8) {
            drawEaHash(g, cx, cy, r - 6, threatDir, t);
        } else if ((mode == EwMode.EP || mode == EwMode.GST) && threatDir >= 0) {
            double mid = Math.toRadians(threatDir * 45.0 + 22.5);
            int tx = (int) (cx + (r - 16) * Math.cos(mid));
            int ty = (int) (cy + (r - 16) * Math.sin(mid));
            int col = mode == EwMode.GST ? GST : EP;
            RadarGuiTheme.drawDiamond(g, tx, ty, 5, col);
            RadarGuiTheme.drawCornerBox(g, tx, ty, 16, 5, 2, col);
        }

        double sweep;
        int active = missile ? missileDir : threatDir;
        if (anySpike && active >= 0 && active < 8) {
            sweep = active * 45.0 + 22.5 + 6.0 * Math.sin(t / 280.0);
        } else if (ew != null && ew.hasCue) {
            sweep = ew.cueDeg;
        } else {
            sweep = (t % 4800L) / 4800.0 * 360.0;
        }
        RadarGuiTheme.drawCleanSweep(g, cx, cy, r - 5, sweep);

        g.drawCenteredString(font, rwrLabel(rwrKind, threatLevel, missile), cx, cy + r - 12, DIM);
        g.drawCenteredString(font, "点盘设定干扰方向", cx, cy + r + 2, 0xFF2A4A40);
    }

    public static void drawRwr(GuiGraphics g, Font font,
                               int cx, int cy, int r,
                               int threatDir, int threatLevel,
                               int missileDir, boolean missile,
                               EwPodSnap ew, byte rwrKind, int statusTop) {
        drawRwr(g, font, cx, cy, r, threatDir, threatLevel, missileDir, missile, ew, rwrKind, statusTop, 0);
    }

    public static void drawRight(GuiGraphics g, Font font,
                                 int x, int y, int w, int h,
                                 int threatDir, int threatLevel, boolean missile, int missileDir,
                                 EwPodSnap ew, byte rwrKind) {
        g.fill(x, y, x + w, y + h, 0xCC041018);
        g.fill(x, y, x + 2, y + h, PHOS);
        int yy = y + 4;
        g.drawString(font, "EMITTER", x + 6, yy, DIM, false);
        yy += 11;
        String row = emitterLine(threatDir, threatLevel, missile, missileDir);
        int rowCol = missile || threatLevel == 2 ? WARN : (threatLevel == 1 ? PHOS : DIM);
        g.drawString(font, row, x + 6, yy, rowCol, false);
        yy += 12;
        if (ew != null && ew.hasDesignate) {
            g.drawString(font, String.format("DES %.0f %.0f", ew.desX, ew.desZ), x + 6, yy, EP, false);
        } else {
            g.drawString(font, "DES ----", x + 6, yy, DIM, false);
        }
        yy += 14;
        g.drawString(font, "SPECTRUM", x + 6, yy, DIM, false);
        yy += 11;
        int specH = Math.max(48, h - (yy - y) - 52);
        drawSpectrum(g, font, x + 6, yy, w - 12, specH, rwrKind, threatLevel, missile, ew);
        yy += specH + 6;
        g.drawString(font, "POD " + (ew != null && ew.hasEw ? ew.mode.hudTag() : "NONE"),
                x + 6, yy, ew != null && ew.hasEw ? modeCol(ew.mode) : WARN, false);
        yy += 11;
        String hint = (ew == null || !ew.hasEw) ? "舰上需 radaraddon:ew_pod"
                : (ew.mode == EwMode.OFF ? "点盘设方位后按 EA/EP"
                : (ew.dfLive() ? ("测向 " + ew.dfPct + "%")
                : (ew.mode == EwMode.EA ? (ew.beamLive() ? "压制束 LIVE" : "EA 等待测向")
                : "EP 假目标注入")));
        g.drawString(font, hint, x + 6, yy, DIM, false);
    }

    public static void drawCards(GuiGraphics g, Font font,
                                 int x, int y, int w,
                                 int chaffCount, int chaffMax, boolean chaffOn,
                                 EwPodSnap ew, boolean deceptionActive) {
        int gap = 5;
        int tileW = (w - gap * 2) / 3;
        int tileH = 42;
        float chaffProg = Math.min(1f, chaffCount / (float) Math.max(1, chaffMax));
        int chaffFill = chaffOn ? (blink(120) ? WARN : 0xFFAA3333) : (chaffCount > 0 ? PHOS : RadarGuiTheme.C_AMBER);
        RadarGuiTheme.drawResourceCard(g, font, x, y, tileW, tileH,
                "诱饵", chaffOn ? ("自动 " + chaffCount) : (chaffCount + "发"),
                chaffFill, chaffProg, chaffFill);

        boolean hasEw = ew != null && ew.hasEw;
        boolean ea = hasEw && ew.mode == EwMode.EA;
        float jamProg = hasEw ? ew.effectPct / 100f : 0f;
        int jamFill = ea ? EA : (hasEw ? PHOS : DIM);
        String jamVal = !hasEw ? "需舱" : (ea ? "EA LIVE" : "STBY");
        RadarGuiTheme.drawResourceCard(g, font, x + tileW + gap, y, tileW, tileH,
                "干扰 EA", jamVal, jamFill, Math.max(0.08f, jamProg), jamFill);

        boolean ep = hasEw && (ew.mode == EwMode.EP || ew.mode == EwMode.GST);
        int decFill = ep ? (ew.mode == EwMode.GST ? GST : EP) : (deceptionActive ? EP : DIM);
        String decVal = !hasEw ? "需舱" : (ep ? ew.mode.hudTag() : "STBY");
        RadarGuiTheme.drawResourceCard(g, font, x + (tileW + gap) * 2, y, tileW, tileH,
                "欺骗 EP", decVal, decFill, ep ? Math.max(0.2f, ew.effectPct / 100f) : 0.08f, decFill);
    }

    public static double bearingFromClick(double mx, double my, int cx, int cy) {
        return Math.toDegrees(Math.atan2(my - cy, mx - cx));
    }

    public static boolean inDisk(double mx, double my, int cx, int cy, int r) {
        double dx = mx - cx;
        double dy = my - cy;
        return dx * dx + dy * dy <= (double) r * r;
    }

    public static int cardAt(double mx, double my, int x, int y, int w, int h) {
        int gap = 5;
        int tileW = (w - gap * 2) / 3;
        if (my < y || my > y + h) return -1;
        for (int i = 0; i < 3; i++) {
            int tx = x + i * (tileW + gap);
            if (mx >= tx && mx <= tx + tileW) return i;
        }
        return -1;
    }

    public static int modeCol(EwMode mode) {
        if (mode == null) return DIM;
        return switch (mode) {
            case EA -> EA;
            case EP -> EP;
            case GST -> GST;
            default -> DIM;
        };
    }

    private static void drawBar(GuiGraphics g, int x, int y, int w, int h, float p, int col) {
        g.fill(x, y, x + w, y + h, 0xFF061018);
        int fill = x + Math.max(1, (int) (w * Math.max(0f, Math.min(1f, p))));
        g.fill(x, y, fill, y + h, col);
        g.fill(x, y, x + w, y + 1, 0x6620A070);
    }

    private static void drawSector(GuiGraphics g, int cx, int cy, int r, int sector,
                                   boolean missile, int level, long t) {
        double start = sector * 45.0;
        double end = start + 45.0;
        int fill;
        if (missile) {
            float pulse = (float) (0.5 + 0.5 * Math.sin(t / 110.0));
            fill = ((int) (0x50 + 0x40 * pulse) << 24) | 0xFF2200;
        } else if (level == 2) {
            float pulse = (float) (0.5 + 0.5 * Math.sin(t / 150.0));
            fill = ((int) (0x40 + 0x38 * pulse) << 24) | 0xFF4422;
        } else {
            float pulse = (float) (0.5 + 0.5 * Math.sin(t / 400.0));
            fill = ((int) (0x28 + 0x28 * pulse) << 24) | 0x00FF66;
        }
        RadarGuiTheme.fillWedge(g, cx, cy, r, start, end, 3, fill);
        int arcColor = missile || level == 2 ? WARN : PHOS;
        RadarGuiTheme.drawArc(g, cx, cy, r, start, end, arcColor);
    }

    private static void drawEaHash(GuiGraphics g, int cx, int cy, int r, int sector, long t) {
        double start = sector * 45.0;
        double end = start + 45.0;
        RadarGuiTheme.fillWedge(g, cx, cy, r, start, end, 4, 0x33FF3DAA);
        long s = t * 0x9E3779B97F4A7C15L;
        for (int i = 0; i < 70; i++) {
            s = s * 6364136223846793005L + 1L;
            int h = (int) (s >>> 32);
            double u = (h & 0xFFFF) / 65535.0;
            double v = ((h >>> 16) & 0xFFFF) / 65535.0;
            double a = Math.toRadians(start + u * (end - start));
            double rr = Math.sqrt(v) * r;
            int px = cx + (int) (Math.cos(a) * rr);
            int py = cy + (int) (Math.sin(a) * rr);
            g.fill(px, py, px + 1, py + 1, (h & 1) == 0 ? 0xE8FF3DAA : 0xA0FFE8D0);
        }
    }

    private static void drawSpectrum(GuiGraphics g, Font font, int x, int y, int w, int h,
                                     byte rwrKind, int threatLevel, boolean missile, EwPodSnap ew) {
        g.fill(x, y, x + w, y + h, 0xFF02080C);
        int rows = BANDS.length;
        int rowH = Math.max(3, h / rows);
        long now = System.currentTimeMillis();
        int hot = hotBand(rwrKind, threatLevel, missile);
        boolean ea = ew != null && ew.hasEw && ew.mode == EwMode.EA;
        for (int i = 0; i < rows; i++) {
            int ry = y + i * rowH;
            long s = (now / 70) * 31L + i * 97L;
            int amp = 8 + (int) ((s * 13 + i * 17) % Math.max(8, w - 28));
            if (i == hot) amp = Math.max(amp, w - 36);
            int col = i == hot ? (missile ? WARN : PHOS) : 0xFF1A4030;
            if (ea && i == hot) col = blink(80) ? EA : 0xFFFF88CC;
            g.fill(x + 22, ry + 1, x + 22 + amp, ry + rowH - 1, col);
            if (i % 2 == 0) {
                g.drawString(font, BANDS[i], x + 1, ry, i == hot ? TEXT : DIM, false);
            }
        }
        int scan = (int) ((now / 40) % Math.max(1, h - 2));
        g.fill(x, y + scan, x + w, y + scan + 1, 0x443CFF9A);
    }

    private static int hotBand(byte rwrKind, int threatLevel, boolean missile) {
        if (missile) return 7;
        return switch (rwrKind) {
            case 1 -> 3;
            case 2 -> 6;
            case 3 -> 6;
            case 4 -> 7;
            default -> threatLevel > 0 ? 4 : 5;
        };
    }

    private static String rwrLabel(byte kind, int threatLevel, boolean missile) {
        if (missile) return "MSL";
        return switch (kind) {
            case 1 -> "SRCH";
            case 2 -> "STT";
            case 3 -> "SARH";
            case 4 -> "PITBULL";
            default -> threatLevel == 2 ? "FC" : (threatLevel == 1 ? "SRCH" : "CLR");
        };
    }

    private static String emitterLine(int threatDir, int threatLevel, boolean missile, int missileDir) {
        if (missile) {
            String d = (missileDir >= 0 && missileDir < 8) ? DIRS[missileDir] : "?";
            return "MSL  " + d + "  INBOUND";
        }
        if (threatLevel <= 0) return "CLEAR  ----";
        String d = (threatDir >= 0 && threatDir < 8) ? DIRS[threatDir] : "?";
        return (threatLevel == 2 ? "FC LOCK  " : "SEARCH  ") + d;
    }

    private static boolean blink(int periodMs) {
        return (System.currentTimeMillis() / periodMs) % 2 == 0;
    }
}
