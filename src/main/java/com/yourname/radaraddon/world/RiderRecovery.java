package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsAheadConfig;
import net.minecraft.world.level.ChunkPos;

/** Pace existing player-view work for a single braking rider until the first ticking chunks settle. */
final class RiderRecovery {
	private static final int MAX_TICKS = 60;
	private static final long MAX_NANOS = 3_000_000_000L;
	private final RiderTrack owner;
	private final long armedAt;
	private final long[] pending = new long[8];
	private final long[] picks = new long[4];
	private final int[] scores = new int[4], priorities = new int[4], reasons = new int[4];
	private int active, count, room, credits, viewRoom, viewRadius, forwarded, returns;
	private int viewRange, aheadX, aheadZ;
	private long startTick = -1, startNanos;

	RiderRecovery(RiderTrack owner, long tick) {
		this.owner = owner;
		this.armedAt = tick;
		owner.needsRecoveryPosition = true;
	}

	boolean running() { return startTick >= 0; }

	void turn(ChunkDemandWorld w, long tick, int range) {
		if (!VsAheadConfig.noNewChunks() || !owner.keepsApproach(tick) || RiderChunkGate.sharesRecoveryView(w.level, owner, range)) {
			finish(w, "rider_or_view_changed", tick);
			return;
		}
		if (RiderChunkGate.stillTooFast(owner)) {
			if (running() || tick - armedAt > MAX_TICKS) finish(w, "high_speed", tick);
			return;
		}
		long now = System.nanoTime();
		if (!running()) {
			startTick = tick;
			startNanos = now;
			trace("begin", tick);
		}
		int age = (int) (tick - startTick);
		if (age >= MAX_TICKS || now - startNanos >= MAX_NANOS || (w.held.isEmpty() && active == 0)) {
			finish(w, "normal_budget", tick);
			return;
		}
		viewRange = range;
		aheadX = owner.recoveryChunk(true);
		aheadZ = owner.recoveryChunk(false);
		if (!Double.isFinite(owner.brakeWorldX) || !Double.isFinite(owner.brakeWorldZ)
				|| Math.abs((long) aheadX - owner.brakeViewX) > range + 2 || Math.abs((long) aheadZ - owner.brakeViewZ) > range + 2) {
			finish(w, "left_natural_view", tick);
			return;
		}
		for (int i = active - 1; i >= 0; i--) {
			long k = pending[i];
			boolean ticking;
			try {
				var holder = ChunkSendSpread.visibleHolder(w.level.getChunkSource().chunkMap, k);
				ticking = holder != null && holder.getTickingChunk() != null;
			} catch (ReflectiveOperationException | RuntimeException ex) {
				finish(w, "unobservable_holder", tick);
				return;
			}
			if (ticking) {
				pending[i] = pending[--active];
				credits++;
			}
		}
		int ceiling = age < 20 ? 2 : age < 40 ? 4 : pending.length;
		int capacity = Math.min(ceiling, 1 + credits);
		room = Math.min(Math.max(0, capacity - active), age < 20 ? 1 : age < 40 ? 2 : picks.length);
		viewRoom = credits == 0 ? 0 : age < 20 ? 1 : age < 40 ? 2 : 4;
		viewRadius = age < 20 ? 2 : age < 40 ? 4 : range;
		count = 0;
	}

	boolean local(int cx, int cz) {
		return running() && Math.abs((long) owner.brakeViewX - cx) <= viewRange && Math.abs((long) owner.brakeViewZ - cz) <= viewRange;
	}

	boolean canReturnView(int cx, int cz) {
		return viewRoom > 0 && Math.abs((long) aheadX - cx) <= viewRadius && Math.abs((long) aheadZ - cz) <= viewRadius;
	}

	void returnedView() { viewRoom--; }

	void offer(long key, int cx, int cz, int priority, int reason) {
		if (room == 0) return;
		int dx = cx - aheadX, dz = cz - aheadZ;
		int score = dx * dx + dz * dz;
		int slot = count;
		while (slot > 0 && (score < scores[slot - 1] || (score == scores[slot - 1] && priority < priorities[slot - 1]))) slot--;
		if (slot == room) return;
		if (count < room) count++;
		for (int i = count - 1; i > slot; i--) {
			picks[i] = picks[i-1]; scores[i] = scores[i-1]; priorities[i] = priorities[i-1]; reasons[i] = reasons[i-1];
		}
		picks[slot] = key; scores[slot] = score; priorities[slot] = priority; reasons[slot] = reason;
	}

	int returnPlayer(ChunkDemandWorld w) {
		int sent = 0;
		for (int i = 0; i < count; i++) {
			long k = picks[i];
			if (ChunkDemand.replayOne(w, k, priorities[i], reasons[i])) {
				pending[active++] = k;
				returns++;
				sent++;
				if (BrakeTerrain.TRACE && forwarded++ < 4) RadarAddonMod.LOGGER.info("[ChunkDemand] recovery natural centre ({}, {}) look ({}, {}) outstanding {} ready {} tick {} nano {}",
						ChunkPos.getX(k), ChunkPos.getZ(k), aheadX, aheadZ, active, credits, RiderChunkGate.ticks(), System.nanoTime());
			}
		}
		return sent;
	}

	void removed(long key) {
		for (int i = 0; i < active; i++) if (pending[i] == key) { pending[i] = pending[--active]; return; }
	}

	void finish(ChunkDemandWorld w, String why, long tick) {
		owner.needsRecoveryPosition = false;
		w.recovery = null;
		trace(why, tick);
	}

	private void trace(String why, long tick) {
		if (BrakeTerrain.TRACE) RadarAddonMod.LOGGER.info("[ChunkDemand] recovery {} tick {} centres {} ticking {} pending {} nano {}", why, tick, returns, credits, active, System.nanoTime());
	}
}
