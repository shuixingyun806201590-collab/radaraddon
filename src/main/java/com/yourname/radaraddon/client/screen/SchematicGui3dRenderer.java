package com.yourname.radaraddon.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import com.yourname.radaraddon.arena.AiSchematicMesh;
import com.yourname.radaraddon.blueprint.BlueprintShipClassify;
import com.yourname.radaraddon.client.CopycatPreviewModelData;
import com.yourname.radaraddon.client.CreatePreviewModelData;
import com.yourname.radaraddon.client.armortest.ArmorTestController;
import com.yourname.radaraddon.client.armortest.ArmorTestEngine;
import com.yourname.radaraddon.client.armortest.ArmorTestResult;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Matrix4f;

import java.util.Arrays;
import java.util.Map;

/**
 * GUI 内 3D 方块预览。
 * <p>
 * 完整绘制；可选弱点透视：船体压暗，危重/配重画荧光红方块并关闭深度测试。
 */
public final class SchematicGui3dRenderer {

    private static final ImmediateMeshGuard MESH = new ImmediateMeshGuard("schem3d", 131072);
    private static AiSchematicMesh cacheMesh;
    private static ModelData[] cacheModelData;

    private SchematicGui3dRenderer() {}

    public static void invalidateCache() {
        cacheMesh = null;
        cacheModelData = null;
    }

    public static void render(GuiGraphics g, AiSchematicMesh mesh,
                              int px, int py, int pw, int ph,
                              float yawDeg, float pitchDeg, float zoom) {
        render(g, mesh, px, py, pw, ph, yawDeg, pitchDeg, zoom, false, null);
    }

    public static void render(GuiGraphics g, AiSchematicMesh mesh,
                              int px, int py, int pw, int ph,
                              float yawDeg, float pitchDeg, float zoom,
                              boolean weaknessXray) {
        render(g, mesh, px, py, pw, ph, yawDeg, pitchDeg, zoom, weaknessXray, null);
    }

    /**
     * @param weaknessXray 船体半透明压暗 + 弱点红色方块穿模可见
     * @param armor        装甲测试叠加（弹道路径 / 穿层高亮 / 后效）
     */
    public static void render(GuiGraphics g, AiSchematicMesh mesh,
                              int px, int py, int pw, int ph,
                              float yawDeg, float pitchDeg, float zoom,
                              boolean weaknessXray, ArmorTestController armor) {
        if (mesh == null || mesh.isEmpty()) return;

        com.yourname.radaraddon.client.ShaderPipelineCompat.pushPipeline();
        try {
        ensureModelData(mesh);

        Minecraft mc = Minecraft.getInstance();
        BlockRenderDispatcher dispatcher = mc.getBlockRenderer();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        float span = Math.max(mesh.sizeX, Math.max(mesh.sizeY, mesh.sizeZ));
        float scale = Math.min(pw, ph) / Math.max(8f, span * 1.15f) * Math.max(0.35f, zoom);

        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(px + pw * 0.5f, py + ph * 0.55f, 200);
        pose.scale(scale, -scale, scale);
        pose.mulPose(Axis.XP.rotationDegrees(pitchDeg));
        pose.mulPose(Axis.YP.rotationDegrees(yawDeg));
        pose.translate(-mesh.cx, -mesh.cy, -mesh.cz);

        RenderSystem.enableDepthTest();
        int light = 0xF000F0;
        int n = mesh.count();
        boolean showBroken = armor != null && armor.enabled && armor.showBroken()
                && armor.result != null && armor.result.broken != null;

        // Pass 1: 船体（透视时压暗；标记格留给高亮盒；已毁格跳过）
        float hr = weaknessXray ? 0.42f : 1f;
        float hg = weaknessXray ? 0.44f : 1f;
        float hb = weaknessXray ? 0.50f : 1f;
        for (int i = 0; i < n; i++) {
            int pid = mesh.pid[i] & 0xFFFF;
            if (pid >= mesh.palette.length) continue;
            if (showBroken && armor.result.isBrokenCell(i)) continue;
            if (weaknessXray && isXrayCell(mesh, i, pid)) continue;
            drawCell(dispatcher, buffers, pose, mesh, i, pid, light, hr, hg, hb);
        }
        buffers.endBatch();

        // Pass 2: 透视高亮
        if (weaknessXray) {
            drawXrayBoxes(pose, mesh);
        }

        // Pass 3: 装甲测试叠加（弹道 / 炮弹 / 破坏）
        if (armor != null && armor.enabled && armor.result != null) {
            RenderSystem.enableDepthTest();
            drawArmorOverlay(pose, mesh, armor, dispatcher, buffers, light);
            buffers.endBatch();
        }

        RenderSystem.disableDepthTest();
        pose.popPose();
        } finally {
            com.yourname.radaraddon.client.ShaderPipelineCompat.popPipeline();
        }
    }

