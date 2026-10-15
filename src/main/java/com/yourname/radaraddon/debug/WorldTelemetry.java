package com.yourname.radaraddon.debug;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.fml.CrashReportCallables;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 按存档唯一的 NDJSON 遥测。跟世界走，不刷 latest.log。
 * {@code saves/<世界>/radaraddon/telemetry/}
 */
public final class WorldTelemetry {

	public static final long WORLD_ROTATE_BYTES = 16L * 1024L * 1024L;
	private static final DateTimeFormatter ISO =
			DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS").withZone(ZoneId.systemDefault());
	private static final DateTimeFormatter FILE_TS =
			DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneId.systemDefault());

	private static final AtomicBoolean CRASH_HOOKED = new AtomicBoolean();
	private static final AtomicBoolean HOOK_INSTALLED = new AtomicBoolean();
	private static final LinkedBlockingQueue<WorldTelemetryWriteJob> QUEUE = new LinkedBlockingQueue<>(256);

	private static volatile boolean enabled = true;
	private static volatile boolean started;
	private static volatile long lastStartTryMs;
	private static volatile Path dir;
	private static volatile Path sessionFile;
	private static volatile Path worldFile;
	private static volatile String sessionId = "";
	private static volatile String worldId = "";
	private static volatile String levelName = "";
	private static Thread writer;

	private WorldTelemetry() {}

	public static boolean enabled() {
		return enabled;
	}

	public static void setEnabled(boolean on) {
		enabled = on;
	}

	public static Path dir() {
		return dir;
	}

	public static String sessionId() {
		return sessionId;
	}

	public static String worldId() {
		return worldId;
	}

	public static void installCrashCallable() {
		if (!CRASH_HOOKED.compareAndSet(false, true)) {
			return;
		}
		try {
			CrashReportCallables.registerCrashCallable("radaraddon telemetry",
					() -> {
						try {
							return WorldTelemetryCrumbs.dumpText(32);
						} catch (Throwable t) {
							return "(crumbs unavailable)";
						}
					});
		} catch (Throwable ignored) {
		}
		if (HOOK_INSTALLED.compareAndSet(false, true)) {
			try {
				Runtime.getRuntime().addShutdownHook(new Thread(() -> {
					try {
						flushCrash("jvm-shutdown");
					} catch (Throwable ignored) {
					}
					stopWriter();
				}, "radaraddon-telem-shutdown"));
			} catch (Throwable ignored) {
			}
		}
	}

	public static synchronized void start(MinecraftServer server) {
		if (server == null) {
			return;
		}
		if (started && dir != null) {
			return;
		}
		installCrashCallable();
		lastStartTryMs = System.currentTimeMillis();
		ensureWriter();
		try {
			Path root = server.getWorldPath(LevelResource.ROOT);
			Path telem = root.resolve("radaraddon").resolve("telemetry");
			Files.createDirectories(telem);
			UUID wid = resolveWorldId(server, telem);
			worldId = wid.toString();
			levelName = safeLevelName(server);
			long now = System.currentTimeMillis();
			sessionId = FILE_TS.format(Instant.ofEpochMilli(now)) + "-" + UUID.randomUUID().toString().substring(0, 8);
			dir = telem;
			sessionFile = telem.resolve("session-" + sessionId + ".ndjson");
			worldFile = telem.resolve("world.jsonl");
			writePointer(telem);
			writeIndex(telem);
			started = true;
			int players = 0;
			try {
				players = server.getPlayerCount();
			} catch (Throwable ignored) {
			}
			String header = headerLine(now, players);
			enqueue(sessionFile, header, false);
			enqueue(worldFile, header, true);
			try {
				RadarAddonMod.LOGGER.info("[radaraddon] world telemetry → {}", telem.toAbsolutePath());
			} catch (Throwable ignored) {
			}
		} catch (Throwable t) {
			started = false;
			try {
				RadarAddonMod.LOGGER.warn("[radaraddon] world telemetry start failed: {}", t.toString());
			} catch (Throwable ignored) {
			}
		}
	}

	public static void ensureStarted(MinecraftServer server) {
		if (!enabled || server == null) {
			return;
		}
		if (started && dir != null) {
			return;
		}
		long now = System.currentTimeMillis();
		if (now - lastStartTryMs < 15_000L) {
			return;
		}
		lastStartTryMs = now;
		start(server);
	}

	public static synchronized void stop() {
		flushCrash("stop");
		started = false;
	}

	public static void appendWorldLine(String jsonLine) {
		if (!enabled || !started || worldFile == null || jsonLine == null || jsonLine.isBlank()) {
			return;
		}
		String line = jsonLine.endsWith("\n") ? jsonLine : jsonLine + "\n";
		enqueue(worldFile, line, true);
		if (sessionFile != null) {
			enqueue(sessionFile, line, false);
		}
	}

	public static void writeHeartbeat(MinecraftServer server, float mspt, int ents, int ships,
			int chunks, int bes, double physTps, boolean physRun, int players, String busyDim) {
		if (!enabled || !started) {
			return;
		}
		long now = System.currentTimeMillis();
		double tps = mspt > 0.05f ? Math.min(20.0, 1000.0 / mspt) : 20.0;
		int gt = 0;
		try {
			gt = server.getTickCount();
		} catch (Throwable ignored) {
		}
		StringBuilder sb = new StringBuilder(256);
		sb.append('{');
		field(sb, "t", "hb", true);
		field(sb, "ts", now, false);
		field(sb, "iso", ISO.format(Instant.ofEpochMilli(now)), true);
		field(sb, "sid", sessionId, true);
		field(sb, "wid", worldId, true);
		field(sb, "gt", gt, false);
		field(sb, "mspt", num(mspt), false);
		field(sb, "tps", num(tps), false);
		field(sb, "phys", num(physTps), false);
		field(sb, "physRun", physRun, false);
		field(sb, "ships", ships, false);
		field(sb, "ents", ents, false);
		field(sb, "bes", bes, false);
		field(sb, "chunks", chunks, false);
		field(sb, "players", players, false);
		field(sb, "busyDim", nz(busyDim), true);
		sb.append("}\n");
		appendWorldLine(sb.toString());
	}

	public static void writeHitch(MinecraftServer server, float mspt, long tickMs, int ents, int ships,
			int chunks, int bes, double physTps, long hotShip, String busyDim) {
		if (!enabled || !started) {
			return;
		}
		long now = System.currentTimeMillis();
		int gt = 0;
		try {
			gt = server.getTickCount();
		} catch (Throwable ignored) {
		}
		StringBuilder sb = new StringBuilder(384);
		sb.append('{');
		field(sb, "t", "hitch", true);
		field(sb, "ts", now, false);
		field(sb, "iso", ISO.format(Instant.ofEpochMilli(now)), true);
		field(sb, "sid", sessionId, true);
		field(sb, "wid", worldId, true);
		field(sb, "gt", gt, false);
		field(sb, "mspt", num(mspt), false);
		field(sb, "tickMs", tickMs, false);
		field(sb, "phys", num(physTps), false);
		field(sb, "ships", ships, false);
		field(sb, "ents", ents, false);
		field(sb, "bes", bes, false);
		field(sb, "chunks", chunks, false);
		field(sb, "hotShip", hotShip, false);
		field(sb, "busyDim", nz(busyDim), true);
		sb.append(",\"crumbs\":").append(WorldTelemetryCrumbs.dumpJsonArray(32));
		sb.append("}\n");
		appendWorldLine(sb.toString());
		WorldTelemetryCrumbs.push(now, "telem", "ANOM", "HITCH", "WorldTelemetry",
				String.format(Locale.ROOT, "mspt=%.1f tickMs=%d phys=%.1f", mspt, tickMs, physTps));
	}

	public static void flushCrash(String reason) {
		Path target = dir;
		if (target == null) {
			return;
		}
		try {
			Files.createDirectories(target);
			long now = System.currentTimeMillis();
			StringBuilder sb = new StringBuilder(512);
			sb.append('{');
			field(sb, "t", "crash", true);
			field(sb, "reason", nz(reason), true);
			field(sb, "ts", now, false);
			field(sb, "iso", ISO.format(Instant.ofEpochMilli(now)), true);
			field(sb, "sid", sessionId, true);
			field(sb, "wid", worldId, true);
			field(sb, "level", levelName, true);
			sb.append(",\"crumbs\":").append(WorldTelemetryCrumbs.dumpJsonArray(64));
			sb.append("}\n");
			String line = sb.toString();
			Path last = target.resolve("last-crash.json");
			Files.writeString(last, line, StandardCharsets.UTF_8,
					StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
			if (worldFile != null) {
				writeNow(worldFile, line, true);
			}
			if (sessionFile != null) {
				writeNow(sessionFile, line, false);
			}
		} catch (Throwable ignored) {
		}
	}

	private static String headerLine(long now, int players) {
		StringBuilder sb = new StringBuilder(256);
		sb.append('{');
		field(sb, "t", "session", true);
		field(sb, "ts", now, false);
		field(sb, "iso", ISO.format(Instant.ofEpochMilli(now)), true);
		field(sb, "sid", sessionId, true);
		field(sb, "wid", worldId, true);
		field(sb, "level", levelName, true);
		field(sb, "mod", RadarAddonMod.buildVersion(), true);
		field(sb, "commit", RadarAddonMod.buildCommit(), true);
		field(sb, "proto", com.yourname.radaraddon.network.RadarAddonNetwork.protocol(), true);
		field(sb, "mc", "1.20.1", true);
		field(sb, "players", players, false);
		sb.append("}\n");
		return sb.toString();
	}

	private static UUID resolveWorldId(MinecraftServer server, Path telem) {
		UUID fromFile = null;
		Path uuidFile = telem.resolve("world.uuid");
		try {
			if (Files.isRegularFile(uuidFile)) {
				String s = Files.readString(uuidFile, StandardCharsets.UTF_8).trim();
				if (!s.isEmpty()) {
					fromFile = UUID.fromString(s);
				}
			}
		} catch (Throwable ignored) {
		}
		WorldTelemetryId data = WorldTelemetryId.get(server);
		if (fromFile != null) {
			data.setId(fromFile);
			return fromFile;
		}
		UUID id = data.id();
		try {
			Files.writeString(uuidFile, id.toString() + "\n", StandardCharsets.UTF_8,
					StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
		} catch (Throwable ignored) {
		}
		return id;
	}

	private static void writePointer(Path telem) {
		try {
			Path debug = FMLPaths.GAMEDIR.get().resolve("radaraddon").resolve("debug");
			Files.createDirectories(debug);
			Files.writeString(debug.resolve("current-world.txt"),
					telem.toAbsolutePath() + "\n",
					StandardCharsets.UTF_8,
					StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
		} catch (Throwable ignored) {
		}
	}

	private static void writeIndex(Path telem) {
		Path idx = telem.resolve("README.txt");
		try {
			if (Files.exists(idx)) {
				return;
			}
			Files.writeString(idx, """
					radaraddon world telemetry (NDJSON, one JSON object per line)
					session-*.ndjson  this boot
					world.jsonl       append across sessions (rotate 16MB -> world.jsonl.1)
					last-crash.json   last stop/crash crumbs
					world.uuid        stable id for this save
					t=session|hb|hitch|crash plus AgentDebugLog ERROR/ANOM copies
					""", StandardCharsets.UTF_8);
		} catch (Throwable ignored) {
		}
	}

	private static void enqueue(Path path, String line, boolean rotateWorld) {
		if (path == null || line == null) {
			return;
		}
		if (!QUEUE.offer(new WorldTelemetryWriteJob(path, line, rotateWorld))) {
			try {
				writeNow(path, line, rotateWorld);
			} catch (Throwable ignored) {
			}
		}
	}

	private static void ensureWriter() {
		Thread t = writer;
		if (t != null && t.isAlive()) {
			return;
		}
		synchronized (WorldTelemetry.class) {
			t = writer;
			if (t != null && t.isAlive()) {
				return;
			}
			t = new Thread(WorldTelemetry::writerLoop, "radaraddon-world-telem");
			t.setDaemon(true);
			writer = t;
			t.start();
		}
	}

	private static void writerLoop() {
		while (!Thread.currentThread().isInterrupted()) {
			try {
				WorldTelemetryWriteJob job = QUEUE.poll(2, TimeUnit.SECONDS);
				if (job == null) {
					continue;
				}
				writeNow(job.path, job.line, job.rotateWorld);
			} catch (InterruptedException ie) {
				Thread.currentThread().interrupt();
				break;
			} catch (Throwable ignored) {
			}
		}
	}

	private static void stopWriter() {
		Thread t = writer;
		if (t != null) {
			t.interrupt();
		}
		WorldTelemetryWriteJob job;
		while ((job = QUEUE.poll()) != null) {
			try {
				writeNow(job.path, job.line, job.rotateWorld);
			} catch (Throwable ignored) {
			}
		}
	}

	private static void writeNow(Path path, String line, boolean rotateWorld) throws Exception {
		if (path == null) {
			return;
		}
		Files.createDirectories(path.getParent());
		if (rotateWorld) {
			try {
				if (Files.exists(path) && Files.size(path) > WORLD_ROTATE_BYTES) {
					Path bak = path.resolveSibling(path.getFileName() + ".1");
					Files.move(path, bak, StandardCopyOption.REPLACE_EXISTING);
				}
			} catch (Throwable ignored) {
			}
		}
		Files.writeString(path, line, StandardCharsets.UTF_8,
				StandardOpenOption.CREATE, StandardOpenOption.APPEND);
	}

	private static String safeLevelName(MinecraftServer server) {
		try {
			return nz(server.getWorldData().getLevelName());
		} catch (Throwable t) {
			return "?";
		}
	}

	private static void field(StringBuilder sb, String k, Object v, boolean quote) {
		if (sb.charAt(sb.length() - 1) != '{') {
			sb.append(',');
		}
		sb.append('"').append(k).append("\":");
		if (quote) {
			sb.append('"').append(AgentDebugLog.esc(String.valueOf(v))).append('"');
		} else if (v instanceof Boolean || v instanceof Number) {
			sb.append(v);
		} else {
			sb.append(v);
		}
	}

	private static String num(double v) {
		if (!Double.isFinite(v)) {
			return "null";
		}
		return String.format(Locale.ROOT, "%.2f", v);
	}

	private static String nz(String s) {
		return s == null ? "" : s;
	}
}
