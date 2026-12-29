package com.yourname.radaraddon.bread.client.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.client.event.ModelEvent;

/** Item and mounted shapes share the same atlas, coordinate system and fin pivots. */
public final class ModelLmur305 {
    private static final ResourceLocation BODY = new ResourceLocation("radaraddon", "item/lmur_305_body");
    private static final ResourceLocation[] FINS = new ResourceLocation[4];
    private static final double HINGE = 2.5 / (16 * Math.sqrt(2));

    private ModelLmur305() {}

    public static void register(ModelEvent.RegisterAdditional event) {
        event.register(BODY);
        for (int i = 0; i < FINS.length; ++i) {
            FINS[i] = new ResourceLocation("radaraddon", "item/lmur_305_fin_" + (i + 1));
            event.register(FINS[i]);
        }
    }

    public static void render(PoseStack pose, VertexConsumer out, int light, float age) {
        // Keep the hinges still until the aft edge has cleared the rail.
        float t = Mth.clamp((age - 2) / 5f, 0f, 1f);
        float folded = 90f * (1f - t * t * (3f - 2f * t));
        pose.translate(-.5, -.5, -.5);
        draw(BODY, pose, out, light);
        for (int i = 0; i < FINS.length; ++i) {
            if (folded == 0) {
                draw(FINS[i], pose, out, light);
                continue;
            }
            double x = .5 + (i == 0 || i == 3 ? HINGE : -HINGE);
            double y = .5 + (i < 2 ? HINGE : -HINGE);
            pose.pushPose();
            pose.translate(x, y, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(i % 2 == 0 ? -folded : folded));
            pose.translate(-x, -y, 0);
            draw(FINS[i], pose, out, light);
            pose.popPose();
        }
    }

    private static void draw(ResourceLocation key, PoseStack pose, VertexConsumer out, int light) {
        Minecraft mc = Minecraft.getInstance();
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), out, null,
                mc.getModelManager().getModel(key), 1, 1, 1, light, OverlayTexture.NO_OVERLAY);
    }
}
