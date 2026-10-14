package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.combat.ShipLostEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 队友或目标消失时放掉预约。停服和卸载维度时清空。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TacticalEvents {
	private TacticalEvents() {
	}

	@SubscribeEvent
	public static void onLost(ShipLostEvent event) {
		if (event == null || event.level == null || event.targetShipId <= 0L) return;
		WingReassign.onLost(TacticalWing.world(event.level), event.targetShipId);
	}

	@SubscribeEvent
	public static void onUnload(LevelEvent.Unload event) {
		if (event.getLevel() instanceof ServerLevel level) TacticalWing.clearWorld(level);
	}

	@SubscribeEvent
	public static void onStop(ServerStoppedEvent event) {
		TacticalWing.clearAll();
	}
}