    /** GUI-only assembly preview. Consecutive spans share one palette and one batch.
     * A null transform hides an unloaded or filtered span. Never renders a live block entity.
     */
    public static void renderAssembly(GuiGraphics g, AiSchematicMesh mesh, int[] ends,
                                      Matrix4f[] frame, org.joml.Matrix4fc camera) {
        if (mesh == null || mesh.isEmpty() || frame.length != ends.length) return;
        PoseStack pose = g.pose();
        com.yourname.radaraddon.client.ShaderPipelineCompat.pushPipeline();
        pose.pushPose();
        try {
            ensureModelData(mesh);
            var mc = Minecraft.getInstance();
            var dispatcher = mc.getBlockRenderer();
            var buffers = mc.renderBuffers().bufferSource();
            pose.last().pose().mul(camera);
            pose.last().normal().mul(new org.joml.Matrix3f(camera).normal());
            RenderSystem.enableDepthTest();
            int start = 0;
            for (int part = 0; part < ends.length; part++) {
                int stop = ends[part];
                Matrix4f transform = frame[part];
                if (transform != null && stop > start) {
                    pose.pushPose();
                    try {
                        pose.last().pose().mul(transform);
                        pose.last().normal().mul(new org.joml.Matrix3f(transform).normal());
                        for (int i = start; i < stop; i++) {
                            int pid = mesh.pid[i] & 0xffff;
                            if (pid < mesh.palette.length)
                                drawCell(dispatcher,buffers,pose,mesh,i,pid,0xf000f0,1f,1f,1f);
                        }
                    } finally { pose.popPose(); }
                }
                start = stop;
            }
            buffers.endBatch();
        } finally {
            RenderSystem.disableDepthTest();
            pose.popPose();
            com.yourname.radaraddon.client.ShaderPipelineCompat.popPipeline();
        }
    }

    private static void drawArmorOverlay(PoseStack pose, AiSchematicMesh mesh, ArmorTestController armor,
                                         BlockRenderDispatcher dispatcher,
                                         MultiBufferSource.BufferSource buffers, int light) {
        if (com.yourname.radaraddon.client.ShaderPipelineCompat.packInUse()) return;
        ArmorTestResult r = armor.result;
        if (r == null) return;

        if (r.layers != null && !r.layers.isEmpty()) {
            int shown = Math.max(1, armor.highlightedLayerCount());
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            BufferBuilder buf;
            buf = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            Matrix4f mat = pose.last().pose();
            for (int i = 0; i < shown && i < r.layers.size(); i++) {
                ArmorTestResult.Layer L = r.layers.get(i);
                // 已毁格用破坏渲染，不叠半透明
                if (armor.showBroken() && r.isBrokenCell(L.cellIndex())) continue;
                float[] rgba = layerRgba(L.outcome());
                addBox(buf, mat, L.x(), L.y(), L.z(), L.x() + 1f, L.y() + 1f, L.z() + 1f,
                        rgba[0], rgba[1], rgba[2], rgba[3] * 0.55f);
            }
            MESH.drawIfBuilding();
        }

        // 破坏：船体已掏空；再叠绿色毁伤透视（穿壳体可见）
        if (armor.showBroken() && r.broken != null && !r.broken.isEmpty()) {
            drawBrokenCells(pose, r);
        }

        // 弹道 + 炮弹模型
        drawShotTrail(pose, r, armor.shellProgress(), r.layers != null && !r.layers.isEmpty(),
                dispatcher, buffers, light);

        // 后效爆炸球
        if (r.behindArmorExplosive > 0.05f && armor.shellProgress() > 0.55f
                && r.layers != null && !r.layers.isEmpty()) {
            int shown = Math.max(1, Math.min(armor.highlightedLayerCount(), r.layers.size()));
            ArmorTestResult.Layer last = r.layers.get(shown - 1);
            float boom = r.behindArmorExplosive;
            float rad = 0.6f + boom * 0.35f;
            float pulse = 0.55f + 0.35f * (float) Math.sin(armor.shellProgress() * 18.0);
            float cx = last.x() + 0.5f + (float) r.direction.x * 1.2f;
            float cy = last.y() + 0.5f + (float) r.direction.y * 1.2f;
            float cz = last.z() + 0.5f + (float) r.direction.z * 1.2f;
            RenderSystem.disableDepthTest();
            drawBoomSphere(pose, cx, cy, cz, rad * pulse, 1f, 0.45f, 0.12f, 0.45f);
            RenderSystem.enableDepthTest();
        }
    }

