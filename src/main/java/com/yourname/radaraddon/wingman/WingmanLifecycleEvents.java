package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 僚机静态索引的下线 / 关服清理（集成服换存档时静态表会被带过去）。顶层类，无内部类型。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WingmanLifecycleEvents {

	private WingmanLifecycleEvents() {}

	@SubscribeEvent
	public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
		WingmanPilotIndex.clear(event.getEntity().getUUID());
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		WingmanPilotIndex.clearAll();
		DroneStationIndex.clearAll();
		WingmanRackIndex.clearAll();
		WingmanContactRegistry.clearAll();
	}
}
