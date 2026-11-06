package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignTerrain;
import net.minecraft.server.level.ServerLevel;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Water depth for the ship AI's chart (SH-1, ShipDepthChart): sea level minus the first free y above the sea floor, from the loaded heightmap
 * (CampaignTerrain.seaFloor: OCEAN_FLOOR) or, off the loaded chunks, the world generator (OCEAN_FLOOR_WG: natural terrain, no player
 * building). Generator answers are kept per CELL-block cell in one ShipDepthBook per world; at most PROBES_PER_TICK new probes a
 * tick over every ship, the rest answer NaN (unknown) and are asked again later. PERF2-T: cells over the allowance are probed ahead on
 * ShipDepthWorker (reviewed vanilla generators only), so a later probe of the cell is a memory read; same answers, same allowance.
 * Server thread. Top-level class.
 */
public final class ShipDepth {
	static final int CELL = ShipDepthBook.CELL, PROBES_PER_TICK = 24, REGIONS_MAX = 2048;
	/** 11-06 spark hbiwYQwol3: at most 3 ms of synchronous generator probes per tick; the rest go to the worker. */
	static final long PROBE_NANOS_PER_TICK = 3_000_000L;
	static final ShipDepthTally TALLY = new ShipDepthTally(PROBES_PER_TICK, PROBE_NANOS_PER_TICK);
	private static final Map<ServerLevel, ShipDepthBook> BOOKS = new IdentityHashMap<>();
	private static final Map<ServerLevel, ShipDepthLevelGen> GENS = new IdentityHashMap<>();
	private static final Map<Integer, ShipDepthBook> BY_CAPTURE = new java.util.HashMap<>();
	private static long drainedAt = Long.MIN_VALUE;

	private ShipDepth() {
	}

	/** Depth (m) of the water at (x, z): NaN when unknown (not loaded and over this tick's probe budget). */
	public static double depth(ServerLevel l, double x, double z) {
		double floor = floorY(l, (int) Math.floor(x), (int) Math.floor(z));
		return Double.isNaN(floor) ? Double.NaN : l.getSeaLevel() - floor;
	}

	/** First free y above the floor at the column (the ShipDepthSource of SH-NAV is this minus one), NaN when unknown. */
	public static double floorY(ServerLevel l, int x, int z) {
		double loaded = CampaignTerrain.seaFloor(l, x, z, false);
		if (!Double.isNaN(loaded)) return loaded;
		long now = l.getGameTime();
		if (now != drainedAt) drain(now);
		ShipDepthBook book = BOOKS.get(l);
		ShipDepthLevelGen gen = GENS.get(l);
		if (book == null) {
			book = new ShipDepthBook(REGIONS_MAX);
			gen = new ShipDepthLevelGen(l, ShipDepthWorker.capture(l));
			if (gen.capture <= 0) book.dropWorker();
			else BY_CAPTURE.put(gen.capture, book);
			BOOKS.put(l, book);
			GENS.put(l, gen);
		}
		// The cell's centre lies in the same chunk as (x, z) (8-block cells nest in 16-block chunks): the loaded check above covers it.
		return book.floorY(x, z, now, TALLY, gen);
	}

	/** Finished worker probes reach their world now if they have not this tick (AirHeightAhead, PERF-2b). */
	static void drainWorker(long now) {
		if (now != drainedAt) drain(now);
	}

	/** Hands finished worker probes to their world's book (surface probes to AirHeightAhead), once a tick. */
	private static void drain(long now) {
		drainedAt = now;
		for (int n = 0; n < ShipDepthWorker.QUEUE_MAX; n++) {
			ShipDepthJob job = ShipDepthWorker.poll();
			if (job == null) break;
			if (job.kind == ShipDepthJob.AIR) {
				AirHeightAhead.ready(job);
				continue;
			}
			ShipDepthBook book = BY_CAPTURE.get(job.capture);
			if (book != null) book.ready(job.x, job.z, job.height);
		}
	}

	static void mismatch(int x, int z, double worker, double sync) {
		RadarAddonMod.LOGGER.warn("[ShipDepth] worker probe at ({}, {}) gave {} but the world generator gives {}: worker off for this world", x, z, worker, sync);
	}

	/** One line for /radar_ai ship diagnostics and the card's measurements. */
	public static String stats(ServerLevel l) {
		ShipDepthBook b = BOOKS.get(l);
		if (b == null) return "ShipDepth: no generator probes yet";
		return "ShipDepth: regions " + b.regions() + ", hits " + b.hits + ", probes " + b.probes + " (server " + b.syncProbes + ", worker " + b.workerProbes
				+ "), deferred " + b.deferred + ", offered " + b.offered + ", evicted regions " + b.evicted + (b.workerOff() ? ", worker off" : "");
	}

	public static void forget(ServerLevel l) {
		ShipDepthBook b = BOOKS.remove(l);
		GENS.remove(l);
		if (b != null) BY_CAPTURE.values().remove(b);
		AirHeightAhead.forget(l);
		ShipDepthWorker.forget(l);
	}

	public static void clear() {
		BOOKS.clear();
		GENS.clear();
		BY_CAPTURE.clear();
		AirHeightAhead.clear();
		ShipDepthWorker.forgetAll();
	}
}
