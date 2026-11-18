package com.yourname.radaraddon.world;

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.server.level.ServerLevel;

import java.util.concurrent.ConcurrentLinkedQueue;

/** VSPEED-2, {@link ChunkDemand}: what is known and held back in one world. Server thread, but for {@link #results}. */
public final class ChunkDemandWorld {
	public final ServerLevel level;
	public final int dimension;
	/** The world's player ticket tracker (vanilla's), once it has been seen. */
	public Object tracker;
	/** View chunks vanilla wants a player ticket on and has not been given one for. */
	public final LongOpenHashSet held = new LongOpenHashSet();
	/** Chunks known to be saved whole (or loaded whole): for good. */
	public final LongOpenHashSet whole = new LongOpenHashSet();
	/** Chunks known not to be, and until which tick that is taken for true. */
	public final Long2LongOpenHashMap not = new Long2LongOpenHashMap();
	/** Chunks whose whole neighbourhood is saved whole: for good; and those where it is not, until a tick. */
	public final LongOpenHashSet areaWhole = new LongOpenHashSet();
	public final Long2LongOpenHashMap areaNot = new Long2LongOpenHashMap();
	/** Regions: when each was last asked of the disk, and whether its file was there (see ChunkDemand.region). */
	public final Long2LongOpenHashMap regions = new Long2LongOpenHashMap();
	public java.nio.file.Path regionDir;
	/** Chunks being looked up on disk. */
	public final LongOpenHashSet asked = new LongOpenHashSet();
	/** From the storage thread: chunk position, 1 saved whole / 0 not / -1 the look-up failed. */
	public final ConcurrentLinkedQueue<long[]> results = new ConcurrentLinkedQueue<>();
	public long turned = -1, viewAt = -1;
	public int view;
	public int askedThisTick;
	public long heldEver, releasedEver, lookedUp, lookUpsFailed;

	public ChunkDemandWorld(ServerLevel level) {
		this.level = level;
		this.dimension = level.dimension().hashCode();
	}
}
