package com.yourname.radaraddon.client;

import com.yourname.radaraddon.cannon.CannonScopeInteract;
import com.yourname.radaraddon.network.FlipCannonScopeSidePacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RequestEnterCannonScopePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * 空手右键进镜；扳手右键切换左右。Create 炮身交互多数走不到 EntityInteract。
 */
@OnlyIn(Dist.CLIENT)
public final class CannonScopeEnterClient {

    private CannonScopeEnterClient() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onUseClick(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) return;
        if (CannonScopeClientController.isActive) return;
        if (mc.player.isShiftKeyDown()) return;

        BlockPos mount = CannonScopeInteract.findLookedScopeMount(mc.level, mc.player);
        if (mount == null) return;

        var held = mc.player.getMainHandItem();
        if (CannonScopeInteract.isCreateWrench(held)) {
            event.setCanceled(true);
            event.setSwingHand(true);
            RadarAddonNetwork.sendToServer(new FlipCannonScopeSidePacket(mount));
            return;
        }

        if (!held.isEmpty()) return;

        event.setCanceled(true);
        event.setSwingHand(true);
        RadarAddonNetwork.sendToServer(new RequestEnterCannonScopePacket(mount));
    }
}
