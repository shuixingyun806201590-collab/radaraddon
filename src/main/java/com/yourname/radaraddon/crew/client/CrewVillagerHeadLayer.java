package com.yourname.radaraddon.crew.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.crew.CrewMember;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;

/**
 * CREW-P1: the crew member's face is the game's own villager head (user 11-17: "用村民的脸"): the vanilla villager head + nose
 * boxes with the vanilla villager texture, read from the game at run time (nothing copied into our jar), following the crew
 * model's head pose; the helmet, goggles and headset of {@link CrewMemberModel} sit over it. Client only. Top-level.
 */
public final class CrewVillagerHeadLayer extends RenderLayer<CrewMember, CrewMemberModel> {
    static final ResourceLocation VILLAGER = new ResourceLocation("minecraft", "textures/entity/villager/villager.png");
    private final ModelPart head;

    public CrewVillagerHeadLayer(RenderLayerParent<CrewMember, CrewMemberModel> parent, ModelPart root) {
        super(parent);
        this.head = root.getChild("head");
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, CrewMember m, float limb, float limbAmount,
                       float partial, float age, float headYaw, float headPitch) {
        if (m.isInvisible()) return;
        head.copyFrom(getParentModel().head);
        head.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(VILLAGER)), light, LivingEntityRenderer.getOverlayCoords(m, 0f));
    }
}
