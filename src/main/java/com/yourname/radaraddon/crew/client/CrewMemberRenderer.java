package com.yourname.radaraddon.crew.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.campaign.soldier.SoldierKind;
import com.yourname.radaraddon.campaign.soldier.SoldierLod;
import com.yourname.radaraddon.campaign.soldier.SoldierPose;
import com.yourname.radaraddon.crew.CrewMember;
import com.yourname.radaraddon.fleet.client.SamModels;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * CREW-P1: draws our crew member with the campaign soldier art (rifleman model, read only - campaign/soldier is not touched):
 * hold / walk from the vanilla walk animation, seated = hold sunk into the seat (no sitting pose in the art yet; card 7 risk).
 * Same SamModels path, LOD and distance cut as the soldier renderer. Client only. Top-level.
 */
public final class CrewMemberRenderer extends EntityRenderer<CrewMember> {
    /** How far the standing model is lowered when seated (seat top 0.5, hips about 0.9 above the feet). */
    static final float SEATED_DROP = 0.45f;

    public CrewMemberRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0.5f;
        for (int p = SoldierPose.HOLD; p <= SoldierPose.WALK; p++) SamModels.ready(SoldierKind.model(SoldierKind.RIFLE, p));
    }

    @Override
    public ResourceLocation getTextureLocation(CrewMember m) {
        return SamModels.texture(SoldierKind.model(SoldierKind.RIFLE, SoldierPose.HOLD));
    }

    @Override
    public boolean shouldRender(CrewMember m, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
        return SoldierLod.drawn(m.distanceToSqr(x, y, z)) && super.shouldRender(m, frustum, x, y, z);
    }

    @Override
    public void render(CrewMember m, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        boolean seated = m.isPassenger();
        boolean walking = !seated && m.walkAnimation.speed(partial) > 0.05f;
        int p = walking ? SoldierPose.WALK : SoldierPose.HOLD;
        float[] f = SoldierPose.frame(p, p, 1000f, m.tickCount + partial, m.walkAnimation.position(partial));
        int level = SoldierLod.level(entityRenderDispatcher.distanceToSqr(m));
        pose.pushPose();
        if (seated) pose.translate(0, -SEATED_DROP, 0);
        float body = Mth.rotLerp(partial, m.yBodyRotO, m.yBodyRot);
        pose.mulPose(Axis.YP.rotationDegrees(180f - body));
        if (m.deathTime > 0) {
            float d = Mth.sqrt((m.deathTime + partial - 1f) / 20f * 1.6f);
            pose.mulPose(Axis.ZP.rotationDegrees(Math.min(1f, d) * 90f));
        }
        int overlay = LivingEntityRenderer.getOverlayCoords(m, 0f);
        if (!SamModels.rawSoldier(SoldierKind.model(SoldierKind.RIFLE, (int) f[0]), f[1], level, SoldierLod.EDGE, pose, buffers, light, overlay))
            SamModels.rawSoldier(SoldierKind.model(SoldierKind.RIFLE, SoldierPose.HOLD), SoldierPose.mod(m.tickCount + partial, SoldierPose.HOLD_LOOP),
                    level, SoldierLod.EDGE, pose, buffers, light, overlay);
        pose.popPose();
        super.render(m, yaw, partial, pose, buffers, light);
    }
}
