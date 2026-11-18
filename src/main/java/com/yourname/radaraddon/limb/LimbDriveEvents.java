package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** LIMB-5: the walkers' drivers each server tick (LimbDrive#tick); none after the server stops. Top-level class. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LimbDriveEvents {
	private LimbDriveEvents() {}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent e) {
		if (e.phase == TickEvent.Phase.END && e.getServer() != null) {
			LimbDrive.tick(e.getServer());
		}
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent e) {
		LimbDrive.clear();
	}
}
