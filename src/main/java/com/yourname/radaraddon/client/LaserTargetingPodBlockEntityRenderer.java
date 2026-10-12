package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.block.ElectroOpticalPod2Block;
import com.yourname.radaraddon.block.LaserTargetingPodBlock;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;

/**
 * laser_targeting_pod：旧遥控站底座 + 云台随瞄准 yaw/pitch 转。
 * electroopticalpod_2：新静态光电吊舱，只跟方块朝向。
 */
public class LaserTargetingPodBlockEntityRenderer implements BlockEntityRenderer<LaserTargetingPodBlockEntity> {

    private static final ResourceLocation BASE_MODEL =
            new ResourceLocation("radaraddon", "block/laser_pod_base");
    private static final ResourceLocation GIMBAL_MODEL =
            new ResourceLocation("radaraddon", "block/laser_pod_gimbal");
    private static final ResourceLocation EO2_MODEL =
            new ResourceLocation("radaraddon", "block/electroopticalpod_2");

    public LaserTargetingPodBlockEntityRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(LaserTargetingPodBlockEntity be, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof LaserTargetingPodBlock)) return;

        Direction face = state.getValue(LaserTargetingPodBlock.FACING);
        BlockState stub = state.getBlock().defaultBlockState()
                .setValue(LaserTargetingPodBlock.FACING, Direction.NORTH);

        if (state.getBlock() instanceof ElectroOpticalPod2Block) {
            renderStaticEo2(be, face, stub, pose, buffers, light);
            return;
        }

        float yaw = be.getYawOffset();
        float pitch = be.getPitchOffset();
        if (LaserPodClientController.isActive()
                && be.getBlockPos().equals(LaserPodClientController.getActivePos())) {
            yaw = LaserPodClientController.getYawOffset();
            pitch = LaserPodClientController.getPitchOffset();
        }

        BakedModel base = getModel(BASE_MODEL);
        BakedModel gimbal = getModel(GIMBAL_MODEL);
        if (base == null || gimbal == null || base == missing() || gimbal == missing()) {
            BakedModel full = Minecraft.getInstance().getBlockRenderer().getBlockModel(stub);
            pose.pushPose();
            applyFacingInverted(pose, face);
            renderModel(full, stub, pose, buffers, light);
            pose.popPose();
            return;
        }

        pose.pushPose();
        applyFacingInverted(pose, face);
        renderModel(base, stub, pose, buffers, light);
        pose.popPose();

        pose.pushPose();
        applyFacingInverted(pose, face);
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        pose.mulPose(Axis.XP.rotationDegrees(pitch));
        pose.translate(-0.5, -0.5, -0.5);
        renderModel(gimbal, stub, pose, buffers, light);
        pose.popPose();
    }

    private static void renderStaticEo2(LaserTargetingPodBlockEntity be, Direction face, BlockState stub,
                                        PoseStack pose, MultiBufferSource buffers, int light) {
        BakedModel model = getModel(EO2_MODEL);
        if (model == null || model == missing()) {
            model = Minecraft.getInstance().getBlockRenderer().getBlockModel(stub);
        }
        pose.pushPose();
        pose.translate(be.getShiftX() / 16.0, be.getShiftY() / 16.0, be.getShiftZ() / 16.0);
        // 新模型默认朝向与 FACING/视野差 180°，对齐镜头朝前
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-face.toYRot() + 180f));
        pose.translate(-0.5, -0.5, -0.5);
        renderModel(model, stub, pose, buffers, light);
        pose.popPose();
    }

    /** 旧遥控站：机腹倒置安装 */
    private static void applyFacingInverted(PoseStack pose, Direction face) {
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-face.toYRot()));
        pose.mulPose(Axis.XP.rotationDegrees(180f));
        pose.translate(-0.5, -0.5, -0.5);
    }

    private static BakedModel getModel(ResourceLocation loc) {
        return Minecraft.getInstance().getModelManager().getModel(loc);
    }

    private static BakedModel missing() {
        return Minecraft.getInstance().getModelManager().getMissingModel();
    }

    private static void renderModel(BakedModel model, BlockState state, PoseStack pose,
                                    MultiBufferSource buffers, int light) {
        BlockRenderDispatcher dispatcher = Minecraft.getInstance().getBlockRenderer();
        ModelData data = ModelData.EMPTY;
        RandomSource random = RandomSource.create(42L);
        var types = model.getRenderTypes(state, random, data);
        if (types == null || types.isEmpty()) {
            RenderType fallback = RenderType.solid();
            try {
                RenderType chunk = ItemBlockRenderTypes.getChunkRenderType(state);
                if (chunk != null && chunk != RenderType.translucent()) fallback = chunk;
            } catch (Throwable ignored) {
            }
            dispatcher.getModelRenderer().renderModel(
                    pose.last(), buffers.getBuffer(fallback), state, model,
                    1f, 1f, 1f, light, OverlayTexture.NO_OVERLAY, data, fallback);
            return;
        }
        for (RenderType rt : types) {
            RenderType use = (rt == RenderType.translucent()) ? RenderType.solid() : rt;
            dispatcher.getModelRenderer().renderModel(
                    pose.last(), buffers.getBuffer(use), state, model,
                    1f, 1f, 1f, light, OverlayTexture.NO_OVERLAY, data, use);
        }
    }

    @Override
    public boolean shouldRenderOffScreen(LaserTargetingPodBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }
}
