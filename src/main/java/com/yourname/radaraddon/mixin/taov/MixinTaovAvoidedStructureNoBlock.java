package com.yourname.radaraddon.mixin.taov;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * TAOV's AI ship spawner asks whether a candidate point lies in an avoided structure through
 * StructureManager.getStructureWithPieceAt, which loads (and if need be generates) the point's chunk to
 * STRUCTURE_REFERENCES on the server thread, waiting for it: a 404 ms server tick in the 12-01 PCL trace
 * (dual-stacks.txt: ShipGenerator.onServerTick:133 → isInAvoidedStructure:359 → getChunkBlocking).
 * Here a point whose chunk is not already fully loaded gets a short-lived load ticket (scheduled, never waited
 * for; ServerChunkCache.getChunkFuture would wait on the server thread), and the candidate is
 * treated as avoided this time (unknown is never taken as "no protected structure"); a later pass finds it ready.
 * Vanilla types only: woven into taov, so no reference to radaraddon classes.
 */
@Mixin(targets = "com.verr1.taov.util.TaovAISpawningUtils", remap = false)
public abstract class MixinTaovAvoidedStructureNoBlock {

	/** Ten seconds: long enough for the chunk to be made and asked again, then it may unload as usual. */
	@Unique
	private static final TicketType<ChunkPos> RADAR$PROBE = TicketType.create("radaraddon_taov_spawn_probe", java.util.Comparator.comparingLong(ChunkPos::toLong), 200);

	/** Per-level bounded requests; weak world keys do not keep a stopped server alive. Server thread only. */
	@Unique
	private static final java.util.Map<ServerLevel, java.util.Map<Long, Long>> RADAR$PENDING = new java.util.WeakHashMap<>();
	@Unique
	private static final java.util.Map<ServerLevel, long[]> RADAR$BUDGET = new java.util.WeakHashMap<>();

	@Inject(method = "isInAvoidedStructure", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private static void radar$noBlockingLoad(ServerLevel level, BlockPos pos, TagKey<Structure> tag, CallbackInfoReturnable<Boolean> cir) {
		if (level == null || pos == null) return;
		int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
		var source = level.getChunkSource();
		var chunk = source.getChunkNow(cx, cz);
		if (chunk == null) {
			radar$request(level, cx, cz);
			cir.setReturnValue(true);
			return;
		}
		// A FULL centre is not enough: StructureManager.fillStartsForStructure also reads the start chunks
		// referenced by this chunk. Only references belonging to the requested protection tag matter.
		var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
		boolean missing = false;
		for (var entry : chunk.getAllReferences().entrySet()) {
			var holder = registry.getHolder(registry.getId(entry.getKey()));
			if (holder.isEmpty() || !holder.get().is(tag)) continue;
			for (long key : entry.getValue()) {
				ChunkPos start = new ChunkPos(key);
				if (source.getChunkNow(start.x, start.z) != null) continue;
				missing = true;
				radar$request(level, start.x, start.z);
			}
		}
		// All required chunks FULL: leave the exact structure-piece verdict to vanilla / TAOV.
		// Missing or budget refused: unknown remains avoided, never a permission to spawn.
		if (missing) cir.setReturnValue(true);
	}

	/** At most two new chunks per tick and 32 outstanding per level; repeated random candidates cannot flood worldgen. */
	@Unique
	private static void radar$request(ServerLevel level, int cx, int cz) {
		long now = level.getGameTime();
		var source = level.getChunkSource();
		var pending = RADAR$PENDING.computeIfAbsent(level, ignored -> new java.util.HashMap<>());
		for (var it = pending.entrySet().iterator(); it.hasNext();) {
			var e = it.next();
			ChunkPos p = new ChunkPos(e.getKey());
			if (now < e.getValue() || now - e.getValue() >= 200 || source.getChunkNow(p.x, p.z) != null) {
				source.removeRegionTicket(RADAR$PROBE, p, 0, p);
				it.remove();
			}
		}
		ChunkPos at = new ChunkPos(cx, cz);
		if (pending.containsKey(at.toLong()) || pending.size() >= 32) return;
		long[] budget = RADAR$BUDGET.computeIfAbsent(level, ignored -> new long[]{now, 0});
		if (budget[0] != now) { budget[0] = now; budget[1] = 0; }
		if (budget[1] >= 2) return;
		source.addRegionTicket(RADAR$PROBE, at, 0, at);
		pending.put(at.toLong(), now);
		budget[1]++;
	}
}
