package com.yourname.radaraddon.world;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.LongConsumer;

/**
 * VSPEED-3b (Fable review 11-23): changes to chunks reported off the server thread, kept until the server thread takes them
 * ({@link ChunkSendAhead}: at the head of its tick and before each spare), never dropped: a change dropped is a chunk the client
 * would keep as it was sent ahead. No game types (tools/ai/test_chunk_send_spread.py runs it as it is).
 */
public final class ChunkAheadPending {
	private final ConcurrentLinkedQueue<Long> keys = new ConcurrentLinkedQueue<>();

	/** Any thread. */
	public void add(long key) {
		keys.add(key);
	}

	/** The server thread: every change kept so far, in the order reported. */
	public int drain(LongConsumer to) {
		int n = 0;
		Long k;
		while ((k = keys.poll()) != null) {
			to.accept(k);
			n++;
		}
		return n;
	}
}
