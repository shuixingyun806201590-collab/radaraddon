package com.yourname.radaraddon.world;

/**
 * VSPEED-3: one player's chunks owed ({@link ChunkSendQueue}), the world they are of, and since when it is no longer too
 * fast. No game types (tools/ai/test_chunk_send_spread.py runs it as it is).
 * <p>
 * Spread out: while too fast, and for AFTER ns and AFTER_TICKS ticks after (both must have gone: a server that stood still
 * has not seen anybody slow down, as RiderChunkGate has it). What is owed when that ends is still sent at the same pace.
 */
public final class ChunkSendOwed {
	public static final long AFTER = 5_000_000_000L;
	public static final int AFTER_TICKS = 100;
	public final ChunkSendQueue queue = new ChunkSendQueue();
	/** The world the owed chunks are of (compared by identity). */
	public Object world;
	private long fastAt = Long.MIN_VALUE, fastTick = Long.MIN_VALUE;

	/** Are this player's new chunks spread out now? `tooFast`: as RiderChunkGate has it this moment. */
	public boolean spread(boolean tooFast, long now, long tick) {
		if (tooFast) {
			fastAt = now;
			fastTick = tick;
			return true;
		}
		return fastAt != Long.MIN_VALUE && (now - fastAt < AFTER || tick - fastTick < AFTER_TICKS);
	}

	/** Nothing owed and no longer spread: may be forgotten. */
	public boolean idle(long now, long tick) {
		return queue.size() == 0 && !spread(false, now, tick);
	}
}
