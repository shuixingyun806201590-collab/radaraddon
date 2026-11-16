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
	private static long drawNanos;
	private static int drawFrames;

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
			AircLeakEffects.forget();
			com.yourname.radaraddon.airc.game.AircInbox.clear();
		}
	}

	/**
	 * A chunk's blocks come to the client whole, not block by block: no block change is seen. When a ship's chunk comes (the
	 * ship was only just made, or came into view), its hull is read again; else the client would go on with what it read too
	 * early (seen with a real VS ship: no chambers on the client until a block of the ship changed).
	 */
	@SubscribeEvent
	public static void onChunkLoad(net.minecraftforge.event.level.ChunkEvent.Load e) {
		if (failed || !(e.getLevel() instanceof ClientLevel level)) return;
		try {
			AircWorld world = AircWorld.peek(level);
			if (world != null) world.chunkArrived(e.getChunk().getPos().x, e.getChunk().getPos().z);
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.error("[AIRC] a chunk's arrival could not be told to the chambers", t);
		}
	}

	@SubscribeEvent
	public static void onRenderStage(RenderLevelStageEvent e) {
		if (failed) return;
		try {
			if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
				long began = System.nanoTime();
				AircWaterRender.outside(e);
				drawNanos += System.nanoTime() - began;
				return;
			}
			if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return;
			// the chambers' own water first, then the mask: the mask writes depth on the sea's plane, and a chamber's water
			// that lies under that plane would fail against it if it came after (seen in the first run in a real client: looking
			// down a hatch, the flooded hold showed no water)
			long began = System.nanoTime();
			AircWaterRender.water(e);
			AircWaterRender.mask(e);
			// said in the log when it is slow, so a drop in frames can be laid at this door or not
			drawNanos += System.nanoTime() - began;
			if (++drawFrames >= 600) {
				double each = drawNanos / 1.0e6 / drawFrames;
				if (each > 1.0) RadarAddonMod.LOGGER.info("[AIRC] drawing the chambers' water took {} ms a frame over the last {} frames ({} drops in the air)", String.format(java.util.Locale.ROOT, "%.2f", each), drawFrames, AircLeakEffects.count);
				drawNanos = 0;
				drawFrames = 0;
			}
		} catch (Throwable t) {
			failed = true;
			RadarAddonMod.LOGGER.error("[AIRC] drawing the chambers' water failed; switched off on this client until it restarts", t);
		}
	}
}
