package com.yourname.radaraddon.fleet.client;

import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** F3+T / resource pack change: the fleet icon atlas is re-baked from the reloaded models. Top-level class. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class FleetIconReload implements ResourceManagerReloadListener {

	@SubscribeEvent
	public static void register(RegisterClientReloadListenersEvent event) {
		event.registerReloadListener(new FleetIconReload());
	}

	@Override
	public void onResourceManagerReload(ResourceManager resources) {
		FleetIconCache.invalidate();
	}
}
