package com.yourname.radaraddon.vs2;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.server.level.ServerLevel;

import java.lang.ref.WeakReference;
import java.util.concurrent.ConcurrentLinkedQueue;

/** VSPEED-2: what "terrain ahead" keeps for one world. Touched on the server's thread only, but for `ready`. */
public final class VsAheadWorld {
	public final WeakReference<ServerLevel> level;
	public final VsAheadProxy proxy;
	public final Long2ObjectOpenHashMap<VsAheadHeld> held = new Long2ObjectOpenHashMap<>();
	public final ConcurrentLinkedQueue<VsAheadColumn> ready = new ConcurrentLinkedQueue<>();
	/** The lanes of this tick, a ship each (kept from tick to tick: no garbage), how long each is, and how low each ship can come. */
	public final java.util.List<long[]> lanes = new java.util.ArrayList<>();
	public int[] laneCount = new int[8], laneLow = new int[8];
	/** Ship id to the last tick it was fast. */
	public final it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap lastFast = new it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap();
	/** Ships too fast for chunks to be made about them (the config's noNewChunksSpeed): when each was last seen so. */
	public final it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap lastTooFast = new it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap();
	public int pending, fastShips;
	/** The fast ships' columns this tick (chunk x, chunk z), for the chunk gate; and whether any were told last tick. */
	public int[] hot = new int[16];
	public boolean hadHot;
	public long asked, given, sectionsEmpty, sectionsDense, removed, takenByVs, failed, jobNanos, jobs;

	public VsAheadWorld(ServerLevel level) {
		this.level = new WeakReference<>(level);
		this.proxy = new VsAheadProxy(level);
	}
}
