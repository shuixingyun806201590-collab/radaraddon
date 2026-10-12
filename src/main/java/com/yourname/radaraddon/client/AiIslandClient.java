package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.screen.AiIslandEditorScreen;
import com.yourname.radaraddon.network.AiIslandOpenPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class AiIslandClient {

	private AiIslandClient() {}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;
		while (KeyBindings.AI_ISLAND.consumeClick()) {
			if (mc.screen instanceof AiIslandEditorScreen) {
				mc.setScreen(null);
			} else if (mc.screen == null) {
				RadarAddonNetwork.sendToServer(new AiIslandOpenPacket());
			}
		}
	}
}
