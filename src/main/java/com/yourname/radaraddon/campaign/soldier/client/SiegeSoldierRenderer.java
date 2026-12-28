package com.yourname.radaraddon.campaign.soldier.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.client.director.DirectorClient;
import com.yourname.radaraddon.campaign.soldier.SoldierMob;
import com.yourname.radaraddon.campaign.soldier.SoldierSide;
import com.yourname.radaraddon.campaign.soldier.SoldierKind;
import com.yourname.radaraddon.campaign.soldier.SoldierLod;
import com.yourname.radaraddon.campaign.soldier.SoldierBlend;
import com.yourname.radaraddon.campaign.soldier.SoldierPose;
import com.yourname.radaraddon.campaign.soldier.SoldierGrenadePose;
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
 * <p>
 * SOLDIER-4A: the new poses (SoldierPose SIGNAL..DOWNED) are drawn from their own models only when those exist (SOLDIER-4F);
 * otherwise the fallback pose's model, laid flat for PRONE / DOWNED (about the collision box's horizontal centre, lowest point on
 * the ground; the collision box itself is unchanged) and lowered for CROUCH. Call-outs: the translated line above the head,
 * within 32 blocks, drawn in normal mode (hidden by walls).
 */
public final class SiegeSoldierRenderer extends EntityRenderer<SoldierMob> {
    /** Soldier models present in the resources (set on each resource reload). */
    static final boolean[][] AVAILABLE = new boolean[SoldierKind.COUNT][SoldierPose.LAST + 1];

