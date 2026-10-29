package com.yourname.radaraddon.client.console;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.client.display.SensorDisplayRenderer;
import com.yourname.radaraddon.console.ConsoleFaceFrame;
import com.yourname.radaraddon.console.ConsolePanelBlockEntity;
import com.yourname.radaraddon.console.ConsolePart;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * 面板 BER：把本面板全部部件在面板面坐标系里一次批画（TK-007 D2a："部件小模型批量绘制、LOD"）。
 * 门控照 {@code SensorDisplayRenderer}：&gt; 96 格不画；背面且 &gt; 16 格不画；三档 LOD（24 / 48 格）。
 * 船上：全部用方块局部坐标画在 BER 的 PoseStack 里，不做世界坐标换算（不变量 10）；
 * 距离判断用 {@link SensorDisplayRenderer#blockWorldCenter}（船坞 → 世界）。
 * 部件外观为占位方体（{@link ConsolePartModels}），A1 美术合入后替换；CRT 屏幕由 {@link ConsoleCrtRenderer}（D4）贴动态画布。
 */
public final class ConsolePanelRenderer implements BlockEntityRenderer<ConsolePanelBlockEntity> {

    private static final double MAX_DIST_SQ = 96.0 * 96.0;
    private static final double BACK_CULL_DIST_SQ = 16.0 * 16.0;
    private static final double LOD_NEAR_SQ = 24.0 * 24.0;
    private static final double LOD_MID_SQ = 48.0 * 48.0;
    private static final ResourceLocation WHITE = new ResourceLocation("minecraft", "block/white_concrete");

    public ConsolePanelRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(ConsolePanelBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.parts().isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        BlockPos pos = be.getBlockPos();
        Vec3 center = SensorDisplayRenderer.blockWorldCenter(mc.level, pos);
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        double distSq = cam.distanceToSqr(center);
        if (distSq > MAX_DIST_SQ) return;

        ConsoleFaceFrame frame = be.frame();
        // 背面剔除：相机到面板中心的方向与面法线同向（看的是背面）。船上法线也该随船转，近处不剔除以免误判。
        if (distSq > BACK_CULL_DIST_SQ) {
            double dx = center.x - cam.x, dy = center.y - cam.y, dz = center.z - cam.z;
            if (dx * frame.nx + dy * frame.ny + dz * frame.nz > 0) return;
        }
        int detail = distSq < LOD_NEAR_SQ ? 2 : (distSq < LOD_MID_SQ ? 1 : 0);

        TextureAtlasSprite sprite = mc.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(WHITE);
        float u = sprite.getU(8), v = sprite.getV(8);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS));

        pose.pushPose();
        // 面坐标系：原点 = 左下角，x = right，y = up（单位长度 = 整面 upLen/4 每格），z = normal
        Matrix4f basis = new Matrix4f(
                (float) frame.rx, (float) frame.ry, (float) frame.rz, 0f,
                (float) frame.ux, (float) frame.uy, (float) frame.uz, 0f,
                (float) frame.nx, (float) frame.ny, (float) frame.nz, 0f,
                (float) frame.ox, (float) frame.oy, (float) frame.oz, 1f);
        pose.last().pose().mul(basis);
        pose.last().normal().mul(new org.joml.Matrix3f(basis));
        float cell = 1f / ConsoleFaceFrame.CELLS;
        float cellUp = (float) (frame.upLen / ConsoleFaceFrame.CELLS);
        boolean powered = be.powered();
        for (ConsolePart part : be.parts().list()) {
            pose.pushPose();
            pose.translate(part.cx() * cell, part.cy() * cellUp, 0.002);
            pose.scale(cell, cellUp, cell);
            ConsolePartModels.draw(part, pose, vc, u, v, light, overlay, detail, powered, partialTick);
            pose.popPose();
        }
        // D4：CRT 屏幕（动态画布，门控/LOD 见 ConsoleCrtGate）
        ConsoleCrtRenderer.renderPanel(be, pose, buffers, cell, cellUp);
        pose.popPose();
    }

    @Override
    public int getViewDistance() {
        return 96;
    }
}
