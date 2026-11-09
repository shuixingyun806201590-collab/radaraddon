package com.yourname.radaraddon.campaign.soldier.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.campaign.soldier.SiegeSoldier;
import com.yourname.radaraddon.campaign.soldier.SoldierKind;
import com.yourname.radaraddon.campaign.soldier.SoldierLod;
import com.yourname.radaraddon.campaign.soldier.SoldierPose;
import com.yourname.radaraddon.fleet.client.SamModels;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * PL-016 S8: draws a campaign soldier with GPT's delivered art (art/soldier-20261106, copied verbatim): one SamModels model per
 * kind and pose (soldier_<kind>_<hold|walk|aim|reload>, the weapon baked in on its own track, so no held item is drawn on top),
 * the clip tick from SoldierPose.frame (raise / shouldered / lower, reload once, hold and walk loops; walk follows the feet).
 * The art faces -Z with its origin at the feet in blocks: one yaw turn (180 - body yaw), no flip, scale once (1). The models are
 * parsed off the render thread the first time a kind is seen (skipped only until its hold model is in; a pose still parsing
 * shows hold). Vanilla death tilt and
 * hurt tint. Client only (entity renderer, no Flywheel). Top-level class.
 */
public final class SiegeSoldierRenderer extends EntityRenderer<SiegeSoldier> {
    public SiegeSoldierRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0.5f;
        // built on every resource (re)load: say whether the soldier art is there, and start parsing it off the render thread
        java.util.List<String> missing = new java.util.ArrayList<>();
        int found = 0;
        for (int k = 0; k < SoldierKind.COUNT; k++)
            for (int p = SoldierPose.HOLD; p <= SoldierPose.RELOAD; p++) {
                String id = SoldierKind.model(k, p);
                if (SoldierKind.launcher(k) && p == SoldierPose.RELOAD) continue;   // launchers show hold for reload
                boolean json = context.getResourceManager().getResource(new ResourceLocation("radaraddon", "sam_models/" + id + ".json")).isPresent();
                boolean png = context.getResourceManager().getResource(SamModels.texture(id)).isPresent();
                if (json && png) { found++; SamModels.ready(id); } else missing.add(id + (json ? "" : " json") + (png ? "" : " png"));
            }
        if (missing.isEmpty()) com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[Siege] soldier renderer ready: {} soldier models found, parsing in the background", found);
        else com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[Siege] soldier renderer: {} models found, MISSING {} - those soldiers will not show", found, missing);
    }

    @Override
    public ResourceLocation getTextureLocation(SiegeSoldier soldier) {
        return SamModels.texture(SoldierKind.model(soldier.kind(), SoldierPose.HOLD));
    }

    /** Not drawn past SoldierLod.MAX (vanilla's own cut for a body this size is about 67 blocks). */
    @Override
    public boolean shouldRender(SiegeSoldier soldier, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
        return SoldierLod.drawn(soldier.distanceToSqr(x, y, z)) && super.shouldRender(soldier, frustum, x, y, z);
    }

    @Override
    public void render(SiegeSoldier soldier, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        int kind = soldier.kind();
        float since = soldier.tickCount - soldier.clientChanged() + partial;
        float[] f = SoldierPose.frame(soldier.clientPose(), soldier.clientBefore(), since, soldier.tickCount + partial,
                soldier.walkAnimation.position(partial));
        int level = SoldierLod.level(entityRenderDispatcher.distanceToSqr(soldier));
        pose.pushPose();
        float body = Mth.rotLerp(partial, soldier.yBodyRotO, soldier.yBodyRot);
        pose.mulPose(Axis.YP.rotationDegrees(180f - body));
        if (soldier.deathTime > 0) {
            float d = Mth.sqrt((soldier.deathTime + partial - 1f) / 20f * 1.6f);
            pose.mulPose(Axis.ZP.rotationDegrees(Math.min(1f, d) * 90f));
        }
        int overlay = LivingEntityRenderer.getOverlayCoords(soldier, 0f);
        // the soldier-only SamModels path (one binary search per track, LOD); a pose still parsing shows hold meanwhile
        if (!SamModels.rawSoldier(SoldierKind.model(kind, (int) f[0]), f[1], level, SoldierLod.EDGE, pose, buffers, light, overlay))
            SamModels.rawSoldier(SoldierKind.model(kind, SoldierPose.HOLD), SoldierPose.mod(soldier.tickCount + partial, SoldierPose.HOLD_LOOP),
                    level, SoldierLod.EDGE, pose, buffers, light, overlay);
        pose.popPose();
        super.render(soldier, yaw, partial, pose, buffers, light);
    }
}
