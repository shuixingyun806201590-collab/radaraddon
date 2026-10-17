package com.yourname.radaraddon.ai.acm;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Loads the optional difficulty tiers ({@link AcmTierBook}): {@code <world>/radaraddon/acm/tiers.json} first
 * (lets a training export be tried without a rebuild), then the jar's {@code data/radaraddon/acm/tiers.json},
 * else none (generated personas, the pre-training behaviour). Called on server start and by
 * {@code /radar_acm tier reload}; server thread only. Top-level.
 */
public final class AcmTierFiles {
	private static final Logger LOG = LogManager.getLogger("radaraddon-acm");

	private AcmTierFiles() {
	}

	public static Path worldFile(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve(AcmTierBook.WORLD_RELATIVE);
	}

	/** Re-reads both sources, installs the winner (or none) and returns a one-line description. */
	public static String reload(MinecraftServer server) {
		String world = null;
		String jar = null;
		StringBuilder log = new StringBuilder();
		if (server != null) {
			Path p = worldFile(server);
			try {
				if (Files.isRegularFile(p)) world = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
			} catch (IOException e) {
				log.append("world tiers.json unreadable: ").append(e.getMessage()).append('\n');
			}
		}
		try (InputStream in = AcmTierFiles.class.getResourceAsStream(AcmTierBook.JAR_RESOURCE)) {
			if (in != null) jar = new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			log.append("jar tiers.json unreadable: ").append(e.getMessage()).append('\n');
		}
		AcmTierBook book = AcmTierBook.choose(world, jar, log);
		AcmTierBook.install(book);
		String msg = book == null ? "none (generated personas)" : book.describe();
		String warn = log.toString().trim();
		if (!warn.isEmpty()) LOG.warn("[acm] tiers: {}", warn.replace('\n', ' '));
		LOG.info("[acm] tiers: {}", msg);
		return warn.isEmpty() ? msg : msg + " | " + warn.replace('\n', ' ');
	}
}
