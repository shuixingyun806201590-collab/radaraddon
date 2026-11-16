package com.yourname.radaraddon.airc.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.airc.game.AircWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** AIRC-3 / AIRC-4: the client's own copy of the air chambers (from the ship blocks it has), and the masking of the sea in dry cabins. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AircClientEvents {
	private static boolean failed;

	private AircClientEvents() {
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent e) {
		if (failed || e.phase != TickEvent.Phase.END) return;
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null || mc.isPaused()) return;
		try {
			AircWorld.of(level).tick(level);
		} catch (Throwable t) {
			failed = true;
			RadarAddonMod.LOGGER.error("[AIRC] client tick failed; air chambers are off on this client until it restarts", t);
		}
	}

	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload e) {
		if (e.getLevel() instanceof ClientLevel level) AircWorld.drop(level);
	}

	@SubscribeEvent
	public static void onRenderStage(RenderLevelStageEvent e) {
		if (failed || e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return;
		try {
			AircSeaMask.render(e);
		} catch (Throwable t) {
			failed = true;
			RadarAddonMod.LOGGER.error("[AIRC] sea mask failed; switched off on this client until it restarts", t);
		}
	}
}
