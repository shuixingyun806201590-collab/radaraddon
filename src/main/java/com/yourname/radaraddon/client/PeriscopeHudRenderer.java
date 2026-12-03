package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * UBOAT 风格潜望镜：圆窗、灰阶光学、刻度、方位条、测距读数。
 */
@OnlyIn(Dist.CLIENT)
public class PeriscopeHudRenderer {

    private static final ImmediateMeshGuard MESH = new ImmediateMeshGuard("peri", 8192);
    private static final Minecraft mc = Minecraft.getInstance();
    private static final int SEG = 96;
    private static final int LINE = 0xE0121212;
    private static final int LINE_DIM = 0x90282828;
    private static final int TEXT = 0xFF101010;
    private static final int TEXT_LIGHT = 0xFFECECEC;

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        // Keep optics/transitions independent of canceled overlays and draw them once.
        if (PeriscopeClientController.isTransitioning()) {
            if (PeriscopeClientController.isEntering()) drawEnter(event.getGuiGraphics());
            else drawExit(event.getGuiGraphics());
            return;
        }
        if (!PeriscopeClientController.isActive) return;
        drawOptics(event.getGuiGraphics());
    }

    private static void drawOptics(GuiGraphics g) {
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        int cx = w / 2;
        int cy = h / 2;
        int R = Math.min(w, h) / 2 - 20;
        float zoom = PeriscopeClientController.getZoomDisplay();

        drawOutside(cx, cy, R, w, h);
        drawBezel(cx, cy, R);
        drawOpticsWash(cx, cy, R, zoom);
        drawSoftVignette(cx, cy, R, zoom);
        drawCompassTape(g, cx, cy, R);
        drawStadimeterReticle(g, cx, cy, R, zoom);
        drawZoomBadge(g, cx, cy, R);
        drawMastBar(g, cx, cy, R);
        drawRangeReadout(g, cx, cy, R);
        drawMarkPreview(g, cx, cy, R);
        drawHint(g, w, h);
    }

    private static void drawEnter(GuiGraphics g) {
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        float p = PeriscopeClientController.getTransitionProgress();
        int cx = w / 2, cy = h / 2;
        int full = Math.min(w, h) / 2 - 20;
        float zoom = PeriscopeClientController.getZoomDisplay();

        // 光圈打开：孔洞从 0 → full（外侧恒黑）
        float iris = easeOut(p);
        int r = Math.max(1, (int) (full * iris));
        drawOutside(cx, cy, r, w, h);
        drawBezel(cx, cy, r);

        if (p > 0.35f) {
            float fade = Mth.clamp((p - 0.35f) / 0.65f, 0f, 1f);
            drawOpticsWash(cx, cy, r, zoom);
            drawSoftVignette(cx, cy, r, zoom);
            if (fade > 0.35f) {
                drawCompassTape(g, cx, cy, full);
                drawStadimeterReticle(g, cx, cy, full, zoom);
                drawZoomBadge(g, cx, cy, full);
                drawMastBar(g, cx, cy, full);
                drawRangeReadout(g, cx, cy, full);
            }
        }
    }

    private static void drawExit(GuiGraphics g) {
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        float p = PeriscopeClientController.getTransitionProgress();
        int cx = w / 2, cy = h / 2;
        int full = Math.min(w, h) / 2 - 20;
        float zoom = PeriscopeClientController.getZoomDisplay();

        // 光圈关闭：孔洞 full → 0；关死后纯黑
        float iris = 1f - easeIn(p);
        int r = Math.max(0, (int) (full * iris));
        if (r > 2) {
            drawOutside(cx, cy, r, w, h);
            drawBezel(cx, cy, r);
            drawOpticsWash(cx, cy, r, zoom);
            // 孔内逐渐压暗
            float dark = Mth.clamp(p * 1.15f, 0f, 0.92f);
            drawCircleFill(cx, cy, r, 0f, 0f, 0f, dark);
        } else {
            g.fill(0, 0, w, h, 0xFF050506);
        }
    }

    private static float easeIn(float t) {
        t = Mth.clamp(t, 0f, 1f);
        return t * t * t;
    }

    private static void drawOutside(int cx, int cy, int R, int sw, int sh) {
        float outer = (float) Math.hypot(sw, sh);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i < SEG; i++) {
            double a0 = Math.toRadians(i * 360.0 / SEG);
            double a1 = Math.toRadians((i + 1) * 360.0 / SEG);
            b.vertex(cx + R * Math.cos(a0), cy + R * Math.sin(a0), 0).color(0.03f, 0.03f, 0.035f, 1f).endVertex();
            b.vertex(cx + R * Math.cos(a1), cy + R * Math.sin(a1), 0).color(0.03f, 0.03f, 0.035f, 1f).endVertex();
            b.vertex(cx + outer * Math.cos(a1), cy + outer * Math.sin(a1), 0).color(0.03f, 0.03f, 0.035f, 1f).endVertex();
            b.vertex(cx + outer * Math.cos(a0), cy + outer * Math.sin(a0), 0).color(0.03f, 0.03f, 0.035f, 1f).endVertex();
        }
        MESH.drawIfBuilding();
    }

    private static void drawBezel(int cx, int cy, int R) {
        if (R < 2) return;
        annulus(cx, cy, R, R + 14, 0.08f, 0.08f, 0.09f, 1f);
        annulus(cx, cy, R + 2, R + 5, 0.22f, 0.22f, 0.24f, 0.95f);
        annulus(cx, cy, Math.max(0, R - 2), R, 0.12f, 0.12f, 0.13f, 1f);
    }

    /** 圆窗轻度灰阶洗色 */
    private static void drawOpticsWash(int cx, int cy, int R, float zoom) {
        if (R < 2) return;
        float hi = Mth.clamp((zoom - 1f) / 4f, 0f, 1f);
        float cr = 0.55f, cg = 0.58f, cb = 0.60f, ca = 0.14f + hi * 0.10f;
        float er = 0.40f, eg = 0.43f, eb = 0.46f, ea = 0.22f + hi * 0.14f;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = MESH.begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);
        b.vertex(cx, cy, 0).color(cr, cg, cb, ca).endVertex();
        for (int i = 0; i <= SEG; i++) {
            double a = Math.toRadians(i * 360.0 / SEG);
            b.vertex(cx + R * Math.cos(a), cy + R * Math.sin(a), 0)
                    .color(er, eg, eb, ea).endVertex();
        }
        MESH.drawIfBuilding();
    }

    private static void drawCircleFill(int cx, int cy, int R, float r, float g, float b, float a) {
        if (R < 1 || a <= 0.001f) return;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buf = MESH.begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);
        buf.vertex(cx, cy, 0).color(r, g, b, a).endVertex();
        for (int i = 0; i <= SEG; i++) {
            double ang = Math.toRadians(i * 360.0 / SEG);
            buf.vertex(cx + R * Math.cos(ang), cy + R * Math.sin(ang), 0).color(r, g, b, a).endVertex();
        }
        MESH.drawIfBuilding();
    }

    private static void drawSoftVignette(int cx, int cy, int R, float zoom) {
        if (R < 8) return;
        float hi = Mth.clamp((zoom - 1f) / 4f, 0f, 1f);
        float edgeAlpha = 0.58f + hi * 0.28f;
        float innerFrac = 0.70f - hi * 0.08f;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = MESH.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        float inner = R * innerFrac;
        for (int i = 0; i <= SEG; i++) {
            double a = Math.toRadians(i * 360.0 / SEG);
            float c = (float) Math.cos(a), s = (float) Math.sin(a);
            b.vertex(cx + inner * c, cy + inner * s, 0).color(0f, 0f, 0f, 0f).endVertex();
            b.vertex(cx + R * c, cy + R * s, 0).color(0f, 0f, 0f, edgeAlpha).endVertex();
        }
        MESH.drawIfBuilding();
    }

    private static void drawCompassTape(GuiGraphics g, int cx, int cy, int R) {
        float yaw = PeriscopeClientController.getLookYaw();
        float bearing = yaw % 360f;
        if (bearing < 0) bearing += 360f;

        int tapeY = cy - R + 10;
        int tapeH = 14;
        int halfW = (int) (R * 0.72f);

        g.fill(cx - halfW, tapeY, cx + halfW, tapeY + tapeH, 0x990A0A0C);
        g.fill(cx - halfW, tapeY + tapeH - 1, cx + halfW, tapeY + tapeH, 0xCC202020);
        g.fill(cx - 1, tapeY + tapeH, cx + 2, tapeY + tapeH + 4, LINE);

        float pxPerDeg = halfW * 2f / 100f;
        int minDeg = (int) Math.floor(bearing - 50);
        int maxDeg = (int) Math.ceil(bearing + 50);
        for (int d = minDeg; d <= maxDeg; d++) {
            int deg = ((d % 360) + 360) % 360;
            float offset = (d - bearing) * pxPerDeg;
            int x = cx + Math.round(offset);
            if (x < cx - halfW + 2 || x > cx + halfW - 2) continue;
            boolean major = deg % 10 == 0;
            int tickH = major ? 6 : 3;
            g.fill(x, tapeY + tapeH - tickH - 1, x + 1, tapeY + tapeH - 1, major ? LINE : LINE_DIM);
            if (major && Math.abs(offset) < halfW - 14) {
                String s = String.format("%03d", deg);
                g.drawString(mc.font, s, x - mc.font.width(s) / 2, tapeY + 1, TEXT_LIGHT, false);
            }
        }
    }

    /** 测距十字：刻度随变焦放大 */
    private static void drawStadimeterReticle(GuiGraphics g, int cx, int cy, int R, float zoom) {
        float scale = PeriscopeClientController.getReticleScale();
        int arm = (int) (Math.min(R - 30, 120) * Mth.clamp(scale, 1f, 2.2f));
        int gap = Math.max(8, (int) (10 * Mth.clamp(scale * 0.5f, 0.85f, 1.4f)));
        int unit = Math.max(14, arm / 5);

        hLine(g, cx - arm, cx - gap, cy, LINE);
        hLine(g, cx + gap, cx + arm, cy, LINE);
        vLine(g, cx, cy - arm, cy - gap, LINE);
        vLine(g, cx, cy + gap, cy + arm, LINE);

        for (int i = 1; i * unit < arm - 2; i++) {
            int d = i * unit;
            boolean major = (i % 2 == 0);
            int tick = major ? (int) (8 * Mth.clamp(scale * 0.6f, 0.9f, 1.5f)) : (int) (4 * Mth.clamp(scale * 0.6f, 0.85f, 1.3f));
            int value = i * 10;

            vLine(g, cx - d, cy - tick, cy + tick, major ? LINE : LINE_DIM);
            vLine(g, cx + d, cy - tick, cy + tick, major ? LINE : LINE_DIM);
            hLine(g, cx - tick, cx + tick, cy - d, major ? LINE : LINE_DIM);
            hLine(g, cx - tick, cx + tick, cy + d, major ? LINE : LINE_DIM);

            if (major) {
                String lab = Integer.toString(value);
                int tw = mc.font.width(lab);
                g.drawString(mc.font, lab, cx + d - tw / 2, cy + 10, TEXT, false);
                g.drawString(mc.font, lab, cx + 9, cy + d - 4, TEXT, false);
            }
        }

        hLine(g, cx - 3, cx + 4, cy, LINE);
        vLine(g, cx, cy - 3, cy + 4, LINE);
    }

    private static void drawZoomBadge(GuiGraphics g, int cx, int cy, int R) {
        String s = String.format("X%.1f", PeriscopeClientController.getZoomDisplay());
        int x = cx - R + 14;
        int y = cy - 18;
        int tw = mc.font.width(s);
        g.fill(x - 3, y - 2, x + tw + 3, y + 10, 0x99080808);
        g.drawString(mc.font, s, x, y, TEXT_LIGHT, false);
    }

    private static void drawMastBar(GuiGraphics g, int cx, int cy, int R) {
        int barX = cx - R + 10;
        int barTop = cy - R / 2;
        int barH = R;
        int barW = 5;
        float frac = PeriscopeClientController.getMastFraction();
        g.fill(barX, barTop, barX + barW, barTop + barH, 0x99080808);
        g.fill(barX, barTop, barX + barW, barTop + 1, 0xA0606060);
        g.fill(barX, barTop + barH - 1, barX + barW, barTop + barH, 0xA0606060);
        int fillH = Math.max(1, (int) (barH * frac));
        int fillY = barTop + barH - fillH;
        int fillCol = frac > 0.98f ? 0xE0C8A040 : (frac < 0.02f ? 0xE0406060 : 0xE080A0B0);
        g.fill(barX + 1, fillY, barX + barW - 1, barTop + barH - 1, fillCol);
        // 刻度
        for (int i = 0; i <= 4; i++) {
            int ty = barTop + barH - (barH * i / 4);
            g.fill(barX + barW, ty, barX + barW + 3, ty + 1, LINE_DIM);
        }
        String lab = String.format("%.0f", PeriscopeClientController.getMastHeight());
        g.drawString(mc.font, lab, barX - 1, barTop - 10, TEXT_LIGHT, false);
    }

    /** 底部测距读数：激光 RNG + 标尺 EST */
    private static void drawRangeReadout(GuiGraphics g, int cx, int cy, int R) {
        String rng = "RNG  " + PeriscopeClientController.getRangeLabel();
        String est = "EST  " + PeriscopeClientController.getStadiaLabel();
        float brg = PeriscopeClientController.getLookYaw() % 360f;
        if (brg < 0) brg += 360f;
        String line = String.format("%s    %s    BRG %03.0f", rng, est, brg);
        int tw = mc.font.width(line);
        int y = cy + R - 34;
        g.fill(cx - tw / 2 - 6, y - 2, cx + tw / 2 + 6, y + 11, 0xB008080A);
        g.fill(cx - tw / 2 - 6, y - 2, cx + tw / 2 + 6, y - 1, 0xA0404040);
        g.drawString(mc.font, line, cx - tw / 2, y, TEXT_LIGHT, false);
    }

    private static void drawMarkPreview(GuiGraphics g, int cx, int cy, int R) {
        String mark = PeriscopeClientController.getMarkPreviewLabel();
        int tw = mc.font.width(mark);
        int y = cy + R - 20;
        g.fill(cx - tw / 2 - 6, y - 2, cx + tw / 2 + 6, y + 11, 0xA0101208);
        int col = PeriscopeClientController.getRangeMeters() > 0 ? 0xFFE8D080 : 0x88888888;
        g.drawString(mc.font, mark, cx - tw / 2, y, col, false);
    }

    private static void drawHint(GuiGraphics g, int w, int h) {
        String hint = "右键退出 · 滚轮变焦 · W/S升降 · [ ]标尺 · R标定→指示器/声呐";
        int hw = mc.font.width(hint);
        g.drawString(mc.font, hint, w / 2 - hw / 2, h - 14, 0x66888888, false);
    }

    private static void hLine(GuiGraphics g, int x0, int x1, int y, int color) {
        if (x1 < x0) { int t = x0; x0 = x1; x1 = t; }
        g.fill(x0, y, x1, y + 1, color);
    }

    private static void vLine(GuiGraphics g, int x, int y0, int y1, int color) {
        if (y1 < y0) { int t = y0; y0 = y1; y1 = t; }
        g.fill(x, y0, x + 1, y1, color);
    }

    private static void annulus(int cx, int cy, float in, float out, float r, float g, float b, float a) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buf = MESH.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= SEG; i++) {
            double ang = Math.toRadians(i * 360.0 / SEG);
            float c = (float) Math.cos(ang), s = (float) Math.sin(ang);
            buf.vertex(cx + in * c, cy + in * s, 0).color(r, g, b, a).endVertex();
            buf.vertex(cx + out * c, cy + out * s, 0).color(r * 0.9f, g * 0.9f, b * 0.9f, a).endVertex();
        }
        MESH.drawIfBuilding();
    }

    private static float easeOut(float t) {
        float u = 1f - t;
        return 1f - u * u * u;
    }
}
