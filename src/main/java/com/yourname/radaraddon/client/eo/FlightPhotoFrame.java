package com.yourname.radaraddon.client.eo;

import com.mojang.math.Axis;
import com.yourname.radaraddon.client.KeyBindings;
import com.yourname.radaraddon.testflight.craft.client.CraftFlightHud;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Reuse the existing high-contrast typography and framing primitives for flight photography. */
public final class FlightPhotoFrame {
    private static final double ASPECT = 2.0;
    private static final int IVORY = 0xFFF0F7F3;
    private static final int AMBER = 0xFFFFBF70;
    private static final int MINT = 0xFF9AFFCF;
    private static final RackSeekerProjection marker = new RackSeekerProjection();
    private static int tenth = -1;
    private static String zoomText = "";
    private FlightPhotoFrame() {}

    private static int fade(int color, double amount) {
        return (color & 0xffffff) | (int) Math.round((color >>> 24) * amount) << 24;
    }

    private static String magnification(double zoom) {
        int value = (int) Math.round(zoom * 10);
        if (value != tenth) {
            tenth = value;
            zoomText = value / 10 + "." + value % 10 + "x";
        }
        return zoomText;
    }

    public static void cinematic(GuiGraphics g, Minecraft mc, double blend, double hold, double zoom,
                                 Vec3 point, String code, double snap) {
        int w = g.guiWidth(), h = g.guiHeight();
        if (w < 144 || h < 96 || blend < .01 && hold < .05) return;
        g.drawManaged(() -> {
            if (blend >= .01) matte(g, w, h, blend);
            if (blend > .2) {
                int ink = fade(IVORY, blend);
                reticle(g, w / 2, h / 2, ink);
                readouts(g, mc, w, h, zoom, code, blend);
                if (code != null) gate(g, mc, w, h, point, code, snap, blend);
            }
            if (hold >= .05) {
                double reveal = Math.min(1, (hold - .05) / .17);
                int half = (int) Math.round(Math.min(54, w / 6) * reveal * (2 - reveal));
                int y = Math.max(h / 2 + 27, Math.min(h - 32, h / 2 + Math.min(w / 8, h / 4)));
                g.fill(w / 2 - half - 1, y - 1, w / 2 + half + 1, y + 2, fade(0xC008131C, reveal));
                g.fill(w / 2 - half, y, w / 2 - half + (int) Math.round(2 * half * hold),
                        y + 1, fade(AMBER, reveal));
            }
        });
    }

    /** Bounded GUI gradients only. Screens already wider than the film aperture keep their full height. */
    private static void matte(GuiGraphics g, int w, int h, double blend) {
        int bar = (int) Math.round(Math.max(0, h - w / ASPECT) * .5 * blend);
        int clear = 0x0009131C;
        int edge = fade(0x2209131C, blend);
        int feather = Math.max(2, Math.min(h / 60, (h - 2 * bar) / 20));
        if (bar > 0) {
            int outer = fade(0xE709131C, blend);
            int inner = fade(0xC109131C, blend);
            g.fillGradient(0, 0, w, bar, outer, inner);
            g.fillGradient(0, bar, w, bar + feather, inner, edge);
            g.fillGradient(0, h - bar - feather, w, h - bar, edge, inner);
            g.fillGradient(0, h - bar, w, h, inner, outer);
            bar += feather;
        }
        int falloff = Math.max(1, Math.min((h - 2 * bar) / 6, h / 2 - bar - 25));
        g.fillGradient(0, bar, w, bar + falloff, edge, clear);
        g.fillGradient(0, h - bar - falloff, w, h - bar, clear, edge);
        // Rotate the two horizontal gradients into place. Keep the central field unshaded.
        g.pose().pushPose();
        g.pose().translate(w, 0, 0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(90));
        g.fillGradient(0, 0, h, w / 6, edge, clear);
        g.fillGradient(0, w - w / 6, h, w, clear, edge);
        g.pose().popPose();
    }

