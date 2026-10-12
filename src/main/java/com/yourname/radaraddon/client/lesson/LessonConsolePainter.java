package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 思索控制台：搜索走 {@link LessonSearchPainter}，火控走 {@link LessonFcrPainter}。必须顶层类。
 */
public final class LessonConsolePainter {

    public static final int NW = 560;
    public static final int NH = 340;

    private static float ox, oy, scale;
    private static int nativeW = NW;
    private static int nativeH = NH;

    private LessonConsolePainter() {}

    /** 开 GUI 前先解析火控/GPS 画家会用到的类，避免退档那一帧才 ClassNotFound。 */
    public static void warmup() {
        com.yourname.radaraddon.network.FcrSaContact.class.getName();
        com.yourname.radaraddon.client.display.FcrStrikeTrack.class.getName();
        com.yourname.radaraddon.client.display.SensorFeedCache.class.getName();
        com.yourname.radaraddon.client.screen.RadarEchoPainter.class.getName();
        com.yourname.radaraddon.client.screen.RadarWorkstationUi.class.getName();
        LessonFcrPainter.class.getName();
        LessonSearchPainter.class.getName();
        LessonGpsPainter.class.getName();
        LessonFuelerPainter.class.getName();
        LessonAntennaPainter.class.getName();
    }

    /** 假鼠标：真机 GUI 归一化坐标。 */
    public static float[] target(String cmd) {
        if (cmd == null) return new float[]{-1f, -1f};
        return switch (cmd) {
            case "power" -> new float[]{0.050f, 0.953f};
            case "ant" -> new float[]{0.761f, 0.953f};
            case "bind", "id_set" -> new float[]{0.668f, 0.286f};
            case "share", "shr" -> new float[]{0.845f, 0.368f};
            case "fcr_ant" -> new float[]{0.172f, 0.930f};
            case "remote", "ant_remote", "fcr_set" -> new float[]{0.612f, 0.086f};
            case "ftt", "guide" -> new float[]{0.259f, 0.462f};
            case "band_l", "band_s", "band_c" -> new float[]{0.560f, 0.082f};
            case "scan", "mode" -> new float[]{0.790f, 0.082f};
            case "range_2k" -> new float[]{0.690f, 0.132f};
            case "lock", "lock_air", "lock_foe", "lock_hostile", "track_row", "tracks" -> new float[]{0.720f, 0.360f};
            case "iff_set", "iff" -> new float[]{0.686f, 0.188f};
            case "handoff" -> new float[]{0.879f, 0.953f};
            case "arm" -> new float[]{0.55f, 0.22f};
            case "fire" -> new float[]{0.78f, 0.22f};
            case "load", "stores", "slot" -> new float[]{0.55f, 0.22f};
            case "queue", "engage" -> new float[]{0.90f, 0.22f};
            case "fueler", "fuel", "fuel_start", "fuel_full" -> new float[]{0.50f, 0.55f};
            case "gps", "designator" -> new float[]{0.28f, 0.42f};
            case "designate" -> new float[]{0.62f, 0.38f};
            case "send_fc" -> new float[]{0.90f, 0.88f};
            case "ppi", "search", "track", "combat", "overview", "dock" -> new float[]{0.259f, 0.462f};
            default -> new float[]{-1f, -1f};
        };
    }

