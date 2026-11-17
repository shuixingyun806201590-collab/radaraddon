package com.yourname.radaraddon.crew.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.crew.CrewMember;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;

/**
 * CREW-P1: draws our crew member with its own model ({@link CrewMemberModel}) and art, the face being the game's villager head
 * ({@link CrewVillagerHeadLayer}). Walking, head look, hurt flash and the
 * death fall come from the vanilla humanoid renderer; seated uses the vanilla riding pose (thighs forward, arms out to the
 * controls). Client only. Top-level.
 */
public final class CrewMemberRenderer extends HumanoidMobRenderer<CrewMember, CrewMemberModel> {
    static final ResourceLocation TEXTURE = new ResourceLocation("radaraddon", "textures/entity/crew_member.png");
    /**
     * Seated, the rider's feet are 0.5 above the seat block (seat entity 0.35 + ride offset 0.15), the cushion top is 6/16 and
     * the riding pose keeps the hips 0.75 above the feet: lowered 0.85 the hips rest on the cushion.
     */
    static final float SEATED_DROP = 0.85f;

    public CrewMemberRenderer(EntityRendererProvider.Context context) {
        super(context, new CrewMemberModel(context.bakeLayer(CrewMemberModel.LAYER)), 0.5f);
        addLayer(new CrewVillagerHeadLayer(this, context.bakeLayer(CrewMemberModel.VILLAGER_HEAD)));
    }

    @Override
    public ResourceLocation getTextureLocation(CrewMember m) {
        return TEXTURE;
    }

    /** CREW-P1c: the body leans in towards the hull while climbing (forward = negative about the body's X axis, at the feet). */
    @Override
    protected void setupRotations(CrewMember m, PoseStack pose, float age, float yaw, float partial) {
        super.setupRotations(m, pose, age, yaw, partial);
        if (m.isPassenger()) return;
        byte a = m.routeAct();
        float lean = a == com.yourname.radaraddon.crew.CrewMoves.P_PULL ? -22F
                : a == com.yourname.radaraddon.crew.CrewMoves.P_REACH || a == com.yourname.radaraddon.crew.CrewMoves.P_STEP
                  || a == com.yourname.radaraddon.crew.CrewMoves.P_REACH_R ? -10F
                : a == com.yourname.radaraddon.crew.CrewMoves.P_CROUCH || a == com.yourname.radaraddon.crew.CrewMoves.P_LAND ? -18F
                : a == com.yourname.radaraddon.crew.CrewMoves.P_RISE ? -8F : 0F;
        lean = CrewPoseBlend.of(m).lean(lean, m.tickCount + partial);    // P1c: eased from the pose before
        if (lean != 0F) pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(lean));
    }

    @Override
    public void render(CrewMember m, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        if (!(m.getVehicle() instanceof com.yourname.radaraddon.crew.CrewSeatEntity)) {   // boats / carts: vanilla height
            // CREW-P1b 3.6: kneeling / sitting on a hatch rim draw the body lower than the standing feet
            byte a = m.routeAct();
            float drop = m.isPassenger() ? 0F : a == com.yourname.radaraddon.crew.CrewMoves.P_KNEEL ? 0.4F
                    : a == com.yourname.radaraddon.crew.CrewMoves.P_RIM_SIT ? 0.2F
                    : a == com.yourname.radaraddon.crew.CrewMoves.P_CROUCH ? 0.3F
                    : a == com.yourname.radaraddon.crew.CrewMoves.P_LAND ? 0.45F
                    : a == com.yourname.radaraddon.crew.CrewMoves.P_RISE ? 0.2F : 0F;
            CrewPoseBlend b = CrewPoseBlend.of(m);
            if (!m.isPassenger()) {
                b.frame(a, m.tickCount + partial);
                drop = b.drop(drop, m.tickCount + partial);
            }
            pose.pushPose();
            pose.translate(0, -drop, 0);
            super.render(m, yaw, partial, pose, buffers, light);
            pose.popPose();
            return;
        }
        pose.pushPose();
        pose.translate(0, -SEATED_DROP, 0);
        super.render(m, yaw, partial, pose, buffers, light);
        pose.popPose();
    }
}
