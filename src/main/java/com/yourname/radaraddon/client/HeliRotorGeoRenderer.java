package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.rotor.HeliRotorBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

import javax.annotation.Nullable;

/**
 * Original rotor geometry; real blade spin follows the existing Propeller bone contract.
 */
public class HeliRotorGeoRenderer extends GeoBlockRenderer<HeliRotorBlockEntity> {

    public HeliRotorGeoRenderer(BlockEntityRendererProvider.Context ctx) {
        super(new HeliRotorGeoModel());
    }

    @Override
    public void preRender(PoseStack poseStack, HeliRotorBlockEntity be, BakedGeoModel model,
                          @Nullable MultiBufferSource bufferSource, @Nullable VertexConsumer buffer,
                          boolean isReRender, float partialTick, int packedLight, int packedOverlay,
                          float red, float green, float blue, float alpha) {
        // Optional legacy resource-pack blur disc: keep the actual blades visible.
        model.getBone("Blur").ifPresent(blur -> {
            blur.setHidden(true);
            blur.setScaleX(0f);
            blur.setScaleY(0f);
            blur.setScaleZ(0f);
            blur.markScaleAsChanged();
        });
        // Keep real blades visible
        model.getBone("Blades").ifPresent(blades -> {
            blades.setHidden(false);
            blades.setScaleX(1f);
            blades.setScaleY(1f);
            blades.setScaleZ(1f);
            blades.markScaleAsChanged();
        });
        // Spin the propeller hub (Blades are children) around local Z (geo bone is -90° pitched)
        model.getBone("Propeller").ifPresent(prop -> {
            float angle = be.bladeAngleRad(partialTick);
            prop.setRotZ(angle);
            prop.markRotationAsChanged();
        });

        super.preRender(poseStack, be, model, bufferSource, buffer, isReRender, partialTick,
                packedLight, packedOverlay, red, green, blue, alpha);
    }

    @Override
    public RenderType getRenderType(HeliRotorBlockEntity animatable, ResourceLocation texture,
                                    @Nullable MultiBufferSource bufferSource, float partialTick) {
        return RenderType.entityCutoutNoCull(getTextureLocation(animatable));
    }

    @Override
    public boolean shouldRenderOffScreen(HeliRotorBlockEntity be) {
        return false;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }

    public static class HeliRotorGeoModel extends GeoModel<HeliRotorBlockEntity> {
        @Override
        public ResourceLocation getModelResource(HeliRotorBlockEntity be) {
            return be.kind().geoModel();
        }

        @Override
        public ResourceLocation getTextureResource(HeliRotorBlockEntity be) {
            return be.kind().geoTexture();
        }

        @Override
        public ResourceLocation getAnimationResource(HeliRotorBlockEntity be) {
            return be.kind().geoAnimation();
        }
    }
}