    /** zoom, panX, panY, consoleFrac */
    public static float[] focus(String region) {
        if (region == null) region = "full";
        return switch (region) {
            case "power" -> new float[]{2.45f, 0.08f, 0.92f, 0.44f};
            case "ant" -> new float[]{2.20f, 0.80f, 0.52f, 0.50f};
            case "bind" -> new float[]{2.15f, 0.78f, 0.38f, 0.50f};
            case "band" -> new float[]{2.55f, 0.62f, 0.10f, 0.44f};
            case "mode" -> new float[]{2.50f, 0.82f, 0.10f, 0.44f};
            case "range" -> new float[]{2.40f, 0.72f, 0.16f, 0.44f};
            case "ppi" -> new float[]{1.85f, 0.26f, 0.46f, 0.48f};
            case "tracks" -> new float[]{2.25f, 0.78f, 0.42f, 0.44f};
            case "iff" -> new float[]{2.55f, 0.72f, 0.20f, 0.50f};
            case "handoff" -> new float[]{2.20f, 0.88f, 0.92f, 0.50f};
            case "share", "shr" -> new float[]{2.20f, 0.84f, 0.40f, 0.50f};
            case "wide", "stage" -> new float[]{1.00f, 0.50f, 0.50f, 0.50f};
            case "fcr_ant", "remote" -> new float[]{1.85f, 0.68f, 0.28f, 0.50f};
            case "arm" -> new float[]{1.85f, 0.58f, 0.28f, 0.50f};
            case "fire" -> new float[]{2.10f, 0.72f, 0.26f, 0.50f};
            case "stores", "slot", "weapons" -> new float[]{1.55f, 0.58f, 0.32f, 0.52f};
            case "queue", "engage" -> new float[]{2.05f, 0.90f, 0.28f, 0.48f};
            case "fueler" -> new float[]{1.00f, 0.50f, 0.52f, 0.42f};
            case "fuel" -> new float[]{1.35f, 0.50f, 0.48f, 0.44f};
            case "gps" -> new float[]{1.00f, 0.50f, 0.50f, 0.52f};
            case "designate" -> new float[]{1.55f, 0.30f, 0.42f, 0.52f};
            case "send_fc" -> new float[]{1.90f, 0.90f, 0.88f, 0.52f};
            default -> new float[]{1.00f, 0.50f, 0.50f, 0.72f};
        };
    }

    public static void paint(GuiGraphics g, Font font, LessonPlayer player, int x, int y, int w, int h) {
        if (player == null || w < 80 || h < 80) return;
        boolean fueler = LessonFuelerPainter.uses(player);
        boolean gps = LessonGpsPainter.uses(player);
        boolean fcr = !fueler && !gps && LessonFcrPainter.uses(player);
        if (fueler) {
            nativeW = LessonFuelerPainter.NW;
            nativeH = LessonFuelerPainter.NH;
        } else if (gps) {
            nativeW = LessonGpsPainter.NW;
            nativeH = LessonGpsPainter.NH;
        } else if (fcr) {
            nativeW = LessonFcrPainter.NW;
            nativeH = LessonFcrPainter.NH;
        } else {
            nativeW = NW;
            nativeH = NH;
        }
        float fit = Math.min(w / (float) nativeW, h / (float) nativeH);
        scale = Math.max(0.25f, fit * Math.max(0.85f, player.guiZoom));
        float drawW = nativeW * scale;
        float drawH = nativeH * scale;
        ox = x + w * 0.5f - player.guiPanX * drawW;
        oy = y + h * 0.5f - player.guiPanY * drawH;
        g.enableScissor(x, y, x + w, y + h);
        g.pose().pushPose();
        g.pose().translate(ox, oy, 0);
        g.pose().scale(scale, scale, 1f);
        if (fueler) LessonFuelerPainter.paintNative(g, font, player);
        else if (gps) LessonGpsPainter.paintNative(g, font, player);
        else if (fcr) LessonFcrPainter.paintNative(g, font, player);
        else LessonSearchPainter.paintNative(g, font, player);
        g.pose().popPose();
        g.disableScissor();
        RadarGuiTheme.drawCornerBrackets(g, x, y, w, h, RadarGuiTheme.C_ACCENT, 10);
        if (player.guiZoom > 1.15f) {
            g.drawString(font, "FOCUS", x + 6, y + 4, RadarGuiTheme.C_AMBER, false);
        }
    }

    public static int screenX(float nx) {
        return Math.round(ox + nx * nativeW * scale);
    }

    public static int screenY(float ny) {
        return Math.round(oy + ny * nativeH * scale);
    }
}
