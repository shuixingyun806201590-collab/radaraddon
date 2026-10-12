package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.block.entity.AesaArrayBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

import javax.annotation.Nullable;

/**
 * 有源相控阵：骨骼 {@code array1}（精修组）由空域光栅/STT 万向驱动。勿改该骨名。
 */
public class AesaArrayGeoRenderer extends GeoBlockRenderer<AesaArrayBlockEntity> {

    public static final ResourceLocation MODEL = new ResourceLocation("radaraddon", "geo/aesa_array.geo.json");
    public static final ResourceLocation TEXTURE = new ResourceLocation("radaraddon", "textures/block/aesa_array.png");
    public static final ResourceLocation ANIM = new ResourceLocation("radaraddon", "animations/aesa_array.animation.json");

    public AesaArrayGeoRenderer(BlockEntityRendererProvider.Context ctx) {
        super(new Model());
    }

    @Override
    public void preRender(PoseStack poseStack, AesaArrayBlockEntity be, BakedGeoModel model,
                          @Nullable MultiBufferSource bufferSource, @Nullable VertexConsumer buffer,
                          boolean isReRender, float partialTick, int packedLight, int packedOverlay,
                          float red, float green, float blue, float alpha) {
        float yaw = be.arrayYawRad(partialTick);
        float pitch = be.arrayPitchRad(partialTick);
        model.getBone("array1").or(() -> model.getBone("array")).ifPresent(bone -> {
            bone.setRotY(yaw);
            bone.setRotX(pitch);
            bone.markRotationAsChanged();
        });
        super.preRender(poseStack, be, model, bufferSource, buffer, isReRender, partialTick,
                packedLight, packedOverlay, red, green, blue, alpha);
    }

    @Override
    public RenderType getRenderType(AesaArrayBlockEntity animatable, ResourceLocation texture,
                                    @Nullable MultiBufferSource bufferSource, float partialTick) {
        return RenderType.entityCutoutNoCull(getTextureLocation(animatable));
    }

    @Override
    public boolean shouldRenderOffScreen(AesaArrayBlockEntity be) {
        return true;
    }

    @Override
    public boolean shouldRender(AesaArrayBlockEntity be, Vec3 cameraPos) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 160;
    }

    public static class Model extends GeoModel<AesaArrayBlockEntity> {
        @Override
        public ResourceLocation getModelResource(AesaArrayBlockEntity be) {
            return MODEL;
        }

        @Override
        public ResourceLocation getTextureResource(AesaArrayBlockEntity be) {
            return TEXTURE;
        }

        @Override
        public ResourceLocation getAnimationResource(AesaArrayBlockEntity be) {
            return ANIM;
        }
    }
}
