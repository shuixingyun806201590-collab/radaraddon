package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.RiderChunkGate;
import com.yourname.radaraddon.world.ChunkDemand;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * VSPEED-2 (see RiderChunkGate): while something carried fast is being ticked or moved, a full chunk asked of the chunk
 * source on the server's thread is the loaded one if there is one; if there is none it is not loaded or made and
 * waited for. Asked for "make it if need be", at whatever stage (the structures of a place are asked for at an early one):
 * an empty chunk. Asked for "only if it is there" (collisions, biomes):
 * none, at once (vanilla waits here too when the chunk is on its way). Woven into vanilla: may name this mod's classes.
 */
@Mixin(value = ServerChunkCache.class, priority = 2090)
public abstract class MixinServerChunkCacheRiderNoWait {
	@org.spongepowered.asm.mixin.Unique
	private static final boolean radaraddon$traceBrakeRead = Boolean.getBoolean("hse.transitionDiagnostics");
	@Inject(method = {"getChunk(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
			"m_7587_(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$riderNoWait(int x, int z, ChunkStatus status, boolean create, CallbackInfoReturnable<ChunkAccess> cir) {
		if (!RiderChunkGate.onServerThread()) {
			RiderChunkGate.offThread(1);
			return;
		}
		ServerChunkCache self = (ServerChunkCache) (Object) this;
		boolean traceBrake = radaraddon$traceBrakeRead && self.getLevel() instanceof ServerLevel level && ChunkDemand.tracingBrakeReads(level);
		if (!traceBrake && !RiderChunkGate.needsChunkReadCheck()) return;
		if (self.getChunkNow(x, z) != null) return;
		if (self.getLevel() instanceof ServerLevel freeLevel && RiderChunkGate.chunkFree()) {
			RiderChunkGate.countChunkFreeAnswer();
			RiderChunkGate.sawHook(8);
			if (create) cir.setReturnValue(RiderChunkGate.empty(freeLevel, x, z));
			else { RiderChunkGate.countAnswered(); cir.setReturnValue(null); }
			return;
		}
		RiderChunkGate.noteChunkFreeBlocked();
		if (!(self.getLevel() instanceof ServerLevel here) || !RiderChunkGate.open(here, x, z)) {
			if (traceBrake && self.getLevel() instanceof ServerLevel level) ChunkDemand.traceBrakeRead(level, x, z, status, create, self.hasChunk(x, z));
			RiderChunkGate.noteStrictRead(create);
			RiderChunkGate.noteWait(x, z);
			return;
		}
		// (user 11-25 crash, CC:Tweaked "Expected MonitorBlockEntity, got null": a chunk with its ticket (hasChunk: loaded as far
		// as the world can tell, its block entities' ticks still due) but its full stage not yet done again after a level change
		// was answered with an empty stand-in, its block entities null. Such a chunk is the world's own on its way: vanilla's,
		// waited for. Only a chunk with no ticket at all (nothing in it is due) gets the stand-in)
		if (self.hasChunk(x, z)) {
			if (traceBrake) ChunkDemand.traceBrakeRead(here, x, z, status, create, true);
			RiderChunkGate.onItsWay(x, z);
			return;
		}
		RiderChunkGate.sawHook(8);
		// (asked only if it is there, at whatever stage: none. The biome of a place is asked this way, and falls back on the generator's.)
		if (!create) {
			RiderChunkGate.countAnswered();
			cir.setReturnValue(null);
		} else cir.setReturnValue(RiderChunkGate.empty(here, x, z));
	}

	@Inject(method = {"getChunk(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
			"m_7587_(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;"}, at = @At("RETURN"), remap = false, require = 0)
	private void radaraddon$riderOffThreadDone(int x, int z, ChunkStatus status, boolean create, CallbackInfoReturnable<ChunkAccess> cir) {
		if (!RiderChunkGate.onServerThread()) RiderChunkGate.offThread(-1);
	}
}
