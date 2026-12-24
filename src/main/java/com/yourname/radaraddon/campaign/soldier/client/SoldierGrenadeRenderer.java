package com.yourname.radaraddon.campaign.soldier.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.campaign.soldier.SoldierGrenadePose;
import com.yourname.radaraddon.campaign.soldier.SoldierContent;
import com.yourname.radaraddon.campaign.soldier.SoldierMob;
import com.yourname.radaraddon.campaign.soldier.SoldierRigPlan;
import com.yourname.radaraddon.fleet.client.SamModels;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Rifle grenade tracks and the actual item model, attached to the final animated body or hand in both rendering paths. */
final class SoldierGrenadeRenderer {
    static final String LEGACY = "soldier_rifle_grenade", RIG = "soldier_rifle_grenade_rig";
    /** A separate blend key from the smoke THROW clip; not a packet, pose ID or SoldierRigPlan index. */
    static final int RIG_BLEND_KEY = SoldierRigPlan.NAMES.length;

    private SoldierGrenadeRenderer() {}

    static boolean active(SoldierMob soldier) {
        return soldier.isAlive() && soldier.deathTime == 0 && soldier.grenadeThrowActive();
    }

    static boolean ready(boolean rig) {
        String id = rig ? RIG : LEGACY;
        return SamModels.ready(id) && SamModels.soldierNodes(id) > 0;
    }

    static void reload() {
        // Run after FleetModels.reset, including with -Dradaraddon.soldier.rig=false.
        Minecraft.getInstance().tell(() -> { SamModels.ready(LEGACY); SamModels.ready(RIG); });
    }

    static void draw(SoldierMob soldier, String body, float[] frame, boolean animating, float partial, int lod,
                     PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (frame == null || lod >= 2 || !soldier.isAlive() || soldier.deathTime > 0 || !soldier.hasGrenadeKit() && !soldier.smoking()) return;
        boolean action = active(soldier);
        boolean released = soldier.grenadeReleased();
        float age = soldier.grenadeThrowAge(partial);
        boolean hand = SoldierGrenadePose.inHand(action && animating, released, age);
        boolean belt = SoldierGrenadePose.onBelt(action, released, age, soldier.smoking() ? 1 : soldier.grenadesLeft());
        if (!hand && !belt) return;
        ItemStack item = soldier.smoking() ? new ItemStack(SoldierContent.SMOKE_PROP) : soldier.getOffhandItem();
        if (item.isEmpty()) return;
        pose.pushPose();
        if (SamModels.attachSoldier(body, hand ? "left_forearm" : "body", frame, pose)) {
            // The two anchors coincide at tick DRAW; no pop from the belt to the palm.
            if (hand) pose.translate(.375, .78, -.22);   // outside the palm rather than inside the forearm mesh
            else pose.translate(.38, .93, -.21);
            pose.scale(.5f, .5f, .5f);
            // NONE preserves the authored hand scale.
            Minecraft.getInstance().getItemRenderer().renderStatic(item, ItemDisplayContext.NONE, light, overlay,
                    pose, buffers, soldier.level(), soldier.getId());
        }
        pose.popPose();
    }
}
