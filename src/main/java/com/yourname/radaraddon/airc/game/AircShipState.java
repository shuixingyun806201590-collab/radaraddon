package com.yourname.radaraddon.airc.game;

import com.yourname.radaraddon.airc.AircTopology;

import java.util.concurrent.CompletableFuture;

/** AIRC-3: one ship's air chambers in the making (touched by its world's own thread only; the queries read {@link AircShipView}). */
final class AircShipState {
	final long shipId;
	Object ship;
	long[] chunks = new long[0];
	long seenTick, dirtyTick, builtTick = Long.MIN_VALUE, nextTryTick;
	/** The blocks changed since the scan in hand began (it is thrown away and begun again). */
	boolean dirty = true, changedDuringJob;
	AircScan scan;
	CompletableFuture<AircTopology> cutting;
	AircTopology topology;
	boolean[] flooded;
	AircShipView view;
	String note = "new";
	long jobStartNanos, lastJobMillis;

	AircShipState(long shipId) {
		this.shipId = shipId;
	}
}