    private static void reticle(GuiGraphics g, int x, int y, int ink) {
        EoTgpHud.hLine(g, x - 11, x - 4, y, ink);
        EoTgpHud.hLine(g, x + 4, x + 11, y, ink);
        EoTgpHud.vLine(g, x, y - 9, y - 4, ink);
        EoTgpHud.vLine(g, x, y + 4, y + 9, ink);
        for (int i = 1; i <= 2; i++) {
            int len = 3 - i;
            EoTgpHud.hLine(g, x - len, x + len, y - 11 - 6 * i, ink);
            EoTgpHud.hLine(g, x - len, x + len, y + 11 + 6 * i, ink);
        }
    }

    private static String agl(Minecraft mc, Vec3 camera) {
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) return "--";
        int x = Mth.floor(camera.x), z = Mth.floor(camera.z);
        var chunk = mc.level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null || chunk.isEmpty()) return "--";
        int ground = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15) + 1;
        return ground <= mc.level.getMinBuildHeight() ? "--" : Math.max(0, Math.round(camera.y - ground)) + "m";
    }

    private static void readouts(GuiGraphics g, Minecraft mc, int w, int h, double zoom,
                                 String code, double blend) {
        Font font = mc.font;
        var camera = mc.gameRenderer.getMainCamera();
        int pad = Math.max(6, Math.min(14, w / 48));
        int ink = fade(IVORY, blend), warm = fade(AMBER, blend);
        int dot = code == null ? 0xA4DCE3E3 : confirmed(code) ? MINT : AMBER;
        g.fill(pad - 1, pad + 1, pad + 4, pad + 6, fade(EoTgpHud.SHADOW, blend));
        g.fill(pad, pad + 2, pad + 3, pad + 5, fade(dot, blend));
        EoTgpHud.text(g, font, "WING / R", pad + 8, pad, ink);

        String lens = magnification(zoom);
        String data = "EL " + Math.round(-camera.getXRot()) + "°   AGL " + agl(mc, camera.getPosition());
        int right = w - pad;
        int x = right - font.width(data);
        boolean stack = x - font.width(lens) < pad + 72;
        int y = stack ? pad + font.lineHeight + 2 : pad;
        EoTgpHud.text(g, font, lens, (stack ? right : x - 10) - font.width(lens), pad, warm);
        EoTgpHud.text(g, font, data, x, y, ink);

        int mark = (int) Math.round(4 * Math.log(zoom) / Math.log(2));
        int bottom = h - pad - font.lineHeight;
        for (int i = 0; i <= 8; i++) {
            int tick = pad + i * 5;
            EoTgpHud.vLine(g, tick, bottom + (i % 4 == 0 ? 1 : 4), bottom + 7,
                    i <= mark ? warm : fade(IVORY, .6 * blend));
        }
        String key = EoTgpHud.key(KeyBindings.HUD_EO);
        String hint = key + " 退出 · 长按 " + key + " 全屏视图";
        // Reserve the vanilla hotbar even at the largest GUI scale.
        int room = w / 2 - 94 - pad;
        int left = pad + 51;
        if (font.width(hint) + 51 > room) {
            left = pad;
            bottom -= font.lineHeight + 3;
            if (font.width(hint) > room) {
                // A narrow window has more room immediately above the hotbar than alongside it.
                bottom = Math.min(bottom, h - 24 - font.lineHeight);
                room = w - 2 * pad;
                if (font.width(hint) > room) hint = key + " 退出 · 长按全屏";
            }
        }
        if (font.width(hint) <= room)
            EoTgpHud.text(g, font, hint, left, bottom, fade(IVORY, .70 * blend));
    }

    private static boolean confirmed(String code) {
        return "PT".equals(code) || "AREA".equals(code);
    }

    private static String range(Minecraft mc, Vec3 point) {
        if (point == null) return "";
        double d = point.distanceTo(mc.gameRenderer.getMainCamera().getPosition());
        if (!Double.isFinite(d)) return "";
        if (d < 1000) return Math.round(d) + "m";
        long tenths = Math.round(d / 100);
        return tenths / 10 + "." + tenths % 10 + "km";
    }

    private static void gate(GuiGraphics g, Minecraft mc, int w, int h, Vec3 point, String code,
                             double snap, double blend) {
        Font font = mc.font;
        int color = fade(confirmed(code) ? IVORY : AMBER, blend);
        boolean candidate = "SRCH".equals(code);
        if (!CraftFlightHud.projectPoint(point, marker)) {
            if (!"SRCH".equals(code)) EoTgpHud.text(g, font, code, 10, 28, color);
            return;
        }
        int x = (int) Math.round(marker.screenX(w)), y = (int) Math.round(marker.screenY(h));
        int half = 14 + (candidate ? (int) Math.round(7 * (1 - Mth.clamp(snap, 0, 1))) : 0);
        EoTgpHud.brackets(g, x, y, half, 5, color);
        if ("SRCH".equals(code)) return;
        String label = code + "  " + range(mc, point);
        int width = font.width(label);
        int left = x + half + 5;
        if (left + width > w - 3) left = x - half - width - 5;
        EoTgpHud.text(g, font, label, Math.max(2, left), Mth.clamp(y - 4, 2, h - font.lineHeight - 2), color);
    }

    public static void background(GuiGraphics g, Minecraft mc, Vec3 point, String code) {
        if (code == null) return;
        int w = g.guiWidth(), h = g.guiHeight();
        String status = "TGP " + ("PT".equals(code) ? "TRK" : code)
                + (point == null ? "" : "  R " + range(mc, point));
        String keys = EoTgpHud.key(KeyBindings.HUD_EO)
                + ("SRCH".equals(code) ? " 重新搜索" : " 回看 · " + EoTgpHud.key(EoKeys.UNTRACK) + " 解除");
        String label = status + "   " + keys;
        int color = confirmed(code) ? MINT : AMBER;
        g.drawManaged(() -> {
            EoTgpHud.text(g, mc.font, mc.font.width(label) <= w - 16 ? label : status, 8, 8, color);
            if (CraftFlightHud.projectPoint(point, marker)) {
                g.pose().pushPose();
                g.pose().translate(Math.round(marker.screenX(w)), Math.round(marker.screenY(h)), 0);
                g.pose().mulPose(Axis.ZP.rotationDegrees(45));
                EoTgpHud.box(g, -4, -4, 4, 4, color);
                g.pose().popPose();
            }
        });
    }

    /** Legacy square view for the client-side style switch. */
    public static void draw(GuiGraphics g, Font font, int left, int top, int side,
                            double zoom, int ink, int accent) {
        int half = side / 2, right = left + side, bottom = top + side;
        int len = Math.max(9, side / 16);
        EoTgpHud.brackets(g, left + half, top + half, half, len, ink);
        g.fill(left, top, left + len + 1, top + 1, accent);
        g.fill(left, top, left + 1, top + len + 1, accent);

        String zoomText = magnification(zoom);
        int y = Math.max(1, top - 12);
        EoTgpHud.text(g, font, "WING   /   R", left, y, ink);
        EoTgpHud.text(g, font, zoomText, right - font.width(zoomText), y, accent);
        int mark = (int)Math.round(4 * Math.log(zoom) / Math.log(2));
        for (int i=0; i<=8; i++) {
            int x = left + i * 5;
            EoTgpHud.vLine(g, x, bottom + 4, bottom + (i % 4 == 0 ? 9 : 6), i <= mark ? accent : ink);
        }
        String back = EoTgpHud.key(KeyBindings.HUD_EO) + "  /  BACK";
        int labelWidth = font.width(back);
        if (side >= 55 + labelWidth && bottom + 14 < g.guiHeight())
            EoTgpHud.text(g, font, back, right - labelWidth, bottom + 4, ink);
    }
}
