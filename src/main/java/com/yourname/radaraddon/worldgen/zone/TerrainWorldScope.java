package com.yourname.radaraddon.worldgen.zone;

/** One thread's nested binding. Close it on the creating thread with try-with-resources. */
public final class TerrainWorldScope implements AutoCloseable {
	private final TerrainWorldSnapshot snapshot;
	private final TerrainWorldScope previous;
	private final Thread thread;
	private boolean closed;

	TerrainWorldScope(TerrainWorldSnapshot snapshot, TerrainWorldScope previous) {
		this.snapshot = snapshot;
		this.previous = previous;
		this.thread = Thread.currentThread();
	}

	/** Private to synchronous sample evaluation. Never returned by bind(), never closed, never retains a thread. */
	TerrainWorldScope(TerrainWorldSnapshot snapshot) {
		this.snapshot = snapshot;
		this.previous = null;
		this.thread = null;
	}

	TerrainWorldSnapshot snapshot() { return snapshot; }

	@Override
	public void close() {
		if (Thread.currentThread() != thread) throw new IllegalStateException("Terrain scope closed by another thread");
		if (closed) return;
		TerrainWorldSnapshot.close(this, previous);
		closed = true;
	}
}
