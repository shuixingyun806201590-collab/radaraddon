package com.yourname.radaraddon.campaign.soldier.client;

import com.mojang.math.Axis;
import com.yourname.radaraddon.campaign.soldier.SoldierThrowableItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** First-person grip, draw, hold, release and follow-through, mirrored for the off hand. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class PlayerGrenadeHands {
    private PlayerGrenadeHands() {}
    @SubscribeEvent public static void render(RenderHandEvent event) {
        var mc = Minecraft.getInstance();
        var player = mc.player;
        var item = event.getItemStack();
        if (player == null || !(item.getItem() instanceof SoldierThrowableItem)
                || !(mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer skin)) return;
        var pose = event.getPoseStack();
        var buffers = event.getMultiBufferSource();
        boolean right = (event.getHand() == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT);
        int side = right ? 1 : -1;
        boolean drawing = player.isUsingItem() && player.getUsedItemHand() == event.getHand();
        float t = drawing ? Mth.clamp((player.getTicksUsingItem()+event.getPartialTick())/18f,0,1) : 0;
        float draw = t*t*(3-2*t);
        float follow = !drawing ? Mth.sin((float)Math.PI*event.getSwingProgress()) : 0;
        float tuck = Mth.sin((float)Math.PI * t);
        boolean released = !drawing && player.getCooldowns().isOnCooldown(item.getItem());
        event.setCanceled(true);
        pose.pushPose();
        try {
            pose.translate(side*(.31 + .11*draw - .08*tuck - .13*follow),
                    -.27 + .24*draw + .08*tuck + .16*follow - .5*event.getEquipProgress(),
                    -.65 + .16*draw - .24*follow);
            pose.mulPose(Axis.ZP.rotationDegrees(side*(8 - draw*34 + 17*tuck)));
            pose.pushPose();
            pose.mulPose(Axis.XP.rotationDegrees(-109 - draw*22 + 20*follow));
            pose.translate(side*.3125, -.66, 0);
            if (!player.isInvisible()) {
                if (right) skin.renderRightHand(pose, buffers, event.getPackedLight(), player);
                else skin.renderLeftHand(pose, buffers, event.getPackedLight(), player);
            }
            pose.popPose();
            if (!released) {
                pose.translate(0, .09, -.075);
                pose.mulPose(Axis.YP.rotationDegrees(side * (25 - 35*tuck)));
                pose.mulPose(Axis.XP.rotationDegrees(-15 + draw*40));
                pose.scale(.47f, .47f, .47f);
                mc.getItemRenderer().renderStatic(item, ItemDisplayContext.NONE, event.getPackedLight(),
                        OverlayTexture.NO_OVERLAY, pose, buffers, player.level(), player.getId());
            }
        } finally { pose.popPose(); }
    }
}
