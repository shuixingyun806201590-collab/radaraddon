package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.server.level.ServerLevel;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * PERF-2b: generator surface probes of the campaign's virtual aircraft, answered ahead on ShipDepthWorker (see
 * {@link AirHeightPrefetch}). CampaignTerrain.genHeight still charges the probe and fills its memo exactly as before; only the
 * noise column it would build on the server thread may come from the worker. Worlds whose generator fails the RD-1 vanilla gate
 * get no worker (every probe stays on the server thread). Off with {@code -Dradaraddon.airHeightAhead=false}. Forgotten with
 * ShipDepth.forget / clear (level unload, server stop). Server thread. Top-level class.
 */
public final class AirHeightAhead {
	static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("radaraddon.airHeightAhead", "true"));
	private static final Map<ServerLevel, AirHeightPrefetch> LEVELS = new IdentityHashMap<>();
	private static final Map<Integer, AirHeightPrefetch> BY_CAPTURE = new HashMap<>();
	private static final AirHeightLive LIVE = new AirHeightLive();

	private AirHeightAhead() {
	}

	/** Generator WORLD_SURFACE_WG height at (x, z): a checked worker answer if one is waiting, else the live generator. */
	public static int surface(ServerLevel l, int x, int z) {
		AirHeightPrefetch p = LEVELS.get(l);
		if (p == null || p.off()) return LIVE.at(l, x, z);
		ShipDepth.drainWorker(l.getGameTime());
		LIVE.level = l;
		try {
			int h = p.answer(x, z, LIVE);
			if (p.lastMismatch != null) {
				int[] m = p.lastMismatch;
				RadarAddonMod.LOGGER.warn("[AirHeightAhead] worker surface at ({}, {}) gave {} but the world generator gives {}: worker answers off for this world",
						m[0], m[1], m[2], m[3]);
				p.lastMismatch = null;
			}
			return h;
		} finally {
			LIVE.level = null;
		}
	}

	/** Asks the worker for the generator surface at block column (x, z) ahead of need (no-op if unsupported, known or queued). */
	public static void offer(ServerLevel l, int x, int z) {
		if (!ENABLED || l == null) return;
		AirHeightPrefetch p = LEVELS.get(l);
		if (p == null) {
			p = new AirHeightPrefetch(ShipDepthWorker.capture(l));
			LEVELS.put(l, p);
			if (p.capture > 0) BY_CAPTURE.put(p.capture, p);
		}
		if (p.wants(x, z) && ShipDepthWorker.offer(p.capture, x, z, ShipDepthJob.AIR)) p.offered(x, z);
	}

	/** A finished worker surface probe (ShipDepth.drain). */
	static void ready(ShipDepthJob job) {
		AirHeightPrefetch p = BY_CAPTURE.get(job.capture);
		if (p != null) p.ready(job.x, job.z, job.height);
	}

	static void forget(ServerLevel l) {
		AirHeightPrefetch p = LEVELS.remove(l);
		if (p != null && p.capture > 0) BY_CAPTURE.remove(p.capture);
	}

	static void clear() {
		LEVELS.clear();
		BY_CAPTURE.clear();
	}

	/** One line for diagnostics and the card's measurements. */
	public static String stats(ServerLevel l) {
		AirHeightPrefetch p = LEVELS.get(l);
		if (p == null) return "AirHeightAhead: no offers yet";
		return "AirHeightAhead: offered " + p.offered + ", answered " + p.answered + ", served " + p.served + " (checked " + p.checks + "), ready "
				+ p.readySize() + ", queued " + p.queuedSize() + ", evicted " + p.evicted + ", failed " + p.failed + (p.off() ? ", off" : "");
	}
}