    private static void drawBrokenCells(PoseStack pose, ArmorTestResult r) {
        // 关深度：穿透进船后也能看见内部被毁格（绿色毁伤透视）
        RenderSystem.disableDepthTest();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        BufferBuilder buf;
        buf = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        Matrix4f mat = pose.last().pose();
        for (ArmorTestResult.BrokenCell b : r.broken) {
            float inset = b.fromExplosion() ? 0.06f : 0.02f;
            float x0 = b.x() + inset, y0 = b.y() + inset, z0 = b.z() + inset;
            float x1 = b.x() + 1f - inset, y1 = b.y() + 1f - inset, z1 = b.z() + 1f - inset;
            if (b.fromExplosion()) {
                // 后效：偏青绿，略亮
                addBox(buf, mat, x0, y0, z0, x1, y1, z1, 0.25f, 1f, 0.45f, 0.55f);
            } else {
                // 穿甲洞：标准毁伤绿
                addBox(buf, mat, x0, y0, z0, x1, y1, z1, 0.15f, 0.95f, 0.30f, 0.50f);
            }
        }
        MESH.drawIfBuilding();
        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
    }

    private static float[] layerRgba(ArmorTestResult.Outcome o) {
        return switch (o) {
            case PENETRATE -> new float[]{0.2f, 0.9f, 0.35f, 0.45f};
            case STOP -> new float[]{0.95f, 0.25f, 0.2f, 0.55f};
            case BOUNCE -> new float[]{0.95f, 0.75f, 0.25f, 0.5f};
            case SHATTER -> new float[]{1f, 0.4f, 0.55f, 0.5f};
            default -> new float[]{0.6f, 0.6f, 0.7f, 0.35f};
        };
    }

