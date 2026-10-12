package com.yourname.radaraddon.client.lesson;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import com.yourname.radaraddon.client.hmd.StoresVisuals;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Matrix4f;

/**
 * GUI 内 3D 思索。方块走 BlockRenderer；粒子走自有 ImmediateMeshGuard，禁止全局 Tesselator。
 */
public final class LessonRenderer {

    private static final ImmediateMeshGuard MESH = new ImmediateMeshGuard("lesson", 12288);

    private LessonRenderer() {}

    public static void render(GuiGraphics g, LessonPlayer player, int px, int py, int pw, int ph) {
        if (player == null || player.spec.cells.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        BlockRenderDispatcher dispatcher = mc.getBlockRenderer();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        float minX = 99, minY = 99, minZ = 99, maxX = -99, maxY = -99, maxZ = -99;
        boolean any = false;
        boolean actorsOn = false;
        for (LessonActor a : player.actors) {
            if (a.shown && (!a.voxels.isEmpty() || "shot".equals(a.id) || "air".equals(a.id) || "shot2".equals(a.id))) {
                actorsOn = true;
                break;
            }
        }
        for (int i = 0; i < player.spec.cells.size(); i++) {
            if (!player.shown[i]) continue;
            LessonCell c = player.spec.cells.get(i);
            if (actorsOn && "sea".equals(c.role)) continue;
            minX = Math.min(minX, c.x);
            minY = Math.min(minY, c.y);
            minZ = Math.min(minZ, c.z);
            maxX = Math.max(maxX, c.x + 1);
            maxY = Math.max(maxY, c.y + 1);
            maxZ = Math.max(maxZ, c.z + 1);
            any = true;
        }
        for (LessonActor a : player.actors) {
            if (!a.shown) continue;
            if (a.voxels.isEmpty()) {
                if ("shot".equals(a.id) || "air".equals(a.id) || "shot2".equals(a.id)) {
                    minX = Math.min(minX, a.x - 1);
                    minY = Math.min(minY, a.y - 1);
                    minZ = Math.min(minZ, a.z - 1);
                    maxX = Math.max(maxX, a.x + 1);
                    maxY = Math.max(maxY, a.y + 1);
                    maxZ = Math.max(maxZ, a.z + 1);
                    any = true;
                }
                continue;
            }
            float half = Math.max(a.cx, Math.max(a.cy, a.cz)) * a.scale;
            minX = Math.min(minX, a.x - half);
            minY = Math.min(minY, a.y - half);
            minZ = Math.min(minZ, a.z - half);
            maxX = Math.max(maxX, a.x + half);
            maxY = Math.max(maxY, a.y + half);
            maxZ = Math.max(maxZ, a.z + half);
            any = true;
        }
        if (!any) return;
        float cx = (minX + maxX) * 0.5f;
        float cy = (minY + maxY) * 0.5f;
        float cz = (minZ + maxZ) * 0.5f;
        float span = Math.max(maxX - minX, Math.max(maxY - minY, maxZ - minZ));
        float scale = Math.min(pw, ph) / Math.max(8f, span * 1.15f) * Math.max(0.4f, player.zoom);

        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(px + pw * 0.5f, py + ph * 0.58f, 180);
        pose.scale(scale, -scale, scale);
        pose.mulPose(Axis.XP.rotationDegrees(player.pitch));
        pose.mulPose(Axis.YP.rotationDegrees(player.yaw));
        pose.translate(-cx, -cy, -cz);

        RenderSystem.enableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        int light = 0xF000F0;
        for (int i = 0; i < player.spec.cells.size(); i++) {
            if (!player.shown[i]) continue;
            LessonCell c = player.spec.cells.get(i);
            pose.pushPose();
            applySpin(pose, player, c);
            drawCell(dispatcher, buffers, pose, c, light);
            pose.popPose();
        }
        for (LessonActor a : player.actors) {
            if (!a.shown) continue;
            if (!a.voxels.isEmpty()) {
                pose.pushPose();
                pose.translate(a.x, a.y, a.z);
                pose.mulPose(Axis.YP.rotationDegrees(a.yaw));
                pose.scale(a.scale, a.scale, a.scale);
                pose.translate(-a.cx, -a.cy, -a.cz);
                for (LessonCell c : a.voxels) {
                    drawCell(dispatcher, buffers, pose, c, light);
                }
                pose.popPose();
            } else if ("shot".equals(a.id) || "shot2".equals(a.id)) {
                pose.pushPose();
                byte kind = player.spec != null && "vls".equals(player.spec.id) ? (byte) 10 : (byte) 13;
                float pitch = 90f;
                if ("vls".equals(a.motion) && a.orbitPhase < 0.30f) pitch = 8f;
                else if ("vls".equals(a.motion)) pitch = 55f;
                drawMissileItem(buffers, pose, a.x, a.y + 0.15f, a.z, a.yaw, 1.45f, light, kind, pitch);
                pose.popPose();
            }
        }
        buffers.endBatch();

        if (player.outline >= 0 && player.tick < player.outlineUntil
                && player.outline < player.spec.cells.size()
                && player.shown[player.outline]) {
            RenderSystem.disableDepthTest();
            LessonCell o = player.spec.cells.get(player.outline);
            pose.pushPose();
            applySpin(pose, player, o);
            drawCell(dispatcher, buffers, pose, o, light);
            pose.popPose();
            buffers.endBatch();
            drawRadarXray(pose, player);
            RenderSystem.enableDepthTest();
        }
        for (LessonActor a : player.actors) {
            if (!a.shown) continue;
            LessonContact hit = null;
            for (LessonContact c : player.contacts) {
                if (c.actorId.equals(a.id) && (c.locked || c.iffFriend)) hit = c;
            }
            boolean ftt = player.fttActive && "hostile".equals(a.id) && a.shown;
            boolean gps = player.gpsDesignated && "hostile".equals(a.id) && a.shown;
            if (hit == null && !ftt && !gps) continue;
            float s = 1.6f * a.scale;
            if (gps) {
                float pulse = 0.38f + 0.40f * (float) Math.abs(Math.sin(player.tick * 0.22));
                drawWireBox(pose, a.x - s, a.y - 0.4f, a.z - s, a.x + s, a.y + 2.2f * a.scale, a.z + s,
                        0.22f, 0.92f, 1f, pulse);
            } else if (ftt) {
                float pulse = 0.42f + 0.38f * (float) Math.abs(Math.sin(player.tick * 0.28));
                drawWireBox(pose, a.x - s, a.y - 0.4f, a.z - s, a.x + s, a.y + 2.2f * a.scale, a.z + s,
                        0.22f, 0.55f, 1f, pulse);
            } else if (hit.iffFriend && !hit.locked) {
                drawBox(pose, a.x - s, a.y - 0.4f, a.z - s, a.x + s, a.y + 2.2f * a.scale, a.z + s,
                        0.24f, 0.55f, 1f, 0.18f);
            } else if (hit.locked) {
                drawBox(pose, a.x - s, a.y - 0.4f, a.z - s, a.x + s, a.y + 2.2f * a.scale, a.z + s,
                        1f, 0.72f, 0.2f, 0.22f);
            }
        }
        drawSparks(pose, player);
        RenderSystem.disableDepthTest();
        pose.popPose();
    }

    private static void applySpin(PoseStack pose, LessonPlayer player, LessonCell c) {
        if (c != null && c.spin && player.hasSpin) {
            pose.translate(player.spinX, player.spinY, player.spinZ);
            pose.mulPose(Axis.YP.rotationDegrees(player.dishYaw));
            pose.translate(-player.spinX, -player.spinY, -player.spinZ);
        }
    }

    /** 只闪当前讲到的那一块，透过甲板；讲完就灭。 */
    private static void drawRadarXray(PoseStack pose, LessonPlayer player) {
        if (!MESH.tryEnter()) return;
        try {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            BufferBuilder buf = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            float remain = player.outlineUntil - player.tick;
            float fade = remain < 10f ? Math.max(0f, remain / 10f) : 1f;
            float pulse = 0.5f + 0.5f * (float) Math.sin(player.tick * 0.22);
            LessonCell c = player.spec.cells.get(player.outline);
            float pad = 0.08f;
            float a = (0.36f + 0.18f * pulse) * fade;
            pose.pushPose();
            applySpin(pose, player, c);
            addBox(buf, pose.last().pose(),
                    c.x - pad, c.y - pad, c.z - pad,
                    c.x + 1 + pad, c.y + 1 + pad, c.z + 1 + pad,
                    0.22f, 1f, 0.42f, a);
            pose.popPose();
            MESH.drawIfBuilding();
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            MESH.exit();
        }
    }

    private static void drawCell(BlockRenderDispatcher dispatcher, MultiBufferSource.BufferSource buffers,
                                 PoseStack pose, LessonCell c, int light) {
        pose.pushPose();
        pose.translate(c.x, c.y, c.z);
        BlockState st = c.state;
        ModelData md = ModelData.EMPTY;
        try {
            md = c.modelData();
        } catch (Throwable ignored) {
        }
        try {
            dispatcher.renderSingleBlock(st, pose, buffers, light, OverlayTexture.NO_OVERLAY, md, null);
        } catch (Throwable ignored) {
        }
        pose.popPose();
        if ("mount".equals(c.role)) {
            drawMountArms(dispatcher, buffers, pose, c, light);
        }
    }

    private static void drawMountArms(BlockRenderDispatcher dispatcher, MultiBufferSource.BufferSource buffers,
                                      PoseStack pose, LessonCell c, int light) {
        BlockState iron = Blocks.IRON_BLOCK.defaultBlockState();
        pose.pushPose();
        pose.translate(c.x + 0.5, c.y + 1.0, c.z + 0.5);
        for (float side : new float[]{-0.42f, 0.42f}) {
            pose.pushPose();
            pose.translate(side, 0, 0);
            pose.scale(0.16f, 1.55f, 0.16f);
            pose.translate(-0.5f, 0, -0.5f);
            try {
                dispatcher.renderSingleBlock(iron, pose, buffers, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
            } catch (Throwable ignored) {
            }
            pose.popPose();
        }
        pose.pushPose();
        pose.translate(0, 1.42f, 0);
        pose.scale(1.05f, 0.12f, 0.12f);
        pose.translate(-0.5f, -0.5f, -0.5f);
        try {
            dispatcher.renderSingleBlock(iron, pose, buffers, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        } catch (Throwable ignored) {
        }
        pose.popPose();
        pose.popPose();
    }

    private static void drawMissileItem(MultiBufferSource.BufferSource buffers, PoseStack pose,
                                        float x, float y, float z, float yaw, float scale, int light) {
        drawMissileItem(buffers, pose, x, y, z, yaw, scale, light, (byte) 13, 90f);
    }

    private static void drawMissileItem(MultiBufferSource.BufferSource buffers, PoseStack pose,
                                        float x, float y, float z, float yaw, float scale, int light,
                                        byte kind, float pitch) {
        ItemStack st = StoresVisuals.icon(kind);
        if (st == null || st.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ItemRenderer ir = mc.getItemRenderer();
        pose.pushPose();
        pose.translate(x, y, z);
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.mulPose(Axis.XP.rotationDegrees(pitch));
        pose.scale(scale, scale, scale);
        try {
            ir.renderStatic(st, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY,
                    pose, buffers, mc.level, 0);
        } catch (Throwable ignored) {
        }
        pose.popPose();
    }

    private static void drawSparks(PoseStack pose, LessonPlayer player) {
        if (player.sparks.isEmpty() || !MESH.tryEnter()) return;
        try {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            BufferBuilder buf = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            Matrix4f mat = pose.last().pose();
            for (LessonSpark p : player.sparks) {
                float s = p.size * (0.4f + 0.6f * p.life / (float) p.maxLife);
                float a = p.a * (p.life / (float) p.maxLife);
                addBillboard(buf, mat, p.x, p.y, p.z, s, p.r, p.g, p.b, a);
            }
            MESH.drawIfBuilding();
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            MESH.exit();
        }
    }

    private static void drawWireBox(PoseStack pose, float x0, float y0, float z0, float x1, float y1, float z1,
                                    float r, float g, float b, float a) {
        if (!MESH.tryEnter()) return;
        try {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            BufferBuilder buf = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            Matrix4f mat = pose.last().pose();
            float t = 0.045f;
            edge(buf, mat, x0, y0, z0, x1, y0, z0, t, r, g, b, a);
            edge(buf, mat, x0, y0, z1, x1, y0, z1, t, r, g, b, a);
            edge(buf, mat, x0, y1, z0, x1, y1, z0, t, r, g, b, a);
            edge(buf, mat, x0, y1, z1, x1, y1, z1, t, r, g, b, a);
            edge(buf, mat, x0, y0, z0, x0, y0, z1, t, r, g, b, a);
            edge(buf, mat, x1, y0, z0, x1, y0, z1, t, r, g, b, a);
            edge(buf, mat, x0, y1, z0, x0, y1, z1, t, r, g, b, a);
            edge(buf, mat, x1, y1, z0, x1, y1, z1, t, r, g, b, a);
            edge(buf, mat, x0, y0, z0, x0, y1, z0, t, r, g, b, a);
            edge(buf, mat, x1, y0, z0, x1, y1, z0, t, r, g, b, a);
            edge(buf, mat, x0, y0, z1, x0, y1, z1, t, r, g, b, a);
            edge(buf, mat, x1, y0, z1, x1, y1, z1, t, r, g, b, a);
            MESH.drawIfBuilding();
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            MESH.exit();
        }
    }

    private static void edge(BufferBuilder buf, Matrix4f mat,
                             float ax, float ay, float az, float bx, float by, float bz, float t,
                             float r, float g, float b, float a) {
        float x0 = Math.min(ax, bx) - t, x1 = Math.max(ax, bx) + t;
        float y0 = Math.min(ay, by) - t, y1 = Math.max(ay, by) + t;
        float z0 = Math.min(az, bz) - t, z1 = Math.max(az, bz) + t;
        addBox(buf, mat, x0, y0, z0, x1, y1, z1, r, g, b, a);
    }

    private static void drawBox(PoseStack pose, float x0, float y0, float z0, float x1, float y1, float z1,
                                float r, float g, float b, float a) {
        if (!MESH.tryEnter()) return;
        try {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            BufferBuilder buf = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            addBox(buf, pose.last().pose(), x0, y0, z0, x1, y1, z1, r, g, b, a);
            MESH.drawIfBuilding();
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            MESH.exit();
        }
    }

    private static void addBillboard(BufferBuilder buf, Matrix4f mat, float x, float y, float z, float s,
                                     float r, float g, float b, float a) {
        vert(buf, mat, x - s, y - s, z, r, g, b, a);
        vert(buf, mat, x - s, y + s, z, r, g, b, a);
        vert(buf, mat, x + s, y + s, z, r, g, b, a);
        vert(buf, mat, x + s, y - s, z, r, g, b, a);
    }

    private static void addBox(BufferBuilder buf, Matrix4f mat,
                               float x0, float y0, float z0, float x1, float y1, float z1,
                               float r, float g, float b, float a) {
        quad(buf, mat, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0, r, g, b, a);
        quad(buf, mat, x0, y0, z1, x0, y1, z1, x1, y1, z1, x1, y0, z1, r, g, b, a);
        quad(buf, mat, x0, y0, z0, x0, y0, z1, x1, y0, z1, x1, y0, z0, r, g, b, a);
        quad(buf, mat, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, r, g, b, a);
        quad(buf, mat, x0, y0, z0, x0, y1, z0, x0, y1, z1, x0, y0, z1, r, g, b, a);
        quad(buf, mat, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0, r, g, b, a);
    }

    private static void quad(BufferBuilder buf, Matrix4f mat,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3,
                             float r, float g, float b, float a) {
        vert(buf, mat, x0, y0, z0, r, g, b, a);
        vert(buf, mat, x1, y1, z1, r, g, b, a);
        vert(buf, mat, x2, y2, z2, r, g, b, a);
        vert(buf, mat, x3, y3, z3, r, g, b, a);
    }

    private static void vert(BufferBuilder buf, Matrix4f mat, float x, float y, float z,
                             float r, float g, float b, float a) {
        buf.vertex(mat, x, y, z).color(r, g, b, a).endVertex();
    }
}
