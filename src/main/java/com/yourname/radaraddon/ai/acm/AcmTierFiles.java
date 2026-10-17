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
 * Loads the optional difficulty tiers ({@link AcmTierBook}): train-current first (training auto-export),
 * then {@code <world>/radaraddon/acm/tiers.json}, then the jar's {@code data/radaraddon/acm/tiers.json},
 * else none (generated personas). Called on server start and by {@code /radar_acm tier reload}; server thread
 * only. Top-level.
 */
public final class AcmTierFiles {
	private static final Logger LOG = LogManager.getLogger("radaraddon-acm");

	private AcmTierFiles() {
	}

	public static Path worldFile(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve(AcmTierBook.WORLD_RELATIVE);
	}

	/** Re-reads both sources, installs the winner (or none) and returns a one-line description. */
	public static Path trainCurrentFile(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve(AcmTierBook.TRAIN_CURRENT_RELATIVE);
	}

	public static String reload(MinecraftServer server) {
		String train = null;
		String world = null;
		String jar = null;
		StringBuilder log = new StringBuilder();
		if (server != null) {
			Path cur = trainCurrentFile(server);
			try {
				if (Files.isRegularFile(cur)) train = new String(Files.readAllBytes(cur), StandardCharsets.UTF_8);
			} catch (IOException e) {
				log.append("train-current unreadable: ").append(e.getMessage()).append('\n');
			}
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
		AcmTierBook book = AcmTierBook.choose(train, world, jar, log);
		AcmTierBook.install(book);
		String msg = book == null ? "none (generated personas)" : book.describe();
		String warn = log.toString().trim();
		if (!warn.isEmpty()) LOG.warn("[acm] tiers: {}", warn.replace('\n', ' '));
		LOG.info("[acm] tiers: {}", msg);
		return warn.isEmpty() ? msg : msg + " | " + warn.replace('\n', ' ');
	}
}
