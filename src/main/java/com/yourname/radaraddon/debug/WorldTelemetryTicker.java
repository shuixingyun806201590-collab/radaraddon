package com.yourname.radaraddon.debug;

import com.yourname.radaraddon.vs2.PhysicsHistoryLog;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * 心跳 20s + MSPT/单 tick 超时 hitch（冷却 15s）。从 ServerEvents 调，失败吞掉。
 */
public final class WorldTelemetryTicker {

	private static final long HEARTBEAT_MS = 20_000L;
	private static final long HITCH_COOLDOWN_MS = 15_000L;
	private static final float MSPT_HITCH = 80f;
	private static final long TICK_HITCH_MS = 100L;

	private static long lastTickNs;
	private static long lastHbMs;
	private static long lastHitchMs;

	private WorldTelemetryTicker() {}

	public static void tick(MinecraftServer server) {
		if (server == null || !WorldTelemetry.enabled()) {
			return;
		}
		WorldTelemetry.ensureStarted(server);
		long nowNs = System.nanoTime();
		long dtMs = lastTickNs == 0L ? 50L : (nowNs - lastTickNs) / 1_000_000L;
		lastTickNs = nowNs;
		float mspt = 50f;
		try {
			mspt = server.getAverageTickTime();
			if (!Float.isFinite(mspt) || mspt < 0f) {
				mspt = 50f;
			}
		} catch (Throwable ignored) {
		}
		long now = System.currentTimeMillis();
		if ((mspt >= MSPT_HITCH || dtMs >= TICK_HITCH_MS) && now - lastHitchMs >= HITCH_COOLDOWN_MS) {
			lastHitchMs = now;
			long hot = 0L;
			try {
				hot = PhysicsHistoryLog.lastHotShipId();
			} catch (Throwable ignored) {
			}
			WorldTelemetryTickCounts hitch = lightCounts(server);
			WorldTelemetry.writeHitch(server, mspt, dtMs, hitch.ents, hitch.ships, hitch.chunks,
					hitch.bes, hitch.physTps, hot, hitch.busyDim);
		}
		if (now - lastHbMs < HEARTBEAT_MS) {
			return;
		}
		lastHbMs = now;
		WorldTelemetryTickCounts c = lightCounts(server);
		WorldTelemetry.writeHeartbeat(server, mspt, c.ents, c.ships, c.chunks, c.bes,
				c.physTps, c.physRun, c.players, c.busyDim);
	}

	/** Hitch 当帧禁止扫实体/BE（会把短暂卡顿拉成 freeze）。只用已有缓存。 */
	private static WorldTelemetryTickCounts lightCounts(MinecraftServer server) {
		int ships = 0;
		int chunks = 0;
		int players = 0;
		double phys = -1;
		boolean run = true;
		String busy = "";
		int busyShips = -1;
		try {
			players = server.getPlayerCount();
		} catch (Throwable ignored) {
		}
		try {
			var pipe = VS2ReflectionHelper.samplePipeline(server);
			if (pipe != null) {
				phys = pipe.tps();
				run = pipe.running();
			}
		} catch (Throwable ignored) {
		}
		try {
			for (ServerLevel sl : server.getAllLevels()) {
				int sh = VsShipCache.cachedCount(sl);
				ships += sh;
				try {
					chunks += sl.getChunkSource().getLoadedChunksCount();
				} catch (Throwable ignored) {
				}
				if (sh > busyShips) {
					busyShips = sh;
					busy = dimId(sl);
				}
			}
		} catch (Throwable ignored) {
		}
		return new WorldTelemetryTickCounts(0, ships, chunks, 0, players, phys, run, busy);
	}

	private static String dimId(Level level) {
		try {
			return String.valueOf(level.dimension().location());
		} catch (Throwable t) {
			return "?";
		}
	}
}
