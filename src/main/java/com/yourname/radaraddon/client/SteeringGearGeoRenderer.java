package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.block.entity.SteeringGearBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

import javax.annotation.Nullable;

/**
 * 舵机：{@code wheel} 骨骼由舵角驱动旋转（Blockbench 可改模型，勿改骨名）。
 */
public class SteeringGearGeoRenderer extends GeoBlockRenderer<SteeringGearBlockEntity> {

    public static final ResourceLocation MODEL = new ResourceLocation("radaraddon", "geo/steering_gear.geo.json");
    public static final ResourceLocation TEXTURE = new ResourceLocation("radaraddon", "textures/block/steering_gear.png");
    public static final ResourceLocation ANIM = new ResourceLocation("radaraddon", "animations/steering_gear.animation.json");

    public SteeringGearGeoRenderer(BlockEntityRendererProvider.Context ctx) {
        super(new Model());
    }

    @Override
    public void preRender(PoseStack poseStack, SteeringGearBlockEntity be, BakedGeoModel model,
                          @Nullable MultiBufferSource bufferSource, @Nullable VertexConsumer buffer,
                          boolean isReRender, float partialTick, int packedLight, int packedOverlay,
                          float red, float green, float blue, float alpha) {
        float angle = be.wheelAngleRad(partialTick);
        model.getBone("wheel").ifPresent(bone -> {
            bone.setRotZ(angle);
            bone.markRotationAsChanged();
        });
        super.preRender(poseStack, be, model, bufferSource, buffer, isReRender, partialTick,
                packedLight, packedOverlay, red, green, blue, alpha);
    }

    @Override
    public RenderType getRenderType(SteeringGearBlockEntity animatable, ResourceLocation texture,
                                    @Nullable MultiBufferSource bufferSource, float partialTick) {
        return RenderType.entityCutoutNoCull(getTextureLocation(animatable));
    }

    @Override
    public boolean shouldRenderOffScreen(SteeringGearBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }

    public static class Model extends GeoModel<SteeringGearBlockEntity> {
        @Override
        public ResourceLocation getModelResource(SteeringGearBlockEntity be) {
            return MODEL;
        }

        @Override
        public ResourceLocation getTextureResource(SteeringGearBlockEntity be) {
            return TEXTURE;
        }

        @Override
        public ResourceLocation getAnimationResource(SteeringGearBlockEntity be) {
            return ANIM;
        }
    }
}
