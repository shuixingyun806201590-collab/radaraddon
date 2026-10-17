package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** AI 按船 id / gameTime 缓存的关服清理（集成服换存档 id 复用、gameTime 回退）。顶层类，无内部类型。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AiLifecycleEvents {

	private AiLifecycleEvents() {}

	/** Before the final save: ACM-limited turn rates go back to the airframe's own, so no save keeps the limit. */
	@SubscribeEvent
	public static void onStopping(ServerStoppingEvent event) {
		com.yourname.radaraddon.ai.acm.AcmPilot.restoreAll();
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		com.yourname.radaraddon.ai.acm.AcmPilot.clearSession();
		BvrAirGhost.clearAll();
		AiMissileShip.clearAll();
		com.yourname.radaraddon.munitions.AiCombatMass.clearAll();
		com.yourname.radaraddon.deadlystrike.DsJointSense.clear();
	}
}
