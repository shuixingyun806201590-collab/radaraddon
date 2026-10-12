package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;

/**
 * MITL 弹药炸毁后的模拟雪花屏。顶层类，禁止做成跟飞控制器内部类。
 * 自有 mesh，不碰全局 Tesselator / {@code FAR_MESH}。
 */
@OnlyIn(Dist.CLIENT)
public final class MitlNoSignalOverlay {

    private static final ImmediateMeshGuard MESH = new ImmediateMeshGuard("mitl-snow", 262144);
    private static final RandomSource RNG = RandomSource.create();

    private MitlNoSignalOverlay() {}

    public static void paint(GuiGraphics g, int w, int h, float fade, float age, boolean backToPod) {
        if (g == null || w < 2 || h < 2) return;
        fade = Mth.clamp(fade, 0f, 1f);
        try {
            g.flush();
        } catch (Throwable ignored) {}

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        Matrix4f mat = g.pose().last().pose();
        boolean shaderPack = ShaderPipelineCompat.packInUse();
        com.mojang.blaze3d.vertex.VertexConsumer guiVc = null;
        BufferBuilder buf = null;
        if (shaderPack) {
            guiVc = GuiShaderSafeMesh.quads(g);
        } else {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            buf = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        }
        try {
            if (shaderPack) {
                quadGui(guiVc, mat, 0, 0, w, h, 0f, 0f, 0f, fade * 0.70f);
            } else {
                quad(buf, mat, 0, 0, w, h, 0f, 0f, 0f, fade * 0.70f);
            }

            int step = h > 640 ? 2 : 1;
            for (int y = 0; y < h; y += step) {
                float n = RNG.nextFloat();
                float v = 0.08f + n * 0.82f;
                float a = fade * (0.18f + n * 0.72f);
                if (shaderPack) {
                    quadGui(guiVc, mat, 0, y, w, Math.min(h, y + step),
                            v * 0.84f, v * 0.90f, v, a);
                } else {
                    quad(buf, mat, 0, y, w, Math.min(h, y + step),
                            v * 0.84f, v * 0.90f, v, a);
                }
            }

            int tearH = 4 + RNG.nextInt(12);
            int tearY = Math.floorMod((int) (age * 13f), Math.max(1, h));
            if (shaderPack) {
                quadGui(guiVc, mat, 0, tearY, w, Math.min(h, tearY + tearH),
                        0.92f, 0.95f, 1f, fade * (0.40f + RNG.nextFloat() * 0.50f));
                int ghost = Math.floorMod(tearY + h / 3, Math.max(1, h));
                quadGui(guiVc, mat, 0, ghost, w, Math.min(h, ghost + 2), 1f, 1f, 1f, fade * 0.32f);
            } else {
                quad(buf, mat, 0, tearY, w, Math.min(h, tearY + tearH),
                        0.92f, 0.95f, 1f, fade * (0.40f + RNG.nextFloat() * 0.50f));
                int ghost = Math.floorMod(tearY + h / 3, Math.max(1, h));
                quad(buf, mat, 0, ghost, w, Math.min(h, ghost + 2), 1f, 1f, 1f, fade * 0.32f);
            }

            int sparks = 36 + RNG.nextInt(40);
            for (int i = 0; i < sparks; i++) {
                int x = RNG.nextInt(w);
                int y = RNG.nextInt(h);
                int sw = 1 + RNG.nextInt(12);
                int sh = 1 + RNG.nextInt(3);
                float v = 0.55f + RNG.nextFloat() * 0.45f;
                if (shaderPack) {
                    quadGui(guiVc, mat, x, y, Math.min(w, x + sw), Math.min(h, y + sh),
                            v, v, v, fade * (0.45f + RNG.nextFloat() * 0.55f));
                } else {
                    quad(buf, mat, x, y, Math.min(w, x + sw), Math.min(h, y + sh),
                            v, v, v, fade * (0.45f + RNG.nextFloat() * 0.55f));
                }
            }

            int drops = 5 + RNG.nextInt(7);
            for (int i = 0; i < drops; i++) {
                int x = RNG.nextInt(w);
                int y = RNG.nextInt(h);
                int dw = 18 + RNG.nextInt(Math.max(28, w / 6));
                int dh = 2 + RNG.nextInt(9);
                float v = RNG.nextBoolean() ? 0.04f : 0.88f;
                if (shaderPack) {
                    quadGui(guiVc, mat, x, y, Math.min(w, x + dw), Math.min(h, y + dh),
                            v, v, v, fade * RNG.nextFloat() * 0.58f);
                } else {
                    quad(buf, mat, x, y, Math.min(w, x + dw), Math.min(h, y + dh),
                            v, v, v, fade * RNG.nextFloat() * 0.58f);
                }
            }
        } finally {
            if (shaderPack) {
                try {
                    g.flush();
                } catch (Throwable ignored) {}
                GuiShaderSafeMesh.restoreAfterGuiMesh();
            } else {
                MESH.drawIfBuilding();
            }
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        }

        if (fade < 0.22f) return;
        float textA = Mth.clamp((fade - 0.22f) / 0.40f, 0f, 1f);
        boolean showTitle = fade < 0.82f || ((int) age / 7) % 2 == 0;
        Minecraft mc = Minecraft.getInstance();
        int jx = RNG.nextInt(3) - 1;
        int jy = RNG.nextInt(3) - 1;
        if (showTitle) {
            String msg = "NO SIGNAL";
            int tw = mc.font.width(msg);
            int tx = w / 2 - tw / 2 + jx;
            int ty = h / 2 - 12 + jy;
            int ta = Math.max(1, (int) (textA * 255f));
            g.drawString(mc.font, msg, tx + 1, ty + 1, (ta << 24) | 0x2A0000, false);
            g.drawString(mc.font, msg, tx, ty, (ta << 24) | 0xFF3030, false);
            String sub = "VIDEO LOST";
            int sw = mc.font.width(sub);
            int sa = Math.max(1, (int) (textA * 170f));
            g.drawString(mc.font, sub, w / 2 - sw / 2 + jx, ty + 12, (sa << 24) | 0xC8C8C8, false);
        }
        String hint = backToPod ? "左键  返回吊舱" : "左键  退出";
        int hw = mc.font.width(hint);
        int ha = Math.max(1, (int) (textA * 150f));
        g.drawString(mc.font, hint, w / 2 - hw / 2, h - 18, (ha << 24) | 0x7EC8A0, false);
    }

    private static void quad(BufferBuilder buf, Matrix4f mat,
                             float x0, float y0, float x1, float y1,
                             float r, float g, float b, float a) {
        if (a <= 0.004f || x1 <= x0 || y1 <= y0) return;
        buf.vertex(mat, x0, y0, 0).color(r, g, b, a).endVertex();
        buf.vertex(mat, x1, y0, 0).color(r, g, b, a).endVertex();
        buf.vertex(mat, x1, y1, 0).color(r, g, b, a).endVertex();
        buf.vertex(mat, x0, y1, 0).color(r, g, b, a).endVertex();
    }

    private static void quadGui(com.mojang.blaze3d.vertex.VertexConsumer vc, Matrix4f mat,
            float x0, float y0, float x1, float y1,
            float r, float g, float b, float a) {
        if (vc == null || a <= 0.004f || x1 <= x0 || y1 <= y0) return;
        GuiShaderSafeMesh.quad(vc, mat, x0, y0, x1, y0, x1, y1, x0, y1, r, g, b, a);
    }
}
