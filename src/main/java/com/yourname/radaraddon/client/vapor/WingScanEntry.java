package com.yourname.radaraddon.client.vapor;

/** VAPOR-1: one ship's wing cache and its sliced scan in progress (see {@link WingScan}). Plain mutable data. */
public final class WingScanEntry {
	public final long id;
	/** Shipyard block range scanned: min corner and size (blocks). */
	public int minX, minY, minZ, sx, sy, sz;
	public boolean boundsKnown;
	/** Last finished extraction; null before the first scan finishes. {@link WingGeometry#NONE} = not an aircraft. */
	public WingGeometry geometry;
	public long hash;
	public long doneTick = Long.MIN_VALUE, seenTick;
	/** The scan in progress (null when idle) and where it is. */
	public WingGrid grid;
	public int cursor, blocks, missingChunks;
	public long scanNanos, maxTickNanos;
	public int scanTicks;
	/** Last finished scan, for the read-out. */
	public double lastScanMs, lastMaxTickMs, lastExtractMs;
	public int lastScanTicks, lastBlocks, lastMissingChunks;
	public boolean tooBig;
	/** Card §7: chord and span exchanged (the ship flies along its shorter horizontal extent); a re-scan applying it is due. */
	public boolean swapped, swapPending;
	public int previousBlocks;
	/** VAPOR-1b: the last finished grid (parts re-extract it with the aircraft's axes) and a counter of finished scans. */
	public WingGrid lastGrid;
	public int version;

	public WingScanEntry(long id) {
		this.id = id;
	}

	public boolean scanning() { return grid != null; }
}
