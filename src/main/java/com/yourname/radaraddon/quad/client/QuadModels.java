package com.yourname.radaraddon.quad.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.quad.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.HashMap;
import java.util.Map;

@Mod.EventBusSubscriber(modid="radaraddon", bus=Mod.EventBusSubscriber.Bus.MOD, value=Dist.CLIENT)
public final class QuadModels {
    private static final Map<String, ResourceLocation> MODELS = new HashMap<>();
    // Original V11 hinges, translated to the centre of a single lane (model units).
    private static final double[][] HINGES = {{10.93,6.97},{9.03,10.93},{5.07,9.03},{6.97,5.07}};
    private static final String[] WINGS = {"wing_0","wing_1","wing_2","wing_3"};
    private QuadModels() {}

    @SubscribeEvent public static void models(ModelEvent.RegisterAdditional event) {
        for (QuadPart part : QuadPart.values()) register(event, part.id);
        register(event, "folded");
        for (String wing : WINGS) register(event, wing);
    }

    private static void register(ModelEvent.RegisterAdditional event, String key) {
        ResourceLocation location = new ResourceLocation("radaraddon", "block/quad_modular/" + key);
        MODELS.put(key, location);
        event.register(location);
    }

    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(QuadRegistry.FRAME_ENTITY.get(), ctx -> new QuadFrameRenderer());
        event.registerEntityRenderer(QuadRegistry.MISSILE.get(), QuadMissileRenderer::new);
    }

    static void orient(PoseStack pose, Direction dir) {
        switch (dir) {
            case EAST -> pose.mulPose(Axis.YP.rotationDegrees(90));
            case WEST -> pose.mulPose(Axis.YP.rotationDegrees(-90));
            case NORTH -> pose.mulPose(Axis.YP.rotationDegrees(180));
            case UP -> pose.mulPose(Axis.XP.rotationDegrees(-90));
            case DOWN -> pose.mulPose(Axis.XP.rotationDegrees(90));
            default -> {}
        }
    }

    static void render(QuadPart part, float angle, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        boolean motor = part == QuadPart.ENGINE;
        draw(motor && angle == 0 ? "folded" : part.id, pose, buffers, light, overlay);
        if (!motor || angle == 0) return;
        for (int i = 0; i < WINGS.length; i++) {
            double x = HINGES[i][0] / 16, y = HINGES[i][1] / 16;
            pose.pushPose();
            pose.translate(x, y, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(angle));
            pose.translate(-x, -y, 0);
            draw(WINGS[i], pose, buffers, light, overlay);
            pose.popPose();
        }
    }

    private static void draw(String name, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        var model = mc.getModelManager().getModel(MODELS.get(name));
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(),
                buffers.getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS)), null, model, 1, 1, 1, light, overlay);
    }
}