    private static void drawShotTrail(PoseStack pose, ArmorTestResult r, float progress, boolean hasLayers,
                                      BlockRenderDispatcher dispatcher,
                                      MultiBufferSource.BufferSource buffers, int light) {
        Vec3 o = r.origin;
        Vec3 d = r.direction.normalize();

        // 入弹终点：跳弹用撞击点，否则用末层格心
        Vec3 impact;
        if (r.hasBounceTrail()) {
            impact = r.bouncePoint;
        } else if (hasLayers && r.layers != null && !r.layers.isEmpty()) {
            ArmorTestResult.Layer last = r.layers.get(r.layers.size() - 1);
            impact = new Vec3(last.x() + 0.5, last.y() + 0.5, last.z() + 0.5);
        } else {
            impact = o.add(d.scale(40));
        }
        double inboundDist = Math.max(0.5, impact.subtract(o).length());

        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        BufferBuilder buf;
        Matrix4f mat = pose.last().pose();

        Vec3 tip;
        Vec3 tipDir = d;

        if (r.hasBounceTrail()) {
            // 前半段飞到撞击点，后半段沿反射飞出
            float split = 0.48f;
            Vec3 bounceDir = r.bounceDirection.normalize();
            double outboundDist = r.bounceFlyDist;
            buf = MESH.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
            if (progress <= split) {
                double t = progress / split;
                tip = o.add(d.scale(inboundDist * Math.max(0.02, t)));
                tipDir = d;
                buf.vertex(mat, (float) o.x, (float) o.y, (float) o.z).color(1f, 0.85f, 0.3f, 0.75f).endVertex();
                buf.vertex(mat, (float) tip.x, (float) tip.y, (float) tip.z).color(1f, 0.55f, 0.2f, 0.75f).endVertex();
            } else {
                double t = (progress - split) / (1f - split);
                tip = impact.add(bounceDir.scale(outboundDist * Math.max(0.0, t)));
                tipDir = bounceDir;
                // 入弹全程 + 跳弹段
                buf.vertex(mat, (float) o.x, (float) o.y, (float) o.z).color(1f, 0.85f, 0.3f, 0.55f).endVertex();
                buf.vertex(mat, (float) impact.x, (float) impact.y, (float) impact.z).color(1f, 0.55f, 0.2f, 0.55f).endVertex();
                buf.vertex(mat, (float) impact.x, (float) impact.y, (float) impact.z).color(0.95f, 0.9f, 0.35f, 0.9f).endVertex();
                buf.vertex(mat, (float) tip.x, (float) tip.y, (float) tip.z).color(1f, 0.95f, 0.55f, 0.85f).endVertex();
            }
            MESH.drawIfBuilding();
            // 撞击点亮点
            if (progress >= split * 0.85f) {
                drawBoomSphere(pose, (float) impact.x, (float) impact.y, (float) impact.z,
                        0.35f, 1f, 0.85f, 0.3f, 0.55f);
            }
        } else {
            double endDist = inboundDist + 1.5;
            double travel = endDist * Math.max(0.02, progress);
            tip = o.add(d.scale(travel));
            tipDir = d;
            buf = MESH.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
            buf.vertex(mat, (float) o.x, (float) o.y, (float) o.z).color(1f, 0.85f, 0.3f, 0.7f).endVertex();
            buf.vertex(mat, (float) tip.x, (float) tip.y, (float) tip.z).color(1f, 0.4f, 0.15f, 0.7f).endVertex();
            MESH.drawIfBuilding();
        }

        drawShellMesh(pose, tip, tipDir);
    }

    /** 简易炮弹网格（弹体圆柱 + 尖锥），对齐飞行方向 */
    private static void drawShellMesh(PoseStack pose, Vec3 tip, Vec3 dir) {
        Vec3 forward = dir.normalize();
        Vec3 up = Math.abs(forward.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 right = forward.cross(up).normalize();
        up = right.cross(forward).normalize();

        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.disableCull();
        BufferBuilder buf;
        Matrix4f mat = pose.last().pose();
        buf = MESH.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);

        float len = 1.15f;
        float rad = 0.22f;
        // 弹尾在 tip 后方，弹尖朝前进方向
        Vec3 base = tip.subtract(forward.scale(len * 0.55));
        Vec3 nose = tip.add(forward.scale(len * 0.45));
        int segs = 8;
        // 弹体侧面
        for (int i = 0; i < segs; i++) {
            double a0 = (i / (double) segs) * Math.PI * 2;
            double a1 = ((i + 1) / (double) segs) * Math.PI * 2;
            Vec3 r0 = right.scale(Math.cos(a0) * rad).add(up.scale(Math.sin(a0) * rad));
            Vec3 r1 = right.scale(Math.cos(a1) * rad).add(up.scale(Math.sin(a1) * rad));
            Vec3 b0 = base.add(r0), b1 = base.add(r1);
            Vec3 n0 = tip.add(r0.scale(0.55)), n1 = tip.add(r1.scale(0.55));
            // brass body
            tri(buf, mat, b0, b1, n1, 0.85f, 0.65f, 0.2f, 1f);
            tri(buf, mat, b0, n1, n0, 0.85f, 0.65f, 0.2f, 1f);
            // nose cone
            tri(buf, mat, n0, n1, nose, 0.95f, 0.75f, 0.25f, 1f);
        }
        MESH.drawIfBuilding();
        RenderSystem.enableCull();
    }

    private static void tri(BufferBuilder buf, Matrix4f mat, Vec3 a, Vec3 b, Vec3 c,
                            float r, float g, float bl, float al) {
        buf.vertex(mat, (float) a.x, (float) a.y, (float) a.z).color(r, g, bl, al).endVertex();
        buf.vertex(mat, (float) b.x, (float) b.y, (float) b.z).color(r, g, bl, al).endVertex();
        buf.vertex(mat, (float) c.x, (float) c.y, (float) c.z).color(r, g, bl, al).endVertex();
    }

