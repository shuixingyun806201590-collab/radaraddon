package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.client.screen.EcsUi;
import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;

/**
 * GAL-2 思索画家共用的按钮外观：照抄真机控件的 renderWidget（DdiSoftKey / StyledButton / PrimaryButton /
 * 原版 Button / EcsButton / HUD 机载钮），只画不点。文字走语言文件与真实按键绑定。必须顶层类。
 */
public final class LessonUiKit {

    private LessonUiKit() {}

    /** 语言文件取字，带参数。 */
    public static String tr(String key, Object... args) {
        return I18n.get(key, args);
    }

    /** 玩家当前绑定的键名（改过键就显示改后的）。 */
    public static String key(KeyMapping k) {
        return k == null ? "?" : k.getTranslatedKeyMessage().getString();
    }

    /** {@code RadarGuiTheme.DdiSoftKey}：雷达工作站底栏软键。 */
    public static void ddi(GuiGraphics g, Font font, int x, int y, int w, int h, String lab, boolean selected) {
        int fill = selected ? 0xFF145828 : 0xFF08140C;
        int border = selected ? RadarGuiTheme.C_ACCENT : 0xFF3A7050;
        int text = selected ? 0xFFFFFFFF : RadarGuiTheme.C_TEXT;
        g.fill(x, y, x + w, y + h, fill);
        g.fill(x, y, x + w, y + 1, selected ? 0x88FFFFFF : 0x553CFF6A);
        g.fill(x, y, x + 1, y + h, border);
        g.fill(x + w - 1, y, x + w, y + h, border);
        g.fill(x, y + h - 1, x + w, y + h, border);
        g.fill(x, y, x + w, y + 1, border);
        if (selected) g.fill(x + 2, y + h - 3, x + w - 2, y + h - 1, RadarGuiTheme.C_ACCENT);
        g.drawCenteredString(font, lab, x + w / 2, y + (h - 8) / 2, text);
    }

