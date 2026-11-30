package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsAheadConfig;
import net.minecraft.world.level.ChunkPos;

/** Pace existing player-view work for a single braking rider until the first ticking chunks settle. */
final class RiderRecovery {
	private static final int MAX_TICKS = 60;
	private static final long MAX_NANOS = 3_000_000_000L;
	private static final int[] NEAR_DX = {0, 0, -1, 1, 0, -1, 1, -1, 1};
	private static final int[] NEAR_DZ = {0, -1, 0, 0, 1, -1, -1, 1, 1};
	private final RiderTrack owner;
	private final long armedAt;
	private final long[] pending = new long[8];
	private final long[] picks = new long[4];
	private final int[] scores = new int[4], priorities = new int[4], reasons = new int[4];
	private int active, count, room, credits, viewRoom, viewRadius, forwarded, returns;
	private int viewRange, aheadX, aheadZ;
	private int nearX, nearZ, stepX, stepZ, earlyViews;
	private int sentNearViews, sentNeighbourViews;
	private boolean nearView, earlyCentre;
	private long lastCentre = Long.MIN_VALUE / 2;
	private long startTick = -1, startNanos;

	RiderRecovery(RiderTrack owner, long tick) {
		this.owner = owner;
		this.armedAt = tick;
		owner.needsRecoveryPosition = true;
	}

	boolean running() { return startTick >= 0; }

	void inheritCentre(long key, long tick) {
		pending[active++] = key;
		returns++;
		earlyCentre = true;
		lastCentre = tick;
	}

