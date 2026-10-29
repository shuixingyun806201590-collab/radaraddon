package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import com.yourname.radaraddon.vehicle.wheel.TrackGearbox;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 思索履带：坐上车的游戏画面，左下角驾驶 HUD 跟 {@code TrackDriveFx.overlay} 同一套（档位 / 转速条 / 车速 / 左右履带），
 * 下车修理时屏幕中间的进度条跟 {@code TrackRepairClient.overlay} 同一套。状态读 {@link LessonPlayer#vals}：
 * gear、shift(up/down)、eng(0-100)、kmh、L/R(ok|dmg:NN|broken|off|nodrive)、repair(fix|relay|splice:NN)、bar(语言键|参数)。
 * 必须顶层类。
 */
public final class LessonTrackHudPainter {

    public static final int NW = 300;
    public static final int NH = 170;

    private LessonTrackHudPainter() {}

    public static boolean uses(LessonPlayer p) {
        return p != null && "track_hud".equals(p.gui);
    }

    public static void paintNative(GuiGraphics g, Font font, LessonPlayer p) {
        g.fillGradient(0, 0, NW, NH * 55 / 100, 0xFF5E7FA8, 0xFF9DB6CF);
        g.fillGradient(0, NH * 55 / 100, NW, NH, 0xFF4B5A33, 0xFF2E3820);
        boolean seated = !"0".equals(p.val("seated", "1"));
        if (seated) {
            g.fill(0, NH * 55 / 100 + 8, NW, NH * 55 / 100 + 26, 0xFF3A3F36);
            g.fill(NW / 2 - 60, NH - 40, NW / 2 + 60, NH, 0xFF505A48);
            g.fill(NW / 2 - 4, NH - 54, NW / 2 + 4, NH - 40, 0xFF3B4434);
        } else {
            g.fill(NW / 2 - 70, NH * 55 / 100 - 6, NW / 2 + 70, NH * 55 / 100 + 30, 0xFF4C5244);
            for (int i = 0; i < 9; i++) {
                int x = NW / 2 - 66 + i * 15;
                g.fill(x, NH * 55 / 100 + 14, x + 12, NH * 55 / 100 + 28, 0xFF26291F);
            }
        }
        g.fill(NW / 2 - 4, NH / 2, NW / 2 + 5, NH / 2 + 1, 0xE0FFFFFF);
        g.fill(NW / 2, NH / 2 - 4, NW / 2 + 1, NH / 2 + 5, 0xE0FFFFFF);
        hotbar(g);
        if (seated) hud(g, font, p);
        repair(g, font, p);
        String bar = p.val("bar", "");
        if (!bar.isEmpty()) {
            String[] parts = bar.split("\\|");
            Object[] args = new Object[parts.length - 1];
            System.arraycopy(parts, 1, args, 0, args.length);
            g.drawCenteredString(font, LessonUiKit.tr(parts[0], args), NW / 2, NH - 40, 0xFFFFFFFF);
        }
    }

    private static void hotbar(GuiGraphics g) {
        int w = 182 * 2 / 3;
        int x = (NW - w) / 2;
        int y = NH - 16;
        g.fill(x, y, x + w, y + 14, 0x99000000);
        LessonUiKit.stroke(g, x, y, w, 14, 0xFF8A8A8A);
        for (int i = 1; i < 9; i++) g.fill(x + i * w / 9, y + 1, x + i * w / 9 + 1, y + 13, 0x668A8A8A);
    }

    /** TrackDriveFx.overlay：x = 8，y = 屏高 − 58。 */
    private static void hud(GuiGraphics g, Font font, LessonPlayer p) {
        int x = 8;
        int y = NH - 58;
        g.fill(x - 3, y - 3, x + 128, y + 40, 0x90081008);
        String gear = p.val("gear", "N");
        String shift = p.val("shift", "");
        if (!shift.isEmpty() && (p.tick / 3) % 2 == 0) gear = gear + ("up".equals(shift) ? "↑" : "↓");
        g.drawString(font, gear, x, y, RadarWorkstationUi.MIL_PHOS, false);
        double engine = Math.max(0.0, Math.min(1.0, p.num("eng", 0) / 100.0));
        if (engine > 0.05) engine = Math.min(1.0, engine + 0.02 * Math.sin(p.tick * 0.5));
        int rpm = (int) Math.round(TrackGearbox.RATED_RPM * engine / 10.0) * 10;
        int bw = 70;
        int bx = x + 22;
        g.fill(bx, y + 1, bx + bw, y + 7, 0x60203828);
        g.fill(bx, y + 1, bx + (int) Math.round(bw * engine), y + 7,
                engine > 0.95 ? 0xFFE0A030 : RadarWorkstationUi.MIL_PHOS);
        g.drawString(font, rpm + "", bx + bw + 4, y, RadarWorkstationUi.MIL_TEXT, false);
        g.drawString(font, LessonUiKit.tr("radaraddon.track.hud.speed", p.num("kmh", 0)), x, y + 12,
                RadarWorkstationUi.MIL_TEXT, false);
        side(g, font, x, y + 24, "L", p.val("L", "ok"));
        side(g, font, x + 62, y + 24, "R", p.val("R", "ok"));
    }

    private static void side(GuiGraphics g, Font font, int x, int y, String name, String state) {
        String key;
        int col;
        int hp = 100;
        if (state.startsWith("dmg:")) {
            try {
                hp = Integer.parseInt(state.substring(4));
            } catch (NumberFormatException ignored) {
                hp = 50;
            }
            key = "radaraddon.track.hud.damaged";
            col = 0xFFE0E060;
        } else if ("off".equals(state)) {
            key = "radaraddon.track.hud.off";
            col = 0xFFFF4040;
        } else if ("broken".equals(state)) {
            key = "radaraddon.track.hud.broken";
            col = 0xFFFFB030;
        } else if ("nodrive".equals(state)) {
            key = "radaraddon.track.hud.nodrive";
            col = 0xFFFFB030;
        } else {
            key = "radaraddon.track.hud.ok";
            col = RadarWorkstationUi.MIL_PHOS;
        }
        g.drawString(font, name + " " + LessonUiKit.tr(key, hp), x, y, col, false);
    }

    /** TrackRepairClient.overlay：屏幕中间偏下，120×6 进度条。 */
    private static void repair(GuiGraphics g, Font font, LessonPlayer p) {
        String r = p.val("repair", "");
        int colon = r.indexOf(':');
        if (colon < 0) return;
        String kind = r.substring(0, colon);
        int pct;
        try {
            pct = Integer.parseInt(r.substring(colon + 1));
        } catch (NumberFormatException e) {
            return;
        }
        String key = "relay".equals(kind) ? "radaraddon.track.repair.hud_relay"
                : "splice".equals(kind) ? "radaraddon.track.repair.hud_splice" : "radaraddon.track.repair.hud";
        int w = 120;
        int h = 6;
        int x = (NW - w) / 2;
        int y = NH / 2 + 18;
        double frac = Math.max(0.0, Math.min(1.0, pct / 100.0));
        g.drawCenteredString(font, LessonUiKit.tr(key, pct), x + w / 2, y - 11, RadarWorkstationUi.MIL_PHOS);
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xC0101810);
        g.fill(x, y, x + (int) Math.round(w * frac), y + h, RadarWorkstationUi.MIL_PHOS);
    }
}
