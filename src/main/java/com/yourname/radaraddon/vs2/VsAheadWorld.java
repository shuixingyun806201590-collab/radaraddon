package com.yourname.radaraddon.vs2;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.server.level.ServerLevel;

import java.lang.ref.WeakReference;
import java.util.concurrent.ConcurrentLinkedQueue;

/** VSPEED-2: what "terrain ahead" keeps for one world. Touched on the server's thread only, but for `ready`. */
public final class VsAheadWorld {
	public final WeakReference<ServerLevel> level;
	public final VsAheadProxy proxy;
	public final VsAheadPreparation preparation;
	public final VsAheadTiming prepareTime=new VsAheadTiming();
	public long preparedSections, inlineSections;
	public final Long2ObjectOpenHashMap<VsAheadHeld> held = new Long2ObjectOpenHashMap<>();
	public final ConcurrentLinkedQueue<VsAheadColumn> ready = new ConcurrentLinkedQueue<>();
	/** The lanes of this tick, a ship each (kept from tick to tick: no garbage), how long each is, and how low each ship can come. */
	public final java.util.List<long[]> lanes = new java.util.ArrayList<>();
	public int[] laneCount = new int[8], laneLow = new int[8];
	/** Is the ship of each lane fast now (its lane runs ahead of it), and the jobs handed to the workers so far (their order). */
	public boolean[] laneFast = new boolean[8];
	// Only publish coverage after a successful pass and only for the
	// near-term corridor, never from the ship's measured speed alone.
	public long[] coveredLane = new long[8];
	public final it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap coveredAt = new it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap();
	public long jobs2;
	/** Ship id to the last tick it was fast. */
	public final it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap lastFast = new it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap();
	/** Ships too fast for chunks to be made about them (the config's noNewChunksSpeed): when each was last seen so. */
	public final it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap lastTooFast = new it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap();
	public int pending, fastShips;
	/** Missing lane entries due within one second; includes overlapping lanes. Server thread only. */
	public int urgentMissing, urgentPeak;
	public long giveMaxNs, askMaxNs, promoted, cancelledQueued, coalescedLow, incompleteRetry;
	public final VsAheadTiming queueTime=new VsAheadTiming(), readyTime=new VsAheadTiming(), fillTime=new VsAheadTiming(), classifyTime=new VsAheadTiming(), submitTime=new VsAheadTiming(), buildTime=new VsAheadTiming();
	/** The fast ships' columns this tick (chunk x, chunk z), for the chunk gate; and whether any were told last tick. */
	public int[] hot = new int[16];
	public boolean hadHot, retiring;
	public long retireRetryAt;
	public long asked, given, sectionsEmpty, sectionsDense, removed, takenByVs, failed, jobNanos, jobs;
	/** Of those: columns whose ground had to be worked out block by block, and the time they took; the longest any column took. */
	public long fullJobs, fullNanos, worstNanos;

	public VsAheadWorld(ServerLevel level) {
		this.level = new WeakReference<>(level);
		this.proxy = new VsAheadProxy(level);
		var core=org.valkyrienskies.mod.common.VSGameUtilsKt.getVsCore();
		var kinds=core.getBlockTypes();
		preparation=new VsAheadPreparation(core::newDenseTerrainUpdateBuilder,kinds.getAir(),kinds.getSolid(),kinds.getWater(),kinds.getLava());
	}
}