	void turn(ChunkDemandWorld w, long tick, int range) {
		nearView = false;
		if (!VsAheadConfig.noNewChunks() || owner.dimension != w.dimension || !owner.keepsApproach(tick)
				|| RiderChunkGate.sharesRecoveryView(w.level, owner, range)) {
			finish(w, "rider_or_view_changed", tick);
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
		int feetX = (int) Math.floor(owner.brakeWorldX / 16), feetZ = (int) Math.floor(owner.brakeWorldZ / 16);
		stepX = Integer.compare(aheadX, feetX);
		stepZ = Integer.compare(aheadZ, feetZ);
		if (RiderChunkGate.stillTooFast(owner)) {
			if (running() || tick - armedAt > MAX_TICKS) finish(w, "high_speed", tick);
			else if (tick - armedAt < 24 && owner.brakeColumnCount > 0) {
				nearX = ChunkPos.getX(owner.brakeColumns[0]);
				nearZ = ChunkPos.getZ(owner.brakeColumns[0]);
				nearView = true;
				if (!earlyCentre) earlyCentre = returnForward(w, tick, true);
			}
			return;
		}
		long now = System.nanoTime();
		if (!running()) {
			startTick = tick;
			startNanos = now;
			trace("begin", tick);
		}
		int age = (int) (tick - startTick);
		if (age >= MAX_TICKS || now - startNanos >= MAX_NANOS || (w.held.isEmpty() && w.heldView.isEmpty() && active == 0)) {
			finish(w, "normal_budget", tick);
			return;
		}
		nearX = feetX;
		nearZ = feetZ;
		nearView = true;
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
		// A second forward centre may be needed after the first 5x5 moves behind the rider.
		// Allow it independently of ticking credit, with a hard two-centre ceiling and spacing.
		if (age < 20 && active == 1 && tick - lastCentre >= 8) returnForward(w, tick, false);
		int ceiling = age < 20 ? 2 : age < 40 ? 4 : pending.length;
		int capacity = Math.min(ceiling, 1 + credits);
		room = Math.min(Math.max(0, capacity - active), age < 20 ? 1 : age < 40 ? 2 : picks.length);
		viewRoom = credits == 0 ? 0 : age < 20 ? 1 : age < 40 ? 2 : 4;
		viewRadius = age < 20 ? 2 : age < 40 ? 4 : range;
		count = 0;
	}

	private boolean owned(ChunkDemandWorld w, int x, int z) {
		return Math.abs((long) x - owner.brakeViewX) <= w.vanillaRadius && Math.abs((long) z - owner.brakeViewZ) <= w.vanillaRadius;
	}

	private boolean returnForward(ChunkDemandWorld w, long tick, boolean early) {
		for (int i = 0; i < active; i++) {
			int x = ChunkPos.getX(pending[i]), z = ChunkPos.getZ(pending[i]);
			if (Math.abs((long)x - nearX) <= 1 && Math.abs((long)z - nearZ) <= 1
					&& Math.abs((long)x - nearX - stepX) <= 1 && Math.abs((long)z - nearZ - stepZ) <= 1) return false;
		}
		for (int offset = 1; offset >= 0; offset--) {
			int x = nearX + offset * stepX, z = nearZ + offset * stepZ;
			long key = ChunkPos.asLong(x, z);
			if (!owned(w, x, z) || !w.held.contains(key) || !ChunkDemand.knownAbsent(w, x, z, key)) continue;
			if (early && (!owner.beforeFullArea(x, z) || w.level.getChunkSource().hasChunk(x, z) || w.level.getChunkSource().getChunkNow(x, z) != null)) continue;
			int priority = (int) Math.min(32, Math.max(Math.abs((long)x - owner.brakeViewX), Math.abs((long)z - owner.brakeViewZ)));
			if (ChunkDemand.replayOne(w, key, priority, 5)) {
				pending[active++] = key;
				returns++;
				lastCentre = tick;
				if (BrakeTerrain.TRACE) RadarAddonMod.LOGGER.info("[ChunkDemand] recovery forward natural ({}, {}) near ({}, {}) early {} tick {}", x, z, nearX, nearZ, early, tick);
				return true;
			}
		}
		return false;
	}

	void returnNearViews(ChunkDemandWorld w, long tick, int room) {
		boolean early = !running();
		int limit = Math.min(room, early ? Math.min(3, 12 - earlyViews) : 4);
		if (!nearView || limit <= 0) return;
		int sent = 0;
		for (int pass = 0; pass < 2; pass++) {
			int cx = nearX + pass * stepX, cz = nearZ + pass * stepZ;
			for (int i = 0; i < NEAR_DX.length; i++) {
				int x = cx + NEAR_DX[i], z = cz + NEAR_DZ[i];
				if (pass == 1 && Math.abs(x - nearX) <= 1 && Math.abs(z - nearZ) <= 1) continue;
				if (owned(w, x, z) && ChunkDemand.returnNearView(w, x, z, tick, early)) {
					if (early) earlyViews++;
					sentNearViews++;
					if (++sent == limit) return;
				}
			}
		}
		// Embeddium section creation needs block and light data for the eight neighbouring columns.
		// Use only the remainder of the same allowance, after the visible cells and the next row.
		for (int pass = 0; pass < 2; pass++) {
			int cx = nearX + pass * stepX, cz = nearZ + pass * stepZ;
			for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
				if (Math.max(Math.abs(dx), Math.abs(dz)) != 2) continue;
				int x = cx + dx, z = cz + dz;
				if (pass == 1 && Math.abs(x - nearX) <= 2 && Math.abs(z - nearZ) <= 2) continue;
				if (owned(w, x, z) && ChunkDemand.returnNearView(w, x, z, tick, early)) {
					if (early) earlyViews++;
					sentNeighbourViews++;
					if (++sent == limit) return;
				}
			}
		}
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
				lastCentre = RiderChunkGate.ticks();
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
		if (BrakeTerrain.TRACE) RadarAddonMod.LOGGER.info("[ChunkDemand] recovery {} tick {} centres {} ticking {} pending {} nano {} nearViews {} neighbourViews {}",
				why, tick, returns, credits, active, System.nanoTime(), sentNearViews, sentNeighbourViews);
	}
}
