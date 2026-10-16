package com.yourname.radaraddon.bread;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 面包延时任务队列的生命周期。没有内部类。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BreadServerWorkLifecycle {

	private BreadServerWorkLifecycle() {}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		MianbaosModernwarfareMod.clearServerWork();
	}
}
