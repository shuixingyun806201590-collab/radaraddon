package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.block.entity.EngineTelegraphBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

import javax.annotation.Nullable;

/**
 * 车钟：{@code handle}/{@code pointer} 骨骼由档位驱动旋转（Blockbench 可改模型，勿改骨名）。
 */
public class EngineTelegraphGeoRenderer extends GeoBlockRenderer<EngineTelegraphBlockEntity> {

    public static final ResourceLocation MODEL = new ResourceLocation("radaraddon", "geo/engine_telegraph.geo.json");
    public static final ResourceLocation TEXTURE = new ResourceLocation("radaraddon", "textures/block/engine_telegraph.png");
    public static final ResourceLocation ANIM = new ResourceLocation("radaraddon", "animations/engine_telegraph.animation.json");

    public EngineTelegraphGeoRenderer(BlockEntityRendererProvider.Context ctx) {
        super(new Model());
    }

    @Override
    public void preRender(PoseStack poseStack, EngineTelegraphBlockEntity be, BakedGeoModel model,
                          @Nullable MultiBufferSource bufferSource, @Nullable VertexConsumer buffer,
                          boolean isReRender, float partialTick, int packedLight, int packedOverlay,
                          float red, float green, float blue, float alpha) {
        float angle = be.handleAngleRad(partialTick);
        model.getBone("handle").ifPresent(bone -> {
            bone.setRotZ(angle);
            bone.markRotationAsChanged();
        });
        model.getBone("pointer").ifPresent(bone -> {
            bone.setRotZ(angle);
            bone.markRotationAsChanged();
        });
        super.preRender(poseStack, be, model, bufferSource, buffer, isReRender, partialTick,
                packedLight, packedOverlay, red, green, blue, alpha);
    }

    @Override
    public RenderType getRenderType(EngineTelegraphBlockEntity animatable, ResourceLocation texture,
                                    @Nullable MultiBufferSource bufferSource, float partialTick) {
        return RenderType.entityCutoutNoCull(getTextureLocation(animatable));
    }

    @Override
    public boolean shouldRenderOffScreen(EngineTelegraphBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }

    public static class Model extends GeoModel<EngineTelegraphBlockEntity> {
        @Override
        public ResourceLocation getModelResource(EngineTelegraphBlockEntity be) {
            return MODEL;
        }

        @Override
        public ResourceLocation getTextureResource(EngineTelegraphBlockEntity be) {
            return TEXTURE;
        }

        @Override
        public ResourceLocation getAnimationResource(EngineTelegraphBlockEntity be) {
            return ANIM;
        }
    }
}
