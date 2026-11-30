package com.yourname.radaraddon.world;

import net.minecraft.world.level.ChunkPos;

/** One braking episode per dimension. At most four distinct columns are started, even if predictions move. */
final class BrakePreparation {
	private final RiderTrack owner;
	private final long started;
	private final BrakeTerrain[] columns = new BrakeTerrain[4];
	private int count;

	private BrakePreparation(RiderTrack owner, long tick) {
		this.owner = owner;
		this.started = tick;
	}

	static void start(ChunkDemandWorld w, RiderTrack owner, int x, int z, int viewX, int viewZ, long tick) {
		BrakePreparation p = new BrakePreparation(owner, tick);
		p.add(w, x, z, viewX, viewZ, tick);
		p.refresh(w, viewX, viewZ, tick);
		if (p.count == 0) return;
		w.brake = p;
		w.lastBrake = tick;
		owner.needsBrakePosition = true;
		if (w.recovery != null) w.recovery.finish(w, "new_episode", tick);
		w.recovery = new RiderRecovery(owner, tick);
		if (BrakeTerrain.TRACE) {
			owner.brakeTraceUntil = w.traceBrakeUntil = tick + 80;
			w.traceReadCount = 0;
			if (w.traceBrakeColumns == null) w.traceBrakeColumns = new long[4];
			p.recordColumns(w);
		}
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
		if (count == columns.length) return;
		for (int i = 0; i < count; i++) {
			long k = columns[i].key;
			if (k == ChunkPos.asLong(x, z) || Math.abs((long) ChunkPos.getX(k) - x) > 1 || Math.abs((long) ChunkPos.getZ(k) - z) > 1) return;
		}
		if (!ChunkDemand.preparable(w, x, z, viewX, viewZ)) return;
		columns[count++] = BrakeTerrain.start(w, new ChunkPos(x, z), owner, tick);
	}

	void poll(ChunkDemandWorld w, long tick) {
		// Reconsider the measured footprint while the aircraft is still actually braking. A noisy forecast
		// can never start a fifth cell or grow the initial footprint past two cells on either axis.
		if (count < columns.length && tick - started < 24 && (tick & 1) == 0 && owner.keepsApproach(tick)) {
			int previous = count;
			refresh(w, owner.brakeViewX, owner.brakeViewZ, tick);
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
		if (!active) release(w);
	}

	BrakeTerrain get(long key) {
		for (int i = 0; i < count; i++) if (columns[i].key == key && columns[i].active) return columns[i];
		return null;
	}

	void traceRead(int x, int z, net.minecraft.world.level.chunk.ChunkStatus status, boolean create, boolean pendingFull) {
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
