package com.yourname.radaraddon.client.vapor;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** VAPOR-3D: one daemon worker thread for the aero jobs (pure computation, no game objects; card §2). */
final class VaporAeroWorker {
	private static ExecutorService pool;

	private VaporAeroWorker() {}

	static synchronized Future<VaporAeroResult> submit(VaporAeroJob job) {
		if (pool == null) {
			pool = Executors.newSingleThreadExecutor(r -> {
				Thread t = new Thread(r, "radaraddon-vapor-aero");
				t.setDaemon(true);
				t.setPriority(Thread.MIN_PRIORITY + 1);
				return t;
			});
		}
		return pool.submit(job);
	}
}
