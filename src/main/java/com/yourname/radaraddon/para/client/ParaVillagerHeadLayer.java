package com.yourname.radaraddon.para.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.para.ParatrooperEntity;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;

/**
 * PA-1: the paratrooper's face is the game's own villager head + nose with the vanilla villager texture (read from the game at
 * run time, nothing copied), following the model's head pose; the helmet of {@link ParatrooperModel} sits over it. Client
 * only. Top-level.
 */
public final class ParaVillagerHeadLayer extends RenderLayer<ParatrooperEntity, ParatrooperModel> {
    static final ResourceLocation VILLAGER = new ResourceLocation("minecraft", "textures/entity/villager/villager.png");
    private final ModelPart head;

    public ParaVillagerHeadLayer(RenderLayerParent<ParatrooperEntity, ParatrooperModel> parent, ModelPart root) {
        super(parent);
        this.head = root.getChild("head");
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, ParatrooperEntity t, float limb, float limbAmount,
                       float partial, float age, float headYaw, float headPitch) {
        if (t.isInvisible()) return;
        head.copyFrom(getParentModel().head);
        head.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(VILLAGER)), light, LivingEntityRenderer.getOverlayCoords(t, 0f));
    }
}
