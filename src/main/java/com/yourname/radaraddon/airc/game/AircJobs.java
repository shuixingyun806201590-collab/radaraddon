package com.yourname.radaraddon.airc.game;

import com.yourname.radaraddon.airc.AircGrid;
import com.yourname.radaraddon.airc.AircSegmenter;
import com.yourname.radaraddon.airc.AircTopology;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * AIRC-3: the cutting of a hull into pools runs here, on one background thread, over a bitmap nobody else holds; the game
 * threads only hand a bitmap in and take the finished pools out.
 */
public final class AircJobs {
	private static ExecutorService pool;

	private AircJobs() {
	}

	private static synchronized ExecutorService pool() {
		if (pool == null || pool.isShutdown()) {
			pool = Executors.newSingleThreadExecutor(r -> {
				Thread t = new Thread(r, "radaraddon-airc");
				t.setDaemon(true);
				t.setPriority(Thread.NORM_PRIORITY - 1);
				return t;
			});
		}
		return pool;
	}

	public static CompletableFuture<AircTopology> cut(AircGrid grid) {
		return CompletableFuture.supplyAsync(() -> AircSegmenter.run(grid), pool());
	}

	public static synchronized void shutdown() {
		if (pool != null) pool.shutdownNow();
		pool = null;
	}
}
