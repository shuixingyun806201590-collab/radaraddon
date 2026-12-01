package com.yourname.radaraddon.mixin.taov;

import net.minecraft.core.BlockPos;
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

	@Inject(method = "isInAvoidedStructure", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private static void radar$noBlockingLoad(ServerLevel level, BlockPos pos, TagKey<Structure> tag, CallbackInfoReturnable<Boolean> cir) {
		if (level == null || pos == null) return;
		int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
		var source = level.getChunkSource();
		// Only a fully loaded chunk is certain not to wait (getChunk(..., false) still waits on a scheduled holder).
		if (source.getChunkNow(cx, cz) != null) return;
		ChunkPos at = new ChunkPos(cx, cz);
		source.addRegionTicket(RADAR$PROBE, at, 0, at);
		cir.setReturnValue(true);
	}
}
