package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.client.hmd.HmdSymbology;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 思索机载 HUD：座舱视角 + 机载雷达框，两排按钮的顺序、宽度、亮法跟 {@code HudRadarScope}（CTL 开名字）一致：
 * 上排 TWS SCR STT HMS 2 4 8 …… HOOK BRK GR ULK，其上一行弹射钮 CAT/LNCH V60 UNH；下排 FIRE ARM EO DL HA [ ] ^ v REJ CTL。
 * 光电头瞄（HA）画四角框与 EO HMS / EO LCK。状态读 {@link LessonPlayer#vals}：mode、rng、gear(DN|UP|MD|MU|无)、
 * brake(BRK|PRK|空)、brk(1=亮)、hook(HOOK|TRAP|空)、hookon、cat(ZONE|ALIGN|HOOKED|空)、catv、ha、eo(acq|lck)、gs(地速 m/s)、ground、bar(动作栏：语言键|参数)。
 * 必须顶层类。
 */
public final class LessonHudScopePainter {

    public static final int NW = 520;
    public static final int NH = 230;

    /** 雷达框放右侧，让出屏幕中心给准星与光电头瞄框；宽度放得下下排 11 个钮。 */
    private static final int LW = 232;
    private static final int LH = 150;
    private static final int LX = NW - LW - 8;
    private static final int LY = 48;

    private LessonHudScopePainter() {}

    public static boolean uses(LessonPlayer p) {
        return p != null && "hud_scope".equals(p.gui);
    }

    public static void paintNative(GuiGraphics g, Font font, LessonPlayer p) {
        boolean ground = !"0".equals(p.val("ground", "1"));
        g.fillGradient(0, 0, NW, NH, 0xFF6F8FB4, 0xFFB3C6D8);
        if (ground) {
            g.fill(0, NH * 62 / 100, NW, NH, 0xFF5D6670);
            g.fill(NW / 2 - 8, NH * 62 / 100, NW / 2 + 8, NH, 0xFF8C949C);
            for (int i = 0; i < 6; i++) {
                int y = NH * 62 / 100 + 6 + i * 12;
                g.fill(NW / 2 - 1, y, NW / 2 + 1, y + 6, 0xFFE8E8E8);
            }
        }
        g.fill(0, NH - 26, NW, NH, 0xFF1C2024);
        int phos = HmdSymbology.withAlpha(RadarWorkstationUi.MIL_PHOS, 0.9f);
        HmdSymbology.hLine(g, NW / 2 - 14, NW / 2 - 4, NH / 2, phos);
        HmdSymbology.hLine(g, NW / 2 + 4, NW / 2 + 14, NH / 2, phos);
        HmdSymbology.vLine(g, NW / 2, NH / 2 - 10, NH / 2 - 4, phos);
        HmdSymbology.text(g, font, String.format("GS %d", p.num("gs", 0)), 10, NH / 2 - 4, phos);
        HmdSymbology.text(g, font, "HDG 090", NW / 2 - 20, 6, phos);
        int lx = LX;
        int ly = LY;
        int lw = LW;
        int lh = LH;
        g.fill(lx, ly, lx + lw, ly + lh, 0x66020810);
        LessonUiKit.stroke(g, lx, ly, lw, lh, HmdSymbology.withAlpha(RadarWorkstationUi.MIL_PHOS, 0.55f));
        for (int i = 1; i < 4; i++) {
            g.fill(lx + i * lw / 4, ly + 12, lx + i * lw / 4 + 1, ly + lh - 40, 0x223CFF6A);
            g.fill(lx + 2, ly + 12 + i * (lh - 52) / 4, lx + lw - 2, ly + 13 + i * (lh - 52) / 4, 0x223CFF6A);
        }
        String mode = p.val("mode", "TWS");
        HmdSymbology.text(g, font, mode + "  " + p.num("rng", 8) + "km", lx + 4, ly + 3, phos);
        if (p.locked) {
            int tx = lx + lw * 62 / 100;
            int ty = ly + 40;
            RadarWorkstationUi.drawTdBox(g, tx, ty, 5, RadarWorkstationUi.MIL_AMBER, true, false);
        }
        buttons(g, font, p, lx, ly, lw, lh);
        headAim(g, font, p, phos);
        String bar = p.val("bar", "");
        if (!bar.isEmpty()) {
            String[] parts = bar.split("\\|");
            Object[] args = new Object[parts.length - 1];
            System.arraycopy(parts, 1, args, 0, args.length);
            g.drawCenteredString(font, LessonUiKit.tr(parts[0], args), NW / 2, NH - 18, 0xFFFFFFFF);
        }
        LessonUiKit.keycap(g, font, p, NW);
    }

    private static void headAim(GuiGraphics g, Font font, LessonPlayer p, int phos) {
        if (!p.on("ha")) return;
        int cx = NW / 2;
        int cy = NH / 2;
        String eo = p.val("eo", "");
        int half = "lck".equals(eo) ? 9 : 12;
        int c = "lck".equals(eo) ? RadarWorkstationUi.MIL_PHOS
                : ("acq".equals(eo) && LessonUiKit.blink(p, 4) ? RadarWorkstationUi.MIL_AMBER : phos);
        int len = 5;
        HmdSymbology.hLine(g, cx - half, cx - half + len, cy - half, c);
        HmdSymbology.vLine(g, cx - half, cy - half, cy - half + len, c);
        HmdSymbology.hLine(g, cx + half - len, cx + half, cy - half, c);
        HmdSymbology.vLine(g, cx + half, cy - half, cy - half + len, c);
        HmdSymbology.hLine(g, cx - half, cx - half + len, cy + half, c);
        HmdSymbology.vLine(g, cx - half, cy + half - len, cy + half, c);
        HmdSymbology.hLine(g, cx + half - len, cx + half, cy + half, c);
        HmdSymbology.vLine(g, cx + half, cy + half - len, cy + half, c);
        if ("lck".equals(eo)) {
            HmdSymbology.text(g, font, "EO LCK", cx - 18, cy + half + 4, RadarWorkstationUi.MIL_PHOS);
            HmdSymbology.text(g, font, "R 1.20", cx - 16, cy + half + 14, RadarWorkstationUi.MIL_PHOS);
        } else {
            HmdSymbology.text(g, font, "acq".equals(eo) ? "EO..." : "EO HMS", cx - 18, cy + half + 4, c);
        }
    }

    /** HudRadarScope 的两排钮（chrome = 显示名字）。 */
    private static void buttons(GuiGraphics g, Font font, LessonPlayer p, int lx, int ly, int lw, int lh) {
        String mode = p.val("mode", "TWS");
        int km = p.num("rng", 8);
        int by = ly + lh - 34;
        int bx = lx + 4;
        bx = LessonUiKit.hud(g, font, bx, by, 24, "TWS", "TWS".equals(mode));
        bx = LessonUiKit.hud(g, font, bx, by, 24, "SCR", "SCR".equals(mode));
        bx = LessonUiKit.hud(g, font, bx, by, 24, "STT", "STT".equals(mode));
        bx = LessonUiKit.hud(g, font, bx, by, 26, "HMS", "HMS".equals(mode));
        bx = LessonUiKit.hud(g, font, bx, by, 14, "2", km == 2);
        bx = LessonUiKit.hud(g, font, bx, by, 14, "4", km == 4);
        LessonUiKit.hud(g, font, bx, by, 14, "8", km == 8);
        LessonUiKit.hud(g, font, lx + lw - 26, by, 22, "ULK", false);
        String gear = p.val("gear", "");
        if (!gear.isEmpty()) {
            boolean blink = LessonUiKit.blink(p, 8);
            String lab = "MD".equals(gear) ? (blink ? "v" : "DN") : "MU".equals(gear) ? (blink ? "^" : "UP") : gear;
            LessonUiKit.hud(g, font, lx + lw - 50, by, 22, lab, "DN".equals(gear));
            String brake = p.val("brake", "BRK");
            LessonUiKit.hud(g, font, lx + lw - 74, by, 22, brake, p.on("brk") || "PRK".equals(brake));
        }
        String hook = p.val("hook", "");
        if (!hook.isEmpty()) {
            String lab = "BOLT".equals(hook) ? (LessonUiKit.blink(p, 6) ? "BOLT" : "") : hook;
            LessonUiKit.hud(g, font, lx + lw - 98, by, 22, lab, p.on("hookon") || "TRAP".equals(hook));
        }
        String cat = p.val("cat", "");
        if (!cat.isEmpty()) {
            int catY = by - 16;
            int catX = lx + lw - 26;
            boolean hooked = "HOOKED".equals(cat) || "ALIGN".equals(cat);
            if (hooked) {
                LessonUiKit.hud(g, font, catX, catY, 22, "UNH", false);
                catX -= 32;
            } else {
                catX -= 6;
            }
            LessonUiKit.hud(g, font, catX, catY, 28, "V" + p.num("catv", 60), false);
            catX -= 32;
            String lab = "ZONE".equals(cat) ? "HOOK"
                    : "ALIGN".equals(cat) ? (LessonUiKit.blink(p, 8) ? "ALGN" : "....")
                    : "HOOKED".equals(cat) ? "LNCH" : (LessonUiKit.blink(p, 5) ? "CAT" : ">>>");
            LessonUiKit.hud(g, font, catX, catY, 30, lab, hooked);
        }
        by = ly + lh - 18;
        bx = lx + 4;
        bx = LessonUiKit.hud(g, font, bx, by, 28, "FIRE", false);
        bx = LessonUiKit.hud(g, font, bx, by, 24, "ARM", false);
        bx = LessonUiKit.hud(g, font, bx, by, 20, "EO", p.on("eopod"));
        bx = LessonUiKit.hud(g, font, bx, by, 22, "DL", false);
        bx = LessonUiKit.hud(g, font, bx, by, 18, "HA", p.on("ha"));
        bx = LessonUiKit.hud(g, font, bx, by, 10, "[", false);
        bx = LessonUiKit.hud(g, font, bx, by, 10, "]", false);
        bx = LessonUiKit.hud(g, font, bx, by, 10, "^", false);
        bx = LessonUiKit.hud(g, font, bx, by, 10, "v", false);
        bx = LessonUiKit.hud(g, font, bx, by, 28, "NORM", false);
        LessonUiKit.hud(g, font, bx, by, 22, "CTL", false);
    }

    /** 上排 / 下排按钮的归一化中心，给假鼠标用。 */
    public static float[] at(String id) {
        int lx = LX;
        int ly = LY;
        int lw = LW;
        int lh = LH;
        int top = ly + lh - 34 + 7;
        int bot = ly + lh - 18 + 7;
        return switch (id) {
            case "gear" -> n(lx + lw - 39, top);
            case "brake" -> n(lx + lw - 63, top);
            case "hook" -> n(lx + lw - 87, top);
            case "cat" -> n(lx + lw - 26 - 32 - 32 + 15, top - 16);
            case "catv" -> n(lx + lw - 26 - 32 + 14, top - 16);
            case "ha" -> n(lx + 4 + 30 + 26 + 22 + 24 + 9, bot);
            case "eo" -> n(lx + 4 + 30 + 26 + 10, bot);
            case "stt" -> n(lx + 4 + 52 + 12, top);
            case "scr" -> n(lx + 4 + 26 + 12, top);
            default -> new float[]{-1f, -1f};
        };
    }

    private static float[] n(int x, int y) {
        return new float[]{x / (float) NW, y / (float) NH};
    }
}
