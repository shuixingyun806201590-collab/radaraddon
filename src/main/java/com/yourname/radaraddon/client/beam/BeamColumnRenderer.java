package com.yourname.radaraddon.client.beam;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * 世界空间方截面发光光柱（LANCE-1）。自有 buffer（{@link ImmediateMeshGuard}，不碰全局 Tesselator），
 * POSITION_COLOR + 加色混合；白芯 + 阶段色边 + 光晕 + 两圈阶梯像素光晕（美术演示光束材质）；调用方负责 RenderSystem 状态与相机平移（见 {@link #beginAdditive}）。
 * 远处可见：外层光晕半宽至少为“到相机距离 × minAngular”，再远也有几像素粗。
 * <p>
 * 设计为可复用顶层类：小型光束近防塔（feat/beam-pd）合入后两边统一用这一份。
 */
public final class BeamColumnRenderer {
    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("beam_column", 196608);

    /** 像素光晕阶梯：光晕半宽的倍数与透明度（美术 render_lance.py 的 4 px 方框模糊近似）。 */
    public static final double[] PIXEL_HALO_STEPS = {1.35, 1.75};
    public static final float[] PIXEL_HALO_ALPHA = {0.10f, 0.05f};

    private BeamColumnRenderer() {}

    public static BufferBuilder begin() {
        return MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
    }

    public static void draw() {
        MESH.drawIfBuilding();
    }

    public static void discard() {
        MESH.discardQuiet();
    }

    /** 统一的加色混合渲染状态；与 {@link #endAdditive} 成对。 */
    public static void beginAdditive() {
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.blendFunc(
                com.mojang.blaze3d.platform.GlStateManager.SourceFactor.SRC_ALPHA,
                com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE);
        com.mojang.blaze3d.systems.RenderSystem.disableCull();
        com.mojang.blaze3d.systems.RenderSystem.depthMask(false);
        com.mojang.blaze3d.systems.RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);
    }

    public static void endAdditive() {
        com.mojang.blaze3d.systems.RenderSystem.depthMask(true);
        com.mojang.blaze3d.systems.RenderSystem.enableCull();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }

    /**
     * 画一段方截面棱柱（四个侧面 + 两端盖）。坐标为“相机相对”（调用方已减去相机位置）。
     * @param up 截面朝向参考，需与 a→b 垂直的单位向量
     */
    public static void prism(BufferBuilder buf, PoseStack pose, Vec3 a, Vec3 b, Vec3 up, double half,
                             float r, float g, float bl, float alpha) {
        Vec3 d = b.subtract(a);
        double len = d.length();
        if (len < 1.0e-4 || !(half > 0)) return;
        Vec3 dir = d.scale(1.0 / len);
        Vec3 u = up.scale(half);
        Vec3 v = dir.cross(up).normalize().scale(half);
        Vec3[] ring = {u.add(v), u.subtract(v), u.scale(-1).subtract(v), u.scale(-1).add(v)};
        Matrix4f m = pose.last().pose();
        for (int i = 0; i < 4; i++) {
            Vec3 c0 = ring[i];
            Vec3 c1 = ring[(i + 1) & 3];
            vtx(buf, m, a.add(c0), r, g, bl, alpha);
            vtx(buf, m, a.add(c1), r, g, bl, alpha);
            vtx(buf, m, b.add(c1), r, g, bl, alpha);
            vtx(buf, m, b.add(c0), r, g, bl, alpha);
        }
        for (Vec3 e : new Vec3[]{a, b}) {
            vtx(buf, m, e.add(ring[0]), r, g, bl, alpha);
            vtx(buf, m, e.add(ring[1]), r, g, bl, alpha);
            vtx(buf, m, e.add(ring[2]), r, g, bl, alpha);
            vtx(buf, m, e.add(ring[3]), r, g, bl, alpha);
        }
    }

    /**
     * 相机相对坐标下的分段光柱：每段按到相机距离放宽光晕，保证远处可见；段数受限。
     * @param minAngular 光晕最小“角半宽”（弧度近似），如 0.0025 ≈ 1080p 下约 2–3 像素
     */
    public static void column(BufferBuilder buf, PoseStack pose, Vec3 a, Vec3 b, Vec3 up,
                              double coreHalf, double shellHalf, double glowHalf, double minAngular,
                              int coreRgb, int shellRgb, float intensity) {
        Vec3 d = b.subtract(a);
        double len = d.length();
        if (len < 1.0e-3) return;
        int segs = (int) Math.max(1, Math.min(48, Math.ceil(len / 24.0)));
        for (int i = 0; i < segs; i++) {
            Vec3 s0 = a.add(d.scale(i / (double) segs));
            Vec3 s1 = a.add(d.scale((i + 1) / (double) segs));
            Vec3 mid = s0.add(s1).scale(0.5);
            double dist = mid.length();
            double glow = Math.max(glowHalf, dist * minAngular);
            double shell = Math.max(shellHalf, dist * minAngular * 0.5);
            float far = (float) Math.min(1.0, glowHalf / glow); // 远处光晕变宽时降透明度，总亮度不过曝
            prism(buf, pose, s0, s1, up, glow, red(shellRgb), green(shellRgb), blue(shellRgb), 0.22f * intensity * Math.max(0.35f, far));
            // 美术“像素光晕”（4 px 网格方框模糊）：外面再两圈阶梯式方框，透明度逐级减半，不做平滑渐变。
            for (int k = 0; k < PIXEL_HALO_STEPS.length; k++) {
                prism(buf, pose, s0, s1, up, glow * PIXEL_HALO_STEPS[k], red(shellRgb), green(shellRgb), blue(shellRgb),
                        PIXEL_HALO_ALPHA[k] * intensity * Math.max(0.35f, far));
            }
            prism(buf, pose, s0, s1, up, shell, red(shellRgb), green(shellRgb), blue(shellRgb), 0.55f * intensity);
            prism(buf, pose, s0, s1, up, coreHalf, red(coreRgb), green(coreRgb), blue(coreRgb), 0.95f * intensity);
        }
    }

    private static void vtx(BufferBuilder buf, Matrix4f m, Vec3 p, float r, float g, float b, float a) {
        buf.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(r, g, b, a).endVertex();
    }

    public static float red(int rgb) { return ((rgb >> 16) & 0xFF) / 255f; }
    public static float green(int rgb) { return ((rgb >> 8) & 0xFF) / 255f; }
    public static float blue(int rgb) { return (rgb & 0xFF) / 255f; }
}
