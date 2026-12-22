package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.RiderChunkGate;
import com.yourname.radaraddon.world.ChunkDemand;
import com.yourname.radaraddon.world.FlightReadScope;
import com.yourname.radaraddon.world.FlightSightRead;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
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
public abstract class MixinServerChunkCacheRiderNoWait implements com.yourname.radaraddon.world.FlightReadyChunks {
	@Shadow(aliases = "m_8364_", remap = false)
	private ChunkHolder getVisibleChunkIfPresent(long pos) { throw new AssertionError(); }

	@Override
	public ChunkAccess radaraddon$peek(int x, int z, ChunkStatus stage) {
		ServerChunkCache self = (ServerChunkCache) (Object) this;
		ChunkAccess ready = self.getChunkNow(x, z);
		if (ready != null) return ready;
		ChunkHolder holder = getVisibleChunkIfPresent(ChunkPos.asLong(x, z));
		if (holder == null) return null;
		// A completed stage can exist before FULL. Never schedule, ticket or join it.
		var future = holder.getFutureIfPresent(stage);
		if (!future.isDone() || future.isCompletedExceptionally()) return null;
		return future.getNow(ChunkHolder.UNLOADED_CHUNK).left().orElse(null);
	}

	@org.spongepowered.asm.mixin.Unique
	private static final boolean radaraddon$traceBrakeRead = Boolean.getBoolean("hse.transitionDiagnostics");
	@Inject(method = {"getChunk(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
			"m_7587_(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$riderNoWait(int x, int z, ChunkStatus status, boolean create, CallbackInfoReturnable<ChunkAccess> cir) {
		ServerChunkCache self = (ServerChunkCache) (Object) this;
		// LevelReader.getNoiseBiome already falls back to getUncachedNoiseBiome on null.
		// Only optional BIOMES in weather or a carried player's own LocationPredicate.
		if (!create && status == ChunkStatus.BIOMES) {
			boolean location = FlightReadScope.location(self.getLevel());
			if (location || FlightReadScope.weather(self.getLevel())) {
				ChunkAccess ready = radaraddon$peek(x, z, ChunkStatus.BIOMES);
				if (location) com.yourname.radaraddon.world.FlightReadStats.biome(ready != null);
				cir.setReturnValue(ready);
				return;
			}
		}
		if (!RiderChunkGate.onServerThread()) {
			RiderChunkGate.offThread(1);
			return;
		}
		// Only the synchronous visual query, never writes, tickets or projectile ticks.
		if (status == ChunkStatus.FULL && create && FlightSightRead.active(self.getLevel())
				&& self.getLevel() instanceof ServerLevel world && self.getChunkNow(x, z) == null) {
			FlightSightRead.missing();
			cir.setReturnValue(RiderChunkGate.empty(world, x, z));
			return;
		}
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
