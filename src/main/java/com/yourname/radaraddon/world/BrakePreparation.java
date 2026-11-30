package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsAheadConfig;
import net.minecraft.world.level.ChunkPos;

/** One braking episode per dimension. At most four distinct columns are started, even if predictions move. */
final class BrakePreparation {
	private final RiderTrack owner;
	private final long started;
	private final int seedX, seedZ;
	private final BrakeTerrain[] columns = new BrakeTerrain[4];
	private int count;
	private int traceChecks;
	private boolean recoveryStarted;

	private BrakePreparation(RiderTrack owner, long tick, int x, int z) {
		this.owner = owner;
		this.started = tick;
		this.seedX = x;
		this.seedZ = z;
	}

	static void start(ChunkDemandWorld w, RiderTrack owner, int x, int z, int viewX, int viewZ, long tick) {
		BrakePreparation p = new BrakePreparation(owner, tick, x, z);
		p.add(w, x, z, viewX, viewZ, tick);
		p.refresh(w, viewX, viewZ, tick);
		// Preparation and normal view recovery are independent. A forecast may lead the tracker's actual view.
		var demand = p.count > 0 || w.primeOwner == owner
				? ChunkDemand.HeldRiderDemand.COLD : ChunkDemand.heldRiderDemand(w, viewX, viewZ);
		if (p.count == 0 && BrakeTerrain.TRACE) RadarAddonMod.LOGGER.info("[ChunkDemand] brake empty footprint tick {} view ({}, {}) held total {} rider demand {}",
				tick, viewX, viewZ, w.held.size(), demand);
		if (demand == ChunkDemand.HeldRiderDemand.NONE) return;
		w.brake = p;
		w.lastBrake = tick;
		owner.needsBrakePosition = true;
		if (demand == ChunkDemand.HeldRiderDemand.COLD) p.startRecovery(w, tick);
		if (BrakeTerrain.TRACE) {
			owner.brakeTraceUntil = w.traceBrakeUntil = tick + 80;
			w.traceReadCount = 0;
			if (w.traceBrakeColumns == null) w.traceBrakeColumns = new long[4];
			p.recordColumns(w);
		}
	}

	private void startRecovery(ChunkDemandWorld w, long tick) {
		if (w.recovery != null) w.recovery.finish(w, "new_episode", tick);
		w.recovery = new RiderRecovery(owner, started);
		if (w.primeOwner == owner) {
			w.recovery.inheritCentre(w.primeKey, w.primeTick);
			w.primeOwner = null;
		}
		recoveryStarted = true;
	}

	private void recordColumns(ChunkDemandWorld w) {
		for (int i = 0; i < count; i++) w.traceBrakeColumns[i] = columns[i].key;
		w.traceBrakeCount = count;
	}

	private void refresh(ChunkDemandWorld w, int viewX, int viewZ, long tick) {
		for (int i = 0; i < owner.brakeColumnCount && count < columns.length; i++) {
			long k = owner.brakeColumns[i];
			add(w, ChunkPos.getX(k), ChunkPos.getZ(k), viewX, viewZ, tick);
		}
	}

	private void add(ChunkDemandWorld w, int x, int z, int viewX, int viewZ, long tick) {
		if (count == columns.length || Math.abs((long) seedX - x) > 1 || Math.abs((long) seedZ - z) > 1) return;
		for (int i = 0; i < count; i++) {
			long k = columns[i].key;
			if (k == ChunkPos.asLong(x, z) || Math.abs((long) ChunkPos.getX(k) - x) > 1 || Math.abs((long) ChunkPos.getZ(k) - z) > 1) return;
		}
		if (!ChunkDemand.preparable(w, x, z, viewX, viewZ)) {
			if (BrakeTerrain.TRACE && traceChecks++ < 4) {
				var cache = w.level.getChunkSource();
				long key = ChunkPos.asLong(x, z);
				RadarAddonMod.LOGGER.info("[ChunkDemand] brake deferred ({}, {}) tick {} view ({}, {}) ownerDistance {} radius {} held {} pendingOrFull {} resident {} knownAbsent {} viewerBits {}",
						x, z, tick, viewX, viewZ, Math.max(Math.abs((long) x - viewX), Math.abs((long) z - viewZ)), w.vanillaRadius,
						w.held.contains(key), cache.hasChunk(x, z), cache.getChunkNow(x, z) != null,
						ChunkDemand.knownAbsent(w, x, z, key), RiderChunkGate.viewers(w.dimension, x, z, w.view));
			}
			return;
		}
		columns[count++] = BrakeTerrain.start(w, new ChunkPos(x, z), owner, tick);
	}

	void poll(ChunkDemandWorld w, long tick) {
		if (owner.dimension != w.dimension || !owner.keepsApproach(tick) || !VsAheadConfig.noNewChunks()
				|| RiderChunkGate.sharesRecoveryView(w.level, owner, w.view)) {
			close(w, "rider_or_view_changed", tick);
			return;
		}
		// Reconsider the measured footprint while the aircraft is still actually braking. A noisy forecast
		// can never start a fifth cell or grow the initial footprint past two cells on either axis.
		boolean retry = tick - started < 24 && RiderChunkGate.stillTooFast(owner) && !w.held.isEmpty();
		if (count < columns.length && retry && (tick & 1) == 0) {
			int previous = count;
			refresh(w, owner.brakeViewX, owner.brakeViewZ, tick);
			if (!recoveryStarted && (count > 0 || ChunkDemand.heldRiderDemand(w, owner.brakeViewX, owner.brakeViewZ) == ChunkDemand.HeldRiderDemand.COLD)) startRecovery(w, tick);
			if (BrakeTerrain.TRACE && previous != count) recordColumns(w);
		}
		boolean active = false;
		int promotions = 0;
		for (int i = 0; i < count; i++) {
			BrakeTerrain c = columns[i];
			if (c.active) {
				boolean wasFull = c.promotingFull();
				c.poll(w, tick, promotions < 2);
				if (!wasFull && c.promotingFull()) promotions++;
			}
			active |= c.active;
		}
		if (!active && !(count == 0 && retry)) release(w);
	}

	BrakeTerrain get(long key) {
		for (int i = 0; i < count; i++) if (columns[i].key == key && columns[i].active) return columns[i];
		return null;
	}

	void traceRead(int x, int z, net.minecraft.world.level.chunk.ChunkStatus status, boolean create, boolean pendingFull) {
		if (count == 0) return;
		BrakeTerrain nearest = get(ChunkPos.asLong(x, z));
		if (nearest == null) nearest = columns[0];
		nearest.traceRead(x, z, status, create, pendingFull);
	}

	void close(ChunkDemandWorld w, String phase, long tick) {
		for (int i = 0; i < count; i++) if (columns[i].active) columns[i].close(w, phase, tick);
		release(w);
	}

	private void release(ChunkDemandWorld w) {
		owner.needsBrakePosition = false;
		w.brake = null;
	}
}
