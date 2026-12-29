package com.yourname.radaraddon.cannon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.cannon.BellyTurretCannonBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.data.ModelData;

/** Four local poses. The right trunnion is also the rotary coupling at the belt outlet. */
final class BellyTurretRenderer {
    private static final String MODEL = "block/belly_turret_cannon_30mm";
    private static final ResourceLocation YAW = new ResourceLocation("radaraddon", MODEL + "_yaw");
    private static final ResourceLocation PITCH = new ResourceLocation("radaraddon", MODEL + "_pitch");
    private static final ResourceLocation BARREL = new ResourceLocation("radaraddon", MODEL + "_barrel");

    private CannonBeltModel belt;

    static void register(ModelEvent.RegisterAdditional event) {
        event.register(YAW);
        event.register(PITCH);
        event.register(BARREL);
    }

    void draw(BellyTurretCannonBlockEntity gun, BlockState north, BakedModel flange, float partial,
              PoseStack stack, VertexConsumer out, int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        ModelBlockRenderer draw = mc.getBlockRenderer().getModelRenderer();
        var models = mc.getModelManager();
        var yoke = models.getModel(YAW);
        if (belt == null || !belt.matches(yoke)) belt = new CannonBeltModel(yoke, north, gun.profile);
        draw.renderModel(stack.last(), out, north, flange, 1, 1, 1, light, overlay, ModelData.EMPTY, null);

        stack.translate(.5, 12.5/16, .5);
        stack.mulPose(Axis.YN.rotationDegrees(gun.yawDegrees(partial)));
        stack.translate(-.5, -12.5/16, -.5);
        draw.renderModel(stack.last(), out, north, belt, 1, 1, 1, light, overlay, ModelData.EMPTY, null);
        belt.draw(gun, partial, stack, out, light, overlay);

        stack.translate(.5, 5.2/16, 8.2/16);
        stack.mulPose(Axis.XN.rotationDegrees(gun.pitchDegrees(partial)));
        stack.translate(-.5, -5.2/16, -8.2/16);
        draw.renderModel(stack.last(), out, north, models.getModel(PITCH), 1, 1, 1, light, overlay, ModelData.EMPTY, null);
        stack.translate(0, 0, gun.recoil(partial)/16);
        draw.renderModel(stack.last(), out, north, models.getModel(BARREL), 1, 1, 1, light, overlay, ModelData.EMPTY, null);
    }
}
