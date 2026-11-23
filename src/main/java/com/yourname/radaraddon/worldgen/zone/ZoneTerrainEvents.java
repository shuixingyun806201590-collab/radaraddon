package com.yourname.radaraddon.worldgen.zone;

import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.nio.file.Path;

/** TERR-0: loads the world's zone file before any chunk is generated, clears it when the server stops. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class ZoneTerrainEvents {
	private static final Logger LOG = LogUtils.getLogger();

	private ZoneTerrainEvents() {}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onAboutToStart(ServerAboutToStartEvent event) {
		Path file = event.getServer().getWorldPath(LevelResource.ROOT).resolve("data").resolve(ZoneTerrain.FILE);
		ZoneTerrainShape shape = null;
		try {
			shape = ZoneTerrain.read(file);
		} catch (Exception e) {
			LOG.error("[TERR0] bad zone file {}, running without a zone", file, e);
		}
		ZoneTerrain.set(shape);
		if (shape != null) LOG.info("[TERR0] {} from {}", shape, file);
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		ZoneTerrain.set(null);
	}
}
