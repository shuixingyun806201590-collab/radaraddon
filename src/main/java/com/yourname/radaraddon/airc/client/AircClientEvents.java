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

/** AIRC-3 / AIRC-4: the client's own copy of the air chambers (cut from the ship blocks it has, filled as the server says), and the drawing of their water. */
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
			AircWorld world = AircWorld.of(level);
			world.tick(level);
			AircLeakEffects.tick(level, world);
		} catch (Throwable t) {
			failed = true;
			// nothing stale is left for the entity and camera hooks to read
			AircWorld.drop(level);
			RadarAddonMod.LOGGER.error("[AIRC] client tick failed; air chambers are off on this client until it restarts", t);
		}
	}

	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload e) {
		if (e.getLevel() instanceof ClientLevel level) {
			AircWorld.drop(level);
			AircWaterRender.forget();
			com.yourname.radaraddon.airc.game.AircInbox.clear();
		}
	}

	@SubscribeEvent
	public static void onRenderStage(RenderLevelStageEvent e) {
		if (failed) return;
		try {
			if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) AircWaterRender.mask(e);
			else if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) AircWaterRender.water(e);
		} catch (Throwable t) {
			failed = true;
			RadarAddonMod.LOGGER.error("[AIRC] drawing the chambers' water failed; switched off on this client until it restarts", t);
		}
	}
}
