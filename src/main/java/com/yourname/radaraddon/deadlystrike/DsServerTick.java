package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiMissileShip;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 致命打击服务端心跳。顶层类，无内部 record。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DsServerTick {

	private DsServerTick() {
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onJoin(EntityJoinLevelEvent event) {
		Entity e = event.getEntity();
		if (e == null || e.level().isClientSide) {
			return;
		}
		DsLaunchContext.stampIfPending(e);
	}

	@SubscribeEvent
	public static void onLevelTick(TickEvent.LevelTickEvent event) {
		if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) {
			return;
		}
		try {
			AiMissileShip.tickLevel(level);
			DsShipBrain.tickLevel(level);
			DsRtbRefresh.tick(level);
		} catch (Throwable t) {
			if (level.getGameTime() % 80L == 0L) {
				// #region agent log
				com.yourname.radaraddon.ai.AiMissileDbg.log("B", "DsServerTick.java:tick", "throw",
						"{\"err\":\"" + com.yourname.radaraddon.ai.AiMissileDbg.esc(String.valueOf(t)) + "\"}");
				// #endregion
			}
		}
	}
}