    private static void drawBoomSphere(PoseStack pose, float cx, float cy, float cz,
                                       float rad, float r, float g, float b, float a) {
        // 低模八面体近似
        BufferBuilder buf;
        Matrix4f mat = pose.last().pose();
        buf = MESH.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        float[][] pts = {
                {cx, cy + rad, cz}, {cx, cy - rad, cz},
                {cx + rad, cy, cz}, {cx - rad, cy, cz},
                {cx, cy, cz + rad}, {cx, cy, cz - rad}
        };
        int[][] faces = {
                {0, 2, 4}, {0, 4, 3}, {0, 3, 5}, {0, 5, 2},
                {1, 4, 2}, {1, 3, 4}, {1, 5, 3}, {1, 2, 5}
        };
        for (int[] f : faces) {
            for (int idx : f) {
                float[] p = pts[idx];
                buf.vertex(mat, p[0], p[1], p[2]).color(r, g, b, a).endVertex();
            }
        }
        MESH.drawIfBuilding();
    }

    private static void addBox(BufferBuilder buf, Matrix4f mat,
                               float x0, float y0, float z0, float x1, float y1, float z1,
                               float r, float g, float b, float a) {
        vert(buf, mat, x0, y0, z0, r, g, b, a);
        vert(buf, mat, x1, y0, z0, r, g, b, a);
        vert(buf, mat, x1, y1, z0, r, g, b, a);
        vert(buf, mat, x0, y1, z0, r, g, b, a);
        vert(buf, mat, x0, y0, z1, r, g, b, a);
        vert(buf, mat, x0, y1, z1, r, g, b, a);
        vert(buf, mat, x1, y1, z1, r, g, b, a);
        vert(buf, mat, x1, y0, z1, r, g, b, a);
        vert(buf, mat, x0, y0, z0, r, g, b, a);
        vert(buf, mat, x0, y0, z1, r, g, b, a);
        vert(buf, mat, x1, y0, z1, r, g, b, a);
        vert(buf, mat, x1, y0, z0, r, g, b, a);
        vert(buf, mat, x0, y1, z0, r, g, b, a);
        vert(buf, mat, x1, y1, z0, r, g, b, a);
        vert(buf, mat, x1, y1, z1, r, g, b, a);
        vert(buf, mat, x0, y1, z1, r, g, b, a);
        vert(buf, mat, x0, y0, z0, r, g, b, a);
        vert(buf, mat, x0, y1, z0, r, g, b, a);
        vert(buf, mat, x0, y1, z1, r, g, b, a);
        vert(buf, mat, x0, y0, z1, r, g, b, a);
        vert(buf, mat, x1, y0, z0, r, g, b, a);
        vert(buf, mat, x1, y0, z1, r, g, b, a);
        vert(buf, mat, x1, y1, z1, r, g, b, a);
        vert(buf, mat, x1, y1, z0, r, g, b, a);
    }

    private static void drawXrayBoxes(PoseStack pose, AiSchematicMesh mesh) {
        if (com.yourname.radaraddon.client.ShaderPipelineCompat.packInUse()) return;
        // 关深度以便穿壳体看见；按 Y 升序绘制，上层盖下层；只画外表面减轻叠色发糊
        RenderSystem.disableDepthTest();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();

        int n = mesh.count();
        java.util.ArrayList<Integer> order = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) {
            int pid = mesh.pid[i] & 0xFFFF;
            if (pid >= mesh.palette.length) continue;
            if (xrayKindOf(mesh, i, pid) == BlueprintShipClassify.XrayKind.NONE) continue;
            order.add(i);
        }
        order.sort((a, b) -> {
            int ya = mesh.y[a], yb = mesh.y[b];
            if (ya != yb) return Integer.compare(ya, yb);
            int ka = xrayKindOf(mesh, a, mesh.pid[a] & 0xFFFF).ordinal();
            int kb = xrayKindOf(mesh, b, mesh.pid[b] & 0xFFFF).ordinal();
            return Integer.compare(ka, kb);
        });

        java.util.HashSet<Long> markerAt = new java.util.HashSet<>(order.size() * 2);
        for (int c : order) {
            markerAt.add(ArmorTestEngine.pack(mesh.x[c], mesh.y[c], mesh.z[c]));
        }

