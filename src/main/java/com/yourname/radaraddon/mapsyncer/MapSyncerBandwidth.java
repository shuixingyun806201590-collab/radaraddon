package com.yourname.radaraddon.mapsyncer;

import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * MapSyncer 1.0.3 客户端 toml 没有下载限速；进服 2 秒还会自动 {@code sync all}，
 * 256KB 包按 1MiB/s 灌进原版 TCP，弱网会进不了服或心跳掉线。
 * 本类读 {@code config/mapsyncer-bandwidth.toml}（mapsyncer 不会覆盖）。
 */
public final class MapSyncerBandwidth {
	private static final Logger LOG = LoggerFactory.getLogger(MapSyncerBandwidth.class);
	public static final int DEFAULT_KBPS = 128;
	public static final int DEFAULT_PACKET = 65536;
	private static final long FILE_TTL_MS = 4000L;

	private static volatile long loadedAt;
	private static volatile boolean autoJoin;
	private static volatile int capKBps = DEFAULT_KBPS;
	private static volatile int packetBytes = DEFAULT_PACKET;

	private MapSyncerBandwidth() {}

	public static boolean autoSyncOnJoin() {
		reloadIfStale();
		return autoJoin;
	}

	public static int clampSendKBps(int configured) {
		reloadIfStale();
		int cap = capKBps;
		if (cap <= 0) {
			cap = DEFAULT_KBPS;
		}
		if (configured <= 0) {
			return cap;
		}
		return Math.min(configured, cap);
	}

	public static int clampPacketBytes(int configured) {
		reloadIfStale();
		int cap = packetBytes;
		if (cap < 4096) {
			cap = DEFAULT_PACKET;
		}
		if (configured <= 0) {
			return cap;
		}
		return Math.min(configured, cap);
	}

	public static boolean waitUntilWritable(ServerPlayer player) {
		if (player == null || player.connection == null) {
			return false;
		}
		try {
			io.netty.channel.Channel ch = player.connection.connection.channel();
			if (ch == null) {
				return true;
			}
			long deadline = System.currentTimeMillis() + 15000L;
			while (ch.isOpen() && !ch.isWritable()) {
				if (System.currentTimeMillis() > deadline) {
					break;
				}
				try {
					Thread.sleep(40L);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					return false;
				}
			}
			return ch.isOpen();
		} catch (Throwable t) {
			return true;
		}
	}

	private static void reloadIfStale() {
		long now = System.currentTimeMillis();
		if (now - loadedAt < FILE_TTL_MS && loadedAt != 0L) {
			return;
		}
		loadedAt = now;
		ensureFile();
		Path path = file();
		boolean join = false;
		int kbps = DEFAULT_KBPS;
		int pkt = DEFAULT_PACKET;
		try {
			if (Files.isRegularFile(path)) {
				for (String raw : Files.readAllLines(path, StandardCharsets.UTF_8)) {
					String line = raw.trim();
					if (line.isEmpty() || line.startsWith("#") || line.startsWith("[")) {
						continue;
					}
					int eq = line.indexOf('=');
					if (eq <= 0) {
						continue;
					}
					String key = line.substring(0, eq).trim();
					String val = strip(line.substring(eq + 1).trim());
					if ("autoSyncOnJoin".equals(key)) {
						join = isTrue(val);
					} else if ("downloadSpeedLimitKBps".equals(key)) {
						kbps = parseInt(val, DEFAULT_KBPS);
					} else if ("maxSyncPacketBytes".equals(key)) {
						pkt = parseInt(val, DEFAULT_PACKET);
					}
				}
			}
		} catch (Throwable t) {
			LOG.debug("mapsyncer-bandwidth read failed: {}", t.toString());
		}
		if (kbps <= 0) {
			kbps = DEFAULT_KBPS;
		}
		if (kbps > 10240) {
			kbps = 10240;
		}
		if (pkt < 4096) {
			pkt = DEFAULT_PACKET;
		}
		if (pkt > 1048576) {
			pkt = 1048576;
		}
		autoJoin = join;
		capKBps = kbps;
		packetBytes = pkt;
	}

	private static Path file() {
		return FMLPaths.CONFIGDIR.get().resolve("mapsyncer-bandwidth.toml");
	}

	private static void ensureFile() {
		Path path = file();
		try {
			if (Files.exists(path)) {
				return;
			}
			Files.createDirectories(path.getParent());
			try (BufferedWriter w = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
				w.write("# MapSyncer 带宽闸（radaraddon 读取；mapsyncer 自己的 toml 没有下载限速）\n");
				w.write("# 0 = 仍按 " + DEFAULT_KBPS + " KB/s，禁止无限制。改完无需重编，重进世界或等几秒生效。\n");
				w.write("autoSyncOnJoin = false\n");
				w.write("downloadSpeedLimitKBps = " + DEFAULT_KBPS + "\n");
				w.write("maxSyncPacketBytes = " + DEFAULT_PACKET + "\n");
			}
		} catch (Throwable t) {
			LOG.debug("mapsyncer-bandwidth write failed: {}", t.toString());
		}
	}

	private static String strip(String val) {
		int hash = val.indexOf('#');
		if (hash >= 0) {
			val = val.substring(0, hash).trim();
		}
		if (val.length() >= 2 && val.charAt(0) == '"' && val.charAt(val.length() - 1) == '"') {
			return val.substring(1, val.length() - 1);
		}
		return val;
	}

	private static boolean isTrue(String val) {
		String s = val.toLowerCase(Locale.ROOT);
		return "true".equals(s) || "1".equals(s) || "yes".equals(s) || "on".equals(s);
	}

	private static int parseInt(String val, int fallback) {
		try {
			return Integer.parseInt(val);
		} catch (Exception e) {
			return fallback;
		}
	}
}
