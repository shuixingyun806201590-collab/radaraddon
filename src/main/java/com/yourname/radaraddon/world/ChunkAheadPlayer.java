package com.yourname.radaraddon.world;

/** VSPEED-3b: what {@link ChunkSendAhead} keeps for one player. Data only (top-level: it lives across server ticks). */
public final class ChunkAheadPlayer {
	public final ChunkAheadTable table = new ChunkAheadTable();
	/** The world the table is of (identity); the cache radius last told to the client (0: none, vanilla's stands). */
	public Object world;
	public int radiusTold, viewTold;
	/** Where the player was, by tick, for the heading: a ring of HISTORY places. */
	public static final int HISTORY = 10;
	public final double[] xs = new double[HISTORY], zs = new double[HISTORY];
	public int seen;
	public final ChunkSendOwed window = new ChunkSendOwed();
}
