package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.munition.terrain.AmmoVanillaHeightCapture;
import com.yourname.radaraddon.munition.terrain.AmmoHeightCapture;
import com.yourname.radaraddon.munition.terrain.AmmoVanillaHeightColumn;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldScope;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * One background thread that answers ShipDepth's generator probes ahead of need (PERF2-T). Only for worlds whose generator passes the
 * reviewed-vanilla gate of the RD-1 sampler (AmmoVanillaHeightCapture.tryCapture: plain NoiseBasedChunkGenerator, vanilla settings id,
 * every density function a reviewed vanilla/active campaign-terrain class); the worker builds its own NoiseBasedChunkGenerator and RandomState from the captured
 * settings and seed and never touches the live world, its generator or a chunk. Answers go back through a queue the server thread
 * drains; ShipDepthBook checks the first ones against the live generator and drops the worker on any difference. Off with
 * {@code -Dradaraddon.shipDepthWorker=false}. Top-level class.
 */
public final class ShipDepthWorker implements Runnable {
	static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("radaraddon.shipDepthWorker", "true"));
	static final int QUEUE_MAX = 4096;
	private static final BlockingQueue<ShipDepthJob> QUEUE = new ArrayBlockingQueue<>(QUEUE_MAX);
	private static final ConcurrentLinkedQueue<ShipDepthJob> RESULTS = new ConcurrentLinkedQueue<>();
	private static final ConcurrentHashMap<Integer, ShipDepthCapture> CAPTURES = new ConcurrentHashMap<>();
	/** Server thread: capture id per world, 0 = unsupported. */
	private static final Map<ServerLevel, Integer> LEVELS = new IdentityHashMap<>();
	private static int nextId = 1;
	private static volatile Thread thread;
	/** Worker thread only. */
	private int samplerId;
	private NoiseBasedChunkGenerator generator;
	private RandomState random;

	private ShipDepthWorker() {
	}

	/** The capture id of a world (0 = no worker for it), captured on first use. Server thread. */
	static int capture(ServerLevel l) {
		Integer id = LEVELS.get(l);
		if (id != null) return id;
		int got = 0;
		try {
			AmmoHeightCapture reviewed = ENABLED ? AmmoVanillaHeightCapture.tryCapture(l) : null;
			if (reviewed != null
					&& l.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator noise) {
				TerrainWorldSnapshot terrain = reviewed.column() instanceof AmmoVanillaHeightColumn column ? column.terrainSnapshot() : null;
				if (terrain != null && !terrain.isCurrent(l.getServer(), l.getSeed())) return 0;
				got = nextId++;
				CAPTURES.put(got, new ShipDepthCapture(got, noise.getBiomeSource(), noise.generatorSettings(),
						l.registryAccess().lookupOrThrow(Registries.NOISE), l.getSeed(),
						LevelHeightAccessor.create(l.getMinBuildHeight(), l.getHeight()), terrain));
			}
		} catch (Throwable t) {
			got = 0;
		}
		LEVELS.put(l, got);
		return got;
	}

	/** Queues a probe of (x, z) for world capture {@code id}; false when the queue is full. Server thread. */
	static boolean offer(int id, int x, int z) {
		return offer(id, x, z, ShipDepthJob.SEA_FLOOR);
	}

	/** Same, for a ShipDepthJob kind (AIR: the generator surface, PERF-2b AirHeightAhead). */
	static boolean offer(int id, int x, int z, int kind) {
		if (id <= 0) return false;
		start();
		return QUEUE.offer(new ShipDepthJob(id, x, z, kind));
	}

	/** The next finished probe, or null. Server thread. */
	static ShipDepthJob poll() {
		return RESULTS.poll();
	}

	/** A world went away (or the server stops): its pending probes come back failed and later answers are ignored. */
	static void forget(ServerLevel l) {
		Integer id = LEVELS.remove(l);
		if (id != null) CAPTURES.remove(id);
	}

	static void forgetAll() {
		LEVELS.clear();
		CAPTURES.clear();
		QUEUE.clear();
		RESULTS.clear();
	}

	private static void start() {
		if (thread != null) return;
		synchronized (ShipDepthWorker.class) {
			if (thread != null) return;
			Thread t = new Thread(new ShipDepthWorker(), "radaraddon-base-height-ship");
			t.setDaemon(true);
			t.setPriority(Thread.NORM_PRIORITY - 1);
			t.start();
			thread = t;
		}
	}

	@Override
	public void run() {
		while (!Thread.currentThread().isInterrupted()) {
			ShipDepthJob job;
			try {
				job = QUEUE.take();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return;
			}
			ShipDepthCapture c = CAPTURES.get(job.capture);
			if (c != null && (c.terrain == null || c.terrain.isCurrent())) {
				try (TerrainWorldScope ignored = c.terrain == null ? null : TerrainWorldSnapshot.bind(c.terrain)) {
					if (samplerId != c.id) {
						generator = new NoiseBasedChunkGenerator(c.biomes, c.settings);
						random = RandomState.create(c.settings.value(), c.noises, c.seed);
						samplerId = c.id;
					}
					job.height = generator.getBaseHeight(job.x, job.z,
							job.kind == ShipDepthJob.AIR ? Heightmap.Types.WORLD_SURFACE_WG : Heightmap.Types.OCEAN_FLOOR_WG, c.height, random);
					if (CAPTURES.get(job.capture) != c || c.terrain != null && !c.terrain.isCurrent()) job.height = Double.NaN;
				} catch (Throwable ignored) {
					samplerId = 0;
					job.height = Double.NaN;
				}
			}
			RESULTS.add(job);
		}
	}
}

