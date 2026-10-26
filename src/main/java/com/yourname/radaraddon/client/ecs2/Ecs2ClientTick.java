package com.yourname.radaraddon.client.ecs2;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ecs2.Ecs2CommandPacket;
import com.yourname.radaraddon.ecs2.Ecs2Network;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Forge-bus client tick: the on-board confirm-all key. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class Ecs2ClientTick {
    private Ecs2ClientTick() {}

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        while (Ecs2Keys.CONFIRM_ALL.consumeClick()) {
            var hud = Ecs2ClientState.freshHud();
            if (mc.player == null || hud == null || hud.pending() <= 0 || Ecs2ClientState.hudConsole() == null) continue;
            Ecs2Network.sendToServer(Ecs2CommandPacket.simple(Ecs2ClientState.hudConsole(), Ecs2CommandPacket.CONFIRM_ALL));
            mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal("§eECS：已确认全部推荐拦截"), true);
        }
    }
}