    /** {@code RadarGuiTheme.StyledButton}，selected 时底下一条亮线。 */
    public static void styled(GuiGraphics g, Font font, int x, int y, int w, int h, String lab,
                              boolean selected, boolean active) {
        int col = !active ? RadarGuiTheme.C_BTN_DISABLED : (selected ? RadarGuiTheme.C_BTN_SELECTED : RadarGuiTheme.C_BTN);
        int border = !active ? 0xFF3A3A44 : (selected ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_BORDER);
        RadarGuiTheme.drawRoundedRect(g, x, y, w, h, col, border);
        if (selected) {
            g.fill(x + 2, y + h - 3, x + w - 2, y + h - 1, RadarGuiTheme.C_ACCENT);
            g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x443CFF6A);
        }
        int text = !active ? 0xFF666666 : (selected ? 0xFFFFFFFF : RadarGuiTheme.C_TEXT);
        g.drawCenteredString(font, lab, x + w / 2, y + (h - 8) / 2, text);
    }

    /** {@code RadarGuiTheme.PrimaryButton}。 */
    public static void primary(GuiGraphics g, Font font, int x, int y, int w, int h, String lab) {
        RadarGuiTheme.drawRoundedRect(g, x, y, w, h, 0xFF0A2818, RadarGuiTheme.C_ACCENT);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x553CFF6A);
        g.drawCenteredString(font, lab, x + w / 2, y + (h - 8) / 2, RadarGuiTheme.C_ACCENT);
    }

    /** 原版 {@code Button}（弹射控制台用的就是它）：灰底立体边。 */
    public static void vanilla(GuiGraphics g, Font font, int x, int y, int w, int h, String lab, boolean pressed) {
        g.fill(x, y, x + w, y + h, 0xFF000000);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, pressed ? 0xFF8C8C8C : 0xFF6F6F6F);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, pressed ? 0xFFDCDCDC : 0xFFAAAAAA);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0xFF3F3F3F);
        g.drawCenteredString(font, lab, x + w / 2, y + (h - 8) / 2, pressed ? 0xFFFFFFA0 : 0xFFFFFFFF);
    }

    /** {@code EcsButton}：ECS-2 的键，accent 是选中色。 */
    public static void ecs(GuiGraphics g, Font font, int x, int y, int w, int h, String lab,
                           boolean selected, int accent) {
        int bg = selected ? EcsUi.alpha(accent, 0x46) : 0xFF07140D;
        int rim = selected ? accent : EcsUi.PHOS_DIM;
        int text = selected ? accent : EcsUi.TEXT;
        g.fill(x, y, x + w, y + h, bg);
        EcsUi.frame(g, x, y, w, h, rim);
        if (selected) g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, accent);
        String s = font.plainSubstrByWidth(lab, Math.max(1, w - 6));
        g.drawString(font, s, x + (w - font.width(s)) / 2, y + (h - 8) / 2, text, false);
    }

    /** ECS-2 准则页的小药丸。 */
    public static void pill(GuiGraphics g, Font font, int x, int y, int w, String lab, boolean sel, int color) {
        g.fill(x, y, x + w, y + 12, sel ? EcsUi.alpha(color, 0x50) : 0xFF07140D);
        EcsUi.frame(g, x, y, w, 12, sel ? color : EcsUi.PHOS_DIM);
        String s = font.plainSubstrByWidth(lab, Math.max(1, w - 4));
        g.drawString(font, s, x + (w - font.width(s)) / 2, y + 2, sel ? color : EcsUi.TEXT, false);
    }

    /** 机载 HUD 雷达框的按钮（{@code HudRadarScope.addBtn}）。返回下一个按钮的 x。 */
    public static int hud(GuiGraphics g, Font font, int x, int y, int w, String lab, boolean on) {
        g.fill(x, y, x + w, y + 14, on ? 0xAA3CFF6A : 0x44020810);
        int col = on ? 0xFF041208 : RadarWorkstationUi.MIL_PHOS;
        g.drawString(font, lab, x + Math.max(1, (w - font.width(lab)) / 2), y + 3, col, false);
        return x + w + 2;
    }

    /** 输入框（EditBox）：黑底灰边。 */
    public static void edit(GuiGraphics g, Font font, int x, int y, int w, int h, String value, boolean focused) {
        g.fill(x, y, x + w, y + h, focused ? 0xFFFFFFFF : 0xFFA0A0A0);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF000000);
        g.drawString(font, value, x + 4, y + (h - 8) / 2, 0xFFE0E0E0, false);
    }

    /** 1 像素描边。 */
    public static void stroke(GuiGraphics g, int x, int y, int w, int h, int c) {
        g.fill(x, y, x + w, y + 1, c);
        g.fill(x, y + h - 1, x + w, y + h, c);
        g.fill(x, y, x + 1, y + h, c);
        g.fill(x + w - 1, y, x + w, y + h, c);
    }

    /** 外描边字（光电吊舱画面上的白字）。 */
    public static void outlined(GuiGraphics g, Font font, String s, int x, int y, int c) {
        if (s == null || s.isEmpty()) return;
        int o = 0xB4000000;
        g.drawString(font, s, x - 1, y, o, false);
        g.drawString(font, s, x + 1, y, o, false);
        g.drawString(font, s, x, y - 1, o, false);
        g.drawString(font, s, x, y + 1, o, false);
        g.drawString(font, s, x, y, c, false);
    }

    /** cue 里 {@code key=名字} 对应的真实按键（教学覆盖层，不是真机界面的一部分）。 */
    public static KeyMapping mapping(String name) {
        if (name == null) return null;
        return switch (name) {
            case "hud_gear" -> com.yourname.radaraddon.client.KeyBindings.HUD_GEAR;
            case "hud_brake" -> com.yourname.radaraddon.client.KeyBindings.HUD_BRAKE;
            case "hud_park_brake" -> com.yourname.radaraddon.client.KeyBindings.HUD_PARK_BRAKE;
            case "hud_catapult" -> com.yourname.radaraddon.client.KeyBindings.HUD_CATAPULT;
            case "hud_tailhook" -> com.yourname.radaraddon.client.KeyBindings.HUD_TAILHOOK;
            case "hud_chute" -> com.yourname.radaraddon.client.KeyBindings.HUD_CHUTE;
            case "hud_head_aim" -> com.yourname.radaraddon.client.KeyBindings.HUD_HEAD_AIM;
            case "hud_cue_lock" -> com.yourname.radaraddon.client.KeyBindings.HUD_CUE_LOCK;
            case "hud_radar_mode" -> com.yourname.radaraddon.client.KeyBindings.HUD_RADAR_MODE;
            case "hud_radar_range" -> com.yourname.radaraddon.client.KeyBindings.HUD_RADAR_RANGE;
            case "hud_scan_width" -> com.yourname.radaraddon.client.KeyBindings.HUD_SCAN_WIDTH;
            case "hud_eo" -> com.yourname.radaraddon.client.KeyBindings.HUD_EO;
            case "hud_fire" -> com.yourname.radaraddon.client.KeyBindings.HUD_FIRE;
            case "tel_gunner" -> com.yourname.radaraddon.client.KeyBindings.TEL_GUNNER;
            case "eo_track" -> com.yourname.radaraddon.client.eo.EoKeys.TRACK;
            case "eo_laser" -> com.yourname.radaraddon.client.eo.EoKeys.LASER;
            case "eo_channel" -> com.yourname.radaraddon.client.eo.EoKeys.CHANNEL;
            case "eo_gps" -> com.yourname.radaraddon.client.eo.EoKeys.GPS;
            case "eo_panel" -> com.yourname.radaraddon.client.eo.EoKeys.PANEL;
            case "ecs_confirm" -> com.yourname.radaraddon.client.ecs2.Ecs2Keys.CONFIRM_ALL;
            default -> null;
        };
    }

    /** 右上角键帽：cue 写 {@code key=hud_gear}，显示玩家当前绑定的键，按下那几帧变亮。 */
    public static void keycap(GuiGraphics g, Font font, LessonPlayer p, int nativeW) {
        String name = p == null ? "" : p.val("key", "");
        if (name.isEmpty()) return;
        String lab = name.startsWith("txt:") ? name.substring(4) : key(mapping(name));
        int w = Math.max(18, font.width(lab) + 10);
        int x = nativeW - w - 8;
        int y = 22;
        boolean down = (p.tick / 10) % 3 == 0;
        g.fill(x, y + 2, x + w, y + 18, 0xFF101010);
        g.fill(x, y + (down ? 2 : 0), x + w, y + 16 + (down ? 2 : 0), down ? 0xFFE8A830 : 0xFFD8D8D8);
        stroke(g, x, y + (down ? 2 : 0), w, 16, 0xFF202020);
        g.drawCenteredString(font, lab, x + w / 2, y + 4 + (down ? 2 : 0), 0xFF101010);
    }

    public static boolean blink(LessonPlayer p, int period) {
        return p != null && (p.tick / Math.max(1, period)) % 2 == 0;
    }
}
