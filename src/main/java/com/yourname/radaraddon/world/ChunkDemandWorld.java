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
	// Scratch space for one vanilla hand-back pass. The vanilla throttle has distance priorities 0..32.
	static final int REPLAYS_PER_TURN = 24;
    int terrainPressure;
	final int[] replayCounts = new int[33];
	final long[] replayKeys = new long[33 * REPLAYS_PER_TURN];
	final byte[] replayReasons = new byte[33 * REPLAYS_PER_TURN];
	long lastBrake = Long.MIN_VALUE / 2;
	BrakePreparation brake;
	RiderRecovery recovery;
	RiderTrack primeOwner;
	long primeKey, primeTick;
	long[] traceBrakeColumns;
	int traceBrakeCount, traceReadCount;
	long traceBrakeUntil, traceReadKey;
	/**
	 * View chunks another mod's own view tickets (C2ME's "no tick" view distance) were to be put on and were not: the ticket of
	 * each, to be put there after all once the reason is gone. And the world's distance manager, once such a ticket was seen.
	 */
	public final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<Object> heldView = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
	public Object manager;
	/** Handing those back, nearest first: how far from a player's view centre they may be this turn. */
	public int ring;
	public long heldViewEver, releasedViewEver;
	/** Those handed back and not loaded yet, and the tick each was handed back at: no more than a few are out at a time. */
	public final Long2LongOpenHashMap handedAt = new Long2LongOpenHashMap();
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
    // Positive evidence for virtual flight; partial saves and failed reads are never evidence of absence.
    final Long2LongOpenHashMap absent = new Long2LongOpenHashMap();
    final LongOpenHashSet previouslyUnloaded = new LongOpenHashSet();
    boolean priorHistoryFull;
	/** Chunks being looked up on disk. */
	public final LongOpenHashSet asked = new LongOpenHashSet();
	/** From the storage thread: chunk position, 1 saved whole / 0 not / -1 the look-up failed. */
	public final ConcurrentLinkedQueue<long[]> results = new ConcurrentLinkedQueue<>();
	public long turned = -1, viewAt = -1;
	public int view;
	int vanillaRadius = -1;
	public int askedThisTick;
	public long heldEver, releasedEver, lookedUp, lookUpsFailed;
	/** Why what was held back was handed back, counted: see ChunkDemand.why. */
	public final long[] releasedWhy = new long[6];

	public ChunkDemandWorld(ServerLevel level) {
		this.level = level;
		this.dimension = level.dimension().hashCode();
	}
}
