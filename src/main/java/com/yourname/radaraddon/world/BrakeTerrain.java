package com.yourname.radaraddon.world;

import com.mojang.datafixers.util.Either;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsAheadConfig;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;

import java.util.Comparator;
import java.util.concurrent.CompletableFuture;

/** Prepare one predicted column, then make that column accessible without ticking it. Server thread only. */
final class BrakeTerrain {
	private static final ChunkStatus STAGE = ChunkStatus.INITIALIZE_LIGHT;
	private static final int LEVEL = ChunkLevel.byStatus(STAGE);
	private static final int FULL = ChunkLevel.byStatus(ChunkStatus.FULL);
	private static final int LIFETIME = 60;
	private static final TicketType<ChunkPos> TICKET = TicketType.create("radar_braking_terrain",
			Comparator.comparingLong(ChunkPos::toLong), LIFETIME + 2);
	static final boolean TRACE = Boolean.getBoolean("hse.transitionDiagnostics");
	final long key;
	private final ChunkPos pos;
	private final RiderTrack owner;
	private final long start;
	private CompletableFuture<Either<ChunkAccess, ChunkHolder.ChunkLoadingFailure>> future;
	boolean handedBack;
	private boolean terrainReady, fullTicket, fullReady, stageTicket = true;
	private boolean sawFull, sawBiomes;

	private BrakeTerrain(ChunkPos pos, RiderTrack owner, long tick) {
		this.pos = pos;
		this.key = pos.toLong();
		this.owner = owner;
		this.start = tick;
	}

	static void start(ChunkDemandWorld w, ChunkPos pos, RiderTrack owner, long tick) {
		// A lower/equal numeric level would already expose FULL to hasChunk() while generation is pending.
		if (FULL != 33 || LEVEL <= FULL) return;
		BrakeTerrain b = new BrakeTerrain(pos, owner, tick);
		w.brake = b;
		w.lastBrake = tick;
		owner.needsBrakePosition = true;
		try {
			w.level.getChunkSource().chunkMap.getDistanceManager().addTicket(TICKET, pos, LEVEL, pos);
			b.trace("begin", tick);
		} catch (RuntimeException ex) {
			b.close(w, "ticket_failed", tick);
			RadarAddonMod.LOGGER.warn("[ChunkDemand] could not add braking terrain request at {}", pos, ex);
		}
	}

	void poll(ChunkDemandWorld w, long tick) {
		var cache = w.level.getChunkSource();
		String reason = null;
		if (tick - start >= LIFETIME) reason = "expired";
		else if (!VsAheadConfig.noNewChunks()) reason = "disabled";
		else if (!owner.keepsApproach(tick)) reason = "rider_changed";
		else if ((!handedBack && !w.held.contains(key)) || Math.abs((long) owner.viewX - pos.x) > w.vanillaRadius
				|| Math.abs((long) owner.viewZ - pos.z) > w.vanillaRadius) reason = "left_view";
		else if (!fullTicket && cache.hasChunk(pos.x, pos.z)) reason = "natural_full_present";
		if (reason != null) {
			close(w, reason, tick);
			return;
		}
		try {
			if (fullTicket) {
				if (!fullReady && cache.getChunkNow(pos.x, pos.z) != null) {
					fullReady = true;
					trace("full_ready", tick);
				}
				// hasChunk() now sees our own 33. A holder at 32 or lower has independent stronger demand.
				if (fullReady) {
					var holder = ChunkSendSpread.visibleHolder(cache.chunkMap, key);
					if (holder != null && holder.getTicketLevel() < FULL) close(w, "natural_handoff", tick);
				}
				return;
			}
			if (terrainReady) return;
			if (future == null) {
				var holder = ChunkSendSpread.visibleHolder(cache.chunkMap, key);
				// Let normal distance updates publish the holder. getChunkFuture on the main thread would managedBlock.
				if (holder == null || holder.getTicketLevel() > LEVEL) return;
				future = holder.getOrScheduleFuture(STAGE, cache.chunkMap);
				trace("scheduled", tick);
			}
			if (!future.isDone()) return;
			var result = future.getNow(null);
			if (result == null || result.left().isEmpty()) {
				close(w, "unavailable", tick);
				return;
			}
			future = null;
			terrainReady = true;
			trace("ready", tick);
			// Start FULL only after the preparation completed and while the rider is still short of the column.
			// Level 33 makes only the centre accessible. Neighbours, block ticks and entity ticks are not promoted to FULL.
			if (!owner.hasLead(pos.x, pos.z) || handedBack) return;
			fullTicket = true;
			cache.chunkMap.getDistanceManager().addTicket(TICKET, pos, FULL, pos);
			cache.chunkMap.getDistanceManager().removeTicket(TICKET, pos, LEVEL, pos);
			stageTicket = false;
			trace("single_full_requested", tick);
		} catch (ReflectiveOperationException | RuntimeException ex) {
			close(w, "failed", tick);
			RadarAddonMod.LOGGER.warn("[ChunkDemand] could not prepare braking terrain at {}", pos, ex);
		}
	}

	void close(ChunkDemandWorld w, String phase, long tick) {
		w.brake = null;
		owner.needsBrakePosition = false;
		future = null;
		if (stageTicket) remove(w, LEVEL);
		if (fullTicket) remove(w, FULL);
		trace(phase, tick);
	}

	private void remove(ChunkDemandWorld w, int level) {
		try {
			w.level.getChunkSource().chunkMap.getDistanceManager().removeTicket(TICKET, pos, level, pos);
		} catch (RuntimeException ex) {
			RadarAddonMod.LOGGER.warn("[ChunkDemand] could not remove timed braking ticket at {} level {}", pos, level, ex);
		}
	}

	void trace(String phase, long tick) {
		if (TRACE) RadarAddonMod.LOGGER.info("[ChunkDemand] brake preparation {} ({}, {}) level {} tick {} elapsed {} nano {} handedBack {}",
				phase, pos.x, pos.z, fullTicket ? FULL : LEVEL, tick, tick - start, System.nanoTime(), handedBack);
	}

	void traceRead(int x, int z, ChunkStatus status, boolean create, boolean pendingFull) {
		if (Math.abs((long) x - pos.x) > 3 || Math.abs((long) z - pos.z) > 3) return;
		if (status == ChunkStatus.FULL && !sawFull) sawFull = true;
		else if (status == ChunkStatus.BIOMES && !sawBiomes) sawBiomes = true;
		else return;
		RadarAddonMod.LOGGER.info("[ChunkDemand] brake first vanilla read {} ({}, {}) seed ({}, {}) create {} pendingFull {} stageReady {} nano {}",
				status, x, z, pos.x, pos.z, create, pendingFull, terrainReady, System.nanoTime());
	}
}