    public SiegeSoldierRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0.5f;
        // built on every resource (re)load: say whether the soldier art is there, and start parsing it off the render thread
        java.util.List<String> missing = new java.util.ArrayList<>();
        java.util.List<String> holds = new java.util.ArrayList<>();
        int found = 0, extra = 0;
        for (boolean[] row : AVAILABLE) java.util.Arrays.fill(row, false);
        for (int k = 0; k < SoldierKind.COUNT; k++)
            for (int p = SoldierPose.HOLD; p <= SoldierPose.LAST; p++) {
                String id = SoldierKind.model(k, p);
                if (SoldierKind.launcher(k) && p == SoldierPose.RELOAD) continue;   // launchers show hold for reload
                boolean json = context.getResourceManager().getResource(new ResourceLocation("radaraddon", "sam_models/" + id + ".json")).isPresent();
                boolean png = context.getResourceManager().getResource(SamModels.texture(id)).isPresent();
                // SOLDIER-ANIM2: with the rig on, only each kind's hold is parsed ahead (the fallback while a kind's rig parses), and
                // after the reload's model reset (SoldierRigRenderer.reload); off: as before
                if (json && png) { AVAILABLE[k][p] = true; if (!SoldierRigRenderer.ON) SamModels.ready(id); else if (p == SoldierPose.HOLD) holds.add(id); if (p <= SoldierPose.RELOAD) found++; else extra++; }
                // SOLDIER-4A: a new pose without art is not an error (drawn as its fallback) and is never loaded
                else if (p <= SoldierPose.RELOAD) missing.add(id + (json ? "" : " json") + (png ? "" : " png"));
            }
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[Siege] soldier renderer: {} new-pose models present (others drawn as fallback poses)", extra);
        SoldierRigRenderer.reload(context.getResourceManager(), holds);
        SoldierGrenadeRenderer.reload();
        SoldierWardrobe.reload(context.getResourceManager());
        if (missing.isEmpty()) com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[Siege] soldier renderer ready: {} soldier models found, parsing in the background", found);
        else com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[Siege] soldier renderer: {} models found, MISSING {} - those soldiers will not show", found, missing);
    }

    @Override
    public ResourceLocation getTextureLocation(SoldierMob soldier) {
        return SamModels.texture(SoldierKind.model(soldier.kind(), SoldierPose.HOLD));
    }

    /** SoldierMob owns the distance test, vanilla owns frustum culling. */
    @Override
    public boolean shouldRender(SoldierMob soldier, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
        // EntityRenderer bypasses RenderLivingEvent. Cull only the live UUID replaced in this replay frame.
        return !DirectorClient.hideLive(soldier) && super.shouldRender(soldier, frustum, x, y, z);
    }

    /** SOLDIER-4A: the current call-out above the head (32 blocks, normal mode: walls hide it). */
    private void shout(SoldierMob soldier, PoseStack pose, MultiBufferSource buffers, int light) {
        if (DirectorClient.mainExportView()) return;
        int code = soldier.shoutCode();
        if (!com.yourname.radaraddon.campaign.soldier.SoldierShout.showing(code, soldier.level().getGameTime())) return;
        if (entityRenderDispatcher.distanceToSqr(soldier) > com.yourname.radaraddon.campaign.soldier.SoldierShout.RANGE * com.yourname.radaraddon.campaign.soldier.SoldierShout.RANGE) return;
        net.minecraft.network.chat.Component text = net.minecraft.network.chat.Component.translatable(
                com.yourname.radaraddon.campaign.soldier.SoldierShout.key(com.yourname.radaraddon.campaign.soldier.SoldierShout.line(code)));
        pose.pushPose();
        pose.translate(0, soldier.getBbHeight() + 0.35, 0);
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        pose.scale(-0.025f, -0.025f, 0.025f);
        net.minecraft.client.gui.Font font = getFont();
        float x = -font.width(text) / 2f;
        int bg = (int) (net.minecraft.client.Minecraft.getInstance().options.getBackgroundOpacity(0.25f) * 255f) << 24;
        font.drawInBatch(text, x, 0, 0xFFFFFFFF, false, pose.last().pose(), buffers, net.minecraft.client.gui.Font.DisplayMode.NORMAL, bg, light);
        pose.popPose();
    }

    private static final ResourceLocation STRIPES=new ResourceLocation("minecraft","textures/block/yellow_wool.png");

    /** Reuse the final interpolated pose, including stride, crouch and fall, without sampling another clip. */
    private static final ResourceLocation PARA_SKIN = new ResourceLocation("radaraddon","textures/entity/paratrooper.png");

    static boolean para(SoldierMob s) {
        return s instanceof com.yourname.radaraddon.campaign.soldier.FriendlySoldier f && f.paratrooper();
    }

    static void uniform(SoldierMob s,boolean rig,float[] frame,int level,PoseStack pose,MultiBufferSource buffers,int light,int overlay,boolean masked) {
        if(frame==null || level>=2 || !(s.grenadier() || para(s)))return;
        String id=rig?"soldier_grenadier_uniform_rig":"soldier_grenadier_uniform";
        if(para(s))id=rig?"soldier_para_uniform_rig":"soldier_para_uniform";
        if(SamModels.ready(id) && SamModels.soldierNodes(id)*9==frame.length)
            SamModels.drawSoldierRig(id,frame,level,SoldierLod.EDGE,pose,buffers,light,overlay,para(s)?PARA_SKIN:STRIPES,masked);
    }

    /**
     * SOLDIER-4D2a: a blue "friend" mark above a player's soldier (32 blocks, normal mode: walls hide it), above a call-out when
     * one shows - until the friendly look comes with SOLDIER-4F.
     */
    private void friendlyTag(SoldierMob soldier, PoseStack pose, MultiBufferSource buffers, int light) {
        if (DirectorClient.mainExportView()) return;
        if (entityRenderDispatcher.distanceToSqr(soldier) > com.yourname.radaraddon.campaign.soldier.SoldierShout.RANGE * com.yourname.radaraddon.campaign.soldier.SoldierShout.RANGE) return;
        boolean shouting = com.yourname.radaraddon.campaign.soldier.SoldierShout.showing(soldier.shoutCode(), soldier.level().getGameTime());
        net.minecraft.network.chat.Component text = net.minecraft.network.chat.Component.translatable(para(soldier)?"entity.radaraddon.paratrooper":"radaraddon.soldier.friendly_tag");
        pose.pushPose();
        pose.translate(0, soldier.getBbHeight() + (shouting ? 0.65 : 0.35), 0);
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        pose.scale(-0.025f, -0.025f, 0.025f);
        net.minecraft.client.gui.Font font = getFont();
        float x = -font.width(text) / 2f;
        int bg = (int) (net.minecraft.client.Minecraft.getInstance().options.getBackgroundOpacity(0.25f) * 255f) << 24;
        font.drawInBatch(text, x, 0, 0xFF55AAFF, false, pose.last().pose(), buffers, net.minecraft.client.gui.Font.DisplayMode.NORMAL, bg, light);
        pose.popPose();
    }

    @Override
    protected boolean shouldShowName(SoldierMob soldier) {
        if (soldier instanceof com.yourname.radaraddon.campaign.soldier.FriendlySoldier
                && soldier.isCustomNameVisible() && soldier.hasCustomName()
                && "前线友军".equals(soldier.getCustomName().getString())
                && entityRenderDispatcher.distanceToSqr(soldier) <= 18*18) return true;
        if (soldier.hasCustomName())
            return entityRenderDispatcher.crosshairPickEntity == soldier
                && entityRenderDispatcher.distanceToSqr(soldier) <= 32*32;
        return super.shouldShowName(soldier);
    }

    @Override
    public void render(SoldierMob soldier, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        long start = com.yourname.radaraddon.debug.CombatPerfProbe.start();
        try {
            renderBody(soldier,yaw,partial,pose,buffers,light);
        } finally {
            if(start!=0){
                com.yourname.radaraddon.debug.CombatPerfProbe.count(com.yourname.radaraddon.debug.CombatPerfProbe.SOLDIERS);
                com.yourname.radaraddon.debug.CombatPerfProbe.end(com.yourname.radaraddon.debug.CombatPerfProbe.SOLDIER_NS,start);
            }
        }
    }

    private void renderBody(SoldierMob soldier, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        int kind = soldier.kind();
        float since = soldier.tickCount - soldier.clientChanged() + partial;
        int want = soldier.clientPose(), before = soldier.clientBefore();
        boolean grenade = SoldierGrenadeRenderer.active(soldier) && SoldierGrenadeRenderer.ready(false);
        if (grenade) want = SoldierPose.THROW;
        boolean own = AVAILABLE[SoldierKind.clamp(kind)][SoldierPose.clamp(want)];
        int drawPose = own ? want : SoldierPose.fallback(want);
        boolean still = soldier.walkAnimation.speed() < 0.01f;
        float[] f = SoldierPose.frame(drawPose, own ? before : SoldierPose.fallback(before), since, soldier.tickCount + partial,
                soldier.walkAnimation.position(partial), still);
        int level = SoldierLod.level(entityRenderDispatcher.distanceToSqr(soldier));
        // SOLDIER-4A-S: frame gap (-1: first frame of this entity object, or a hitch - targets drawn as they are, no blend)
        float age = soldier.tickCount + partial;
        float dt = SoldierBlend.clampDt(age, soldier.lastAge);
        soldier.lastAge = age;
        soldier.lastDt = dt;
        boolean first = dt < 0;
        // the model drawn this frame: this frame's clip, or hold while it is still parsing (or failed) - so a parse never freezes
        String target = SoldierKind.model(kind, (int) f[0]), hold = SoldierKind.model(kind, SoldierPose.HOLD);
        if (grenade) target = hold;   // the new file carries tracks only; mesh and texture remain the original rifle's
        boolean ready = SamModels.ready(target);
        String id = ready ? target : hold;
        float tick = ready ? f[1] : SoldierPose.mod(age, SoldierPose.HOLD_LOOP);
        if (grenade) tick = SoldierGrenadePose.clipTick(soldier.grenadeThrowAge(partial));
        String drawKey = grenade ? SoldierGrenadeRenderer.LEGACY : id;
        int nodes = SamModels.soldierNodes(id);
        if (nodes > 0 && (soldier.blendLast == null || soldier.blendLast.length != nodes * 9)) {
            soldier.blendLast = new float[nodes * 9];
            soldier.blendFrom = null;
            soldier.blendModel = null;
            first = true;
            soldier.lastDt = -1;   // drawn as a first frame (the harness leaves it out)
        }
        // a new blend from what was last drawn: another model, or a pose change (the same model's clip may restart)
        if (!first && soldier.blendModel != null && (!drawKey.equals(soldier.blendModel) || soldier.clientChanged() != soldier.blendChanged)) {
            soldier.blendFrom = soldier.blendLast.clone();
            soldier.blendAt = age;
        }
        if (first) soldier.blendFrom = null;
        float w = soldier.blendFrom == null ? 1f : SoldierBlend.weight(age - soldier.blendAt);
        if (w >= 1f) soldier.blendFrom = null;
        // drawn body yaw: follows the entity's at most YAW_MAX a tick (the entity's own yaw, hit box and call-out are untouched)
        float bodyNow = Mth.rotLerp(partial, soldier.yBodyRotO, soldier.yBodyRot);
        soldier.drawYaw = first ? bodyNow : SoldierBlend.approachYaw(soldier.drawYaw, bodyNow, dt, SoldierBlend.YAW_MAX, SoldierBlend.YAW_TAU);
        boolean flatOn = !own && SoldierPose.flat(want), crouchOn = !own && want == SoldierPose.CROUCH;
        soldier.drawFlat = grenade ? first ? 0 : Math.max(0, soldier.drawFlat - Math.max(0, dt) / SoldierGrenadePose.DRAW)
                : first ? (flatOn ? 1f : 0f) : SoldierBlend.amount(soldier.drawFlat, flatOn, dt, SoldierBlend.FLAT_DOWN, SoldierBlend.FLAT_UP);
        soldier.drawCrouch = first ? (crouchOn ? 1f : 0f) : SoldierBlend.amount(soldier.drawCrouch, crouchOn, dt, SoldierBlend.CROUCH_DOWN, SoldierBlend.CROUCH_UP);
        float kick = grenade || soldier.drawFlat > 0 || soldier.deathTime > 0 ? 0f : SoldierBlend.kick(age - soldier.clientShotAt, soldier.clientKickFrom);
        soldier.drawKick = kick;
        // SOLDIER-ANIM2 (on unless -Dradaraddon.soldier.rig=false): the layered rig draws every pose of a kind once its clips are
        // parsed; else the path below, unchanged
        if (SoldierRigRenderer.render(soldier, partial, age, dt, kick, level, pose, buffers, light, LivingEntityRenderer.getOverlayCoords(soldier, 0f))) {
            shout(soldier, pose, buffers, light);
            if (soldier.side() == SoldierSide.FRIENDLY) friendlyTag(soldier, pose, buffers, light);
            super.render(soldier, yaw, partial, pose, buffers, light);
            return;
        }
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180f - soldier.drawYaw));
        if (soldier.deathTime > 0) {
            float d = Mth.sqrt((soldier.deathTime + partial - 1f) / 20f * 1.6f);
            pose.mulPose(Axis.ZP.rotationDegrees(Math.min(1f, d) * 90f));
        }
        if (kick > 0) {
            // recoil: the whole model rocks back about the feet (the art faces -Z: back is +Z)
            pose.translate(0, 0, 0.04f * kick);
            pose.mulPose(Axis.XP.rotationDegrees(4f * kick));
        }
        if (soldier.drawFlat > 0) {
            // fallback prone: lay the standing model face down, centred on the collision box; lifted by the body's front depth
            // (head front about 0.375 ahead of the feet) so the body rests on the ground; the held weapon reaches further and dips
            // into it - the real prone art (SOLDIER-4F) fixes that. SOLDIER-4A-S: eased in (12 ticks) and out (8 ticks)
            pose.translate(0, 0.4f * soldier.drawFlat, 0.95f * soldier.drawFlat);
            pose.mulPose(Axis.XP.rotationDegrees(-90f * soldier.drawFlat));
        }
        if (soldier.drawCrouch > 0) pose.scale(1f, 1f - 0.2f * soldier.drawCrouch * (1f - soldier.drawFlat), 1f);
        int overlay = LivingEntityRenderer.getOverlayCoords(soldier, 0f);
        // the soldier-only SamModels path (one binary search per track, LOD) with the SOLDIER-4A-S blend; a pose still parsing
        // shows hold meanwhile (chosen above; the second call only covers a model dropped between ready() and the draw)
        boolean grenadeDrawn = grenade && soldier.blendLast != null
                && SamModels.soldierNodes(SoldierGrenadeRenderer.LEGACY) * 9 == soldier.blendLast.length
                && SamModels.sampleSoldier(SoldierGrenadeRenderer.LEGACY, tick, soldier.blendLast);
        boolean masked = SoldierWardrobe.masked(soldier, grenadeDrawn ? hold : id, soldier.blendLast);
        boolean drawn, suited=false;
        if (grenadeDrawn) {
            SoldierGrenadePose.blend(soldier.blendFrom, w, soldier.blendLast);
            if (SoldierWardrobe.suit(soldier)!=null)
                suited=SoldierWardrobe.drawSuit(soldier,hold,SamModels.soldierNode(hold,"weapon"),soldier.blendLast,level,pose,buffers,light,overlay,masked);
            drawn = suited || SamModels.drawSoldierRig(hold, soldier.blendLast, level, SoldierLod.EDGE, pose, buffers, light, overlay, masked);
        } else {
            if (SoldierWardrobe.suit(soldier)!=null && soldier.blendLast!=null && SamModels.sampleSoldier(id,tick,soldier.blendLast)) {
                SoldierGrenadePose.blend(soldier.blendFrom,w,soldier.blendLast);
                suited=SoldierWardrobe.drawSuit(soldier,id,SamModels.soldierNode(id,"weapon"),soldier.blendLast,level,pose,buffers,light,overlay,masked);
            }
            drawn = suited || SamModels.rawSoldierBlend(id, tick, soldier.blendFrom, w, soldier.blendLast, level, SoldierLod.EDGE, pose, buffers, light, overlay, masked);
        }
        if (!drawn) {
            id = hold;
            drawKey = hold;
            grenadeDrawn = false;
            masked = SoldierWardrobe.masked(soldier, hold, soldier.blendLast);
            drawn = SamModels.rawSoldierBlend(hold, SoldierPose.mod(age, SoldierPose.HOLD_LOOP), soldier.blendFrom, w, soldier.blendLast, level, SoldierLod.EDGE, pose, buffers, light, overlay, masked);
        }
        if (drawn && !suited) uniform(soldier,false,soldier.blendLast,level,pose,buffers,light,overlay,masked);
        if (drawn && masked) SoldierWardrobe.mask(grenadeDrawn ? hold : id,soldier.blendLast,level,pose,buffers,light,overlay);
        if (drawn) SoldierGrenadeRenderer.draw(soldier, id, soldier.blendLast, grenadeDrawn, partial, level, pose, buffers, light, overlay);
        if (drawn && soldier.blendLast != null) soldier.blendModel = drawKey;   // a blend starts only from something actually drawn
        soldier.blendChanged = soldier.clientChanged();
        pose.popPose();
        shout(soldier, pose, buffers, light);
        if (soldier.side() == SoldierSide.FRIENDLY) friendlyTag(soldier, pose, buffers, light);
        super.render(soldier, yaw, partial, pose, buffers, light);
    }
}

