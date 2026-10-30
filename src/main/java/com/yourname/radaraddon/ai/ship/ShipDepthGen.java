package com.yourname.radaraddon.ai.ship;

/**
 * The generator side of one world's ShipDepthBook (PERF2-T): a synchronous probe on the server thread, an optional asynchronous one
 * (a worker answers later through ShipDepthBook.ready), and the per-tick probe charge the campaign aircraft share. Top-level interface.
 */
public interface ShipDepthGen {
	/** Generator height (OCEAN_FLOOR_WG: first free y above the floor) at block column (x, z), on the server thread. */
	double probe(int x, int z);

	/** Queue an asynchronous probe of block column (x, z); false when there is no worker or its queue is full. */
	boolean offer(int x, int z);

	/** One probe of the per-tick allowance was spent (sync or worker answer): keeps the campaign's shared generator count as it was. */
	void charge();

	/** A worker answer disagreed with the server thread's probe: stop the worker for good. */
	void mismatch(int x, int z, double worker, double sync);
}
