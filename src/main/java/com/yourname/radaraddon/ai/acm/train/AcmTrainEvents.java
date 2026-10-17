package com.yourname.radaraddon.ai.acm.train;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.acm.AcmGenomes;
import com.yourname.radaraddon.ai.acm.AcmTierBook;
import com.yourname.radaraddon.ai.acm.AcmTierFiles;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Server lifecycle for ACM tiers / training: load tiers.json (world &gt; jar) on start; on stop pause + persist a
 * running training, drop the in-memory aggression override, per-ship genome assignments and the tier book.
 * Top-level class, no inner types.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AcmTrainEvents {

	private AcmTrainEvents() {
	}

	@SubscribeEvent
	public static void onStarted(ServerStartedEvent event) {
		AcmTierFiles.reload(event.getServer());
	}

	@SubscribeEvent
	public static void onStopping(ServerStoppingEvent event) {
		AcmTrainer.onServerStopping();
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		AcmTrainer.clearSession();
		AcmGenomes.clearAll();
		AcmTierBook.install(null);
	}
}
