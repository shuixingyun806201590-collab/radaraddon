package com.yourname.radaraddon.wreck;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;

/** 一堆海底残骸。顶层类，不嵌进 tick。 */
public final class AiWreckSite {

	public String dim = "";
	public long expireGameTime;
	public int admiralLeft;
	public int slateburgLeft;
	public boolean placing;
	public int fishToken;
	/** 这一堆要生成的鱼。0 表示还没定。 */
	public int fishWant;
	public boolean anchorReady;
	public double anchorX;
	public double anchorY;
	public double anchorZ;
	public final LongArrayList pos = new LongArrayList();
	public final IntArrayList state = new IntArrayList();
	/** 0 表示到期拆成空气；非 0 是挖掉或填掉之前的方块。 */
	public final IntArrayList prior = new IntArrayList();
	public final LongOpenHashSet crates = new LongOpenHashSet();
	public final LongOpenHashSet inside = new LongOpenHashSet();
	public final LongOpenHashSet lamps = new LongOpenHashSet();
	public final Long2IntOpenHashMap index = new Long2IntOpenHashMap();
	/**
	 * Chunk bounds of every cell ever added (PERF-1, spark w3zWH1LOrx: onChunkLoad walked every cell of every expired site on each
	 * chunk load, 1.4 % of the server). Only grows, so a chunk outside it holds no cell. Not saved: load re-adds every cell.
	 */
	private int minCx = Integer.MAX_VALUE, minCz = Integer.MAX_VALUE, maxCx = Integer.MIN_VALUE, maxCz = Integer.MIN_VALUE;

	public AiWreckSite() {
		index.defaultReturnValue(-1);
	}

	/** False when no cell of this site can be in chunk (cx, cz). */
	public boolean mayTouchChunk(int cx, int cz) {
		return cx >= minCx && cx <= maxCx && cz >= minCz && cz <= maxCz;
	}

	public void add(long packed, int stateId, boolean crate, boolean insideCrate) {
		add(packed, stateId, crate, insideCrate, 0);
	}

	public void add(long packed, int stateId, boolean crate, boolean insideCrate, int priorState) {
		int at = index.get(packed);
		if (at >= 0) {
			if (crate && at < state.size()) {
				state.set(at, stateId);
				crates.add(packed);
				if (insideCrate) inside.add(packed);
			}
			return;
		}
		index.put(packed, pos.size());
		pos.add(packed);
		int cx = BlockPos.getX(packed) >> 4, cz = BlockPos.getZ(packed) >> 4;
		if (cx < minCx) minCx = cx;
		if (cx > maxCx) maxCx = cx;
		if (cz < minCz) minCz = cz;
		if (cz > maxCz) maxCz = cz;
		state.add(stateId);
		prior.add(priorState);
		if (crate) crates.add(packed);
		if (insideCrate) inside.add(packed);
	}

	public void removeAt(int i) {
		int last = pos.size() - 1;
		if (i < 0 || i > last) return;
		long packed = pos.getLong(i);
		if (i != last) {
			long tailPos = pos.getLong(last);
			int tailState = state.getInt(last);
			int tailPrior = last < prior.size() ? prior.getInt(last) : 0;
			pos.set(i, tailPos);
			state.set(i, tailState);
			if (i < prior.size()) prior.set(i, tailPrior);
			index.put(tailPos, i);
		}
		pos.removeLong(last);
		state.removeInt(last);
		if (!prior.isEmpty()) prior.removeInt(prior.size() - 1);
		index.remove(packed);
		crates.remove(packed);
		inside.remove(packed);
		lamps.remove(packed);
	}
}
