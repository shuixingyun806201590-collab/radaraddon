package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.screen.ArenaMatchScreen;
import com.yourname.radaraddon.client.screen.ArenaSpectateScreen;
import com.yourname.radaraddon.network.ArenaActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ArenaClientEvents {

    private ArenaClientEvents() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        while (KeyBindings.ARENA_HUD.consumeClick()) {
            if (mc.screen instanceof ArenaMatchScreen || mc.screen instanceof ArenaSpectateScreen) {
                mc.setScreen(null);
            } else {
                RadarAddonNetwork.INSTANCE.sendToServer(
                        new ArenaActionPacket(ArenaActionPacket.Action.OPEN_MATCH_HUD, null));
            }
        }
    }

    @SubscribeEvent
    public static void onOverlay(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) return;
        ArenaMatchClient.renderOverlay(event.getGuiGraphics(), event.getPartialTick());
    }
}