        BufferBuilder buf;
        buf = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        Matrix4f mat = pose.last().pose();
        for (int i : order) {
            int pid = mesh.pid[i] & 0xFFFF;
            BlueprintShipClassify.XrayKind kind = xrayKindOf(mesh, i, pid);
            float r, g, b, a = 0.55f;
            switch (kind) {
                case COUNTERWEIGHT -> { r = 1f; g = 0.12f; b = 0.18f; }
                case FLAMMABLE -> { r = 1f; g = 0.55f; b = 0.12f; }
                case CANNON_MOUNT -> { r = 1f; g = 0.92f; b = 0.15f; a = 0.65f; }
                default -> { continue; }
            }
            int x = mesh.x[i], y = mesh.y[i], z = mesh.z[i];
            float x0 = x, y0 = y, z0 = z, x1 = x + 1f, y1 = y + 1f, z1 = z + 1f;
            // 只画没有同标记邻居的面，避免内部叠色
            if (!markerAt.contains(ArmorTestEngine.pack(x, y, z - 1))) {
                vert(buf, mat, x0, y0, z0, r, g, b, a);
                vert(buf, mat, x1, y0, z0, r, g, b, a);
                vert(buf, mat, x1, y1, z0, r, g, b, a);
                vert(buf, mat, x0, y1, z0, r, g, b, a);
            }
            if (!markerAt.contains(ArmorTestEngine.pack(x, y, z + 1))) {
                vert(buf, mat, x0, y0, z1, r, g, b, a);
                vert(buf, mat, x0, y1, z1, r, g, b, a);
                vert(buf, mat, x1, y1, z1, r, g, b, a);
                vert(buf, mat, x1, y0, z1, r, g, b, a);
            }
            if (!markerAt.contains(ArmorTestEngine.pack(x, y - 1, z))) {
                vert(buf, mat, x0, y0, z0, r, g, b, a);
                vert(buf, mat, x0, y0, z1, r, g, b, a);
                vert(buf, mat, x1, y0, z1, r, g, b, a);
                vert(buf, mat, x1, y0, z0, r, g, b, a);
            }
            if (!markerAt.contains(ArmorTestEngine.pack(x, y + 1, z))) {
                vert(buf, mat, x0, y1, z0, r, g, b, a);
                vert(buf, mat, x1, y1, z0, r, g, b, a);
                vert(buf, mat, x1, y1, z1, r, g, b, a);
                vert(buf, mat, x0, y1, z1, r, g, b, a);
            }
            if (!markerAt.contains(ArmorTestEngine.pack(x - 1, y, z))) {
                vert(buf, mat, x0, y0, z0, r, g, b, a);
                vert(buf, mat, x0, y1, z0, r, g, b, a);
                vert(buf, mat, x0, y1, z1, r, g, b, a);
                vert(buf, mat, x0, y0, z1, r, g, b, a);
            }
            if (!markerAt.contains(ArmorTestEngine.pack(x + 1, y, z))) {
                vert(buf, mat, x1, y0, z0, r, g, b, a);
                vert(buf, mat, x1, y0, z1, r, g, b, a);
                vert(buf, mat, x1, y1, z1, r, g, b, a);
                vert(buf, mat, x1, y1, z0, r, g, b, a);
            }
        }
        MESH.drawIfBuilding();
        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
    }

    private static boolean isXrayCell(AiSchematicMesh mesh, int cell, int pid) {
        return xrayKindOf(mesh, cell, pid) != BlueprintShipClassify.XrayKind.NONE;
    }

    private static BlueprintShipClassify.XrayKind xrayKindOf(AiSchematicMesh mesh, int cell, int pid) {
        // mesh.weak 仅含配重/危重；炮座等按 palette / 材质现判
        BlockState shape = mesh.palette[pid];
        BlueprintShipClassify.XrayKind k = BlueprintShipClassify.xrayKind(shape);
        if (k != BlueprintShipClassify.XrayKind.NONE) return k;
        BlockState mat = mesh.materialAt(pid);
        if (mat != null) {
            k = BlueprintShipClassify.xrayKind(mat);
            if (k != BlueprintShipClassify.XrayKind.NONE) return k;
        }
        if (mesh.isWeak(cell)) {
            // 旧包仅有 weak 位：默认当危重橙（兼容）
            return BlueprintShipClassify.XrayKind.FLAMMABLE;
        }
        return BlueprintShipClassify.XrayKind.NONE;
    }

    private static void drawWeakBoxes(PoseStack pose, AiSchematicMesh mesh) {
        drawXrayBoxes(pose, mesh);
    }

    private static void vert(BufferBuilder buf, Matrix4f mat,
                             float x, float y, float z,
                             float r, float g, float b, float a) {
        buf.vertex(mat, x, y, z).color(r, g, b, a).endVertex();
    }

    private static void drawCell(BlockRenderDispatcher dispatcher, MultiBufferSource.BufferSource buffers,
                                 PoseStack pose, AiSchematicMesh mesh, int i, int pid, int light,
                                 float r, float g, float b) {
        BlockState state = mesh.palette[pid];
        if (state == null || state.isAir()) return;
        ModelData modelData = cacheModelData != null && pid < cacheModelData.length
                ? cacheModelData[pid] : ModelData.EMPTY;

        pose.pushPose();
        pose.translate(mesh.x[i], mesh.y[i], mesh.z[i]);
        try {
            if (CreatePreviewModelData.forceBakedModel(state) || r != 1f || g != 1f || b != 1f) {
                renderBakedModel(dispatcher, state, pose, buffers, light, modelData, r, g, b);
            } else {
                dispatcher.renderSingleBlock(
                        state, pose, buffers, light, OverlayTexture.NO_OVERLAY, modelData, null);
            }
        } catch (Throwable t) {
            try {
                renderBakedModel(dispatcher, state, pose, buffers, light,
                        CreatePreviewModelData.virtualData(), r, g, b);
            } catch (Throwable ignored) {
            }
        }
        pose.popPose();
    }

    private static void ensureModelData(AiSchematicMesh mesh) {
        if (mesh == cacheMesh && cacheModelData != null
                && cacheModelData.length == mesh.palette.length) {
            return;
        }
        int pn = mesh.palette.length;
        ModelData[] arr = new ModelData[pn];
        Arrays.fill(arr, ModelData.EMPTY);
        for (int pid = 0; pid < pn; pid++) {
            BlockState state = mesh.palette[pid];
            if (state == null || state.isAir()) continue;
            Map<String, BlockState> materialMap = mesh.materialMapAt(pid);
            if (!materialMap.isEmpty() || isCopycat(state)) {
                arr[pid] = CopycatPreviewModelData.forCopycat(state, materialMap);
            } else if (CreatePreviewModelData.needsVirtualModelData(state)) {
                arr[pid] = CreatePreviewModelData.virtualData();
            }
        }
        cacheModelData = arr;
        cacheMesh = mesh;
    }

    private static void renderBakedModel(BlockRenderDispatcher dispatcher, BlockState state,
                                         PoseStack pose, MultiBufferSource.BufferSource buffers,
                                         int light, ModelData modelData,
                                         float r, float g, float b) {
        BakedModel model = dispatcher.getBlockModel(state);
        if (model == null) return;
        ModelData data = modelData == null ? ModelData.EMPTY : modelData;
        RandomSource random = RandomSource.create(42L);
        var types = model.getRenderTypes(state, random, data);
        if (types == null || types.isEmpty()) {
            RenderType fallback = ItemBlockRenderTypes.getChunkRenderType(state);
            dispatcher.getModelRenderer().renderModel(
                    pose.last(), buffers.getBuffer(fallback), state, model,
                    r, g, b, light, OverlayTexture.NO_OVERLAY, data, fallback);
            return;
        }
        for (RenderType rt : types) {
            dispatcher.getModelRenderer().renderModel(
                    pose.last(), buffers.getBuffer(rt), state, model,
                    r, g, b, light, OverlayTexture.NO_OVERLAY, data, rt);
        }
    }

    private static boolean isCopycat(BlockState state) {
        if (state == null || state.isAir()) return false;
        try {
            var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock());
            if (id == null) return false;
            return id.getNamespace().equals("copycats")
                    || id.getPath().toLowerCase(java.util.Locale.ROOT).contains("copycat");
        } catch (Throwable t) {
            return false;
        }
    }
}
