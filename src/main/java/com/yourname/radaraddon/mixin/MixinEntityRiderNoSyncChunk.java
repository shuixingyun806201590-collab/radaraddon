package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.RiderChunkGate;
import com.yourname.radaraddon.world.ChunkFreeWeapons;
import com.yourname.radaraddon.munition.runtime.MunitionRuntime;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * VSPEED-2 (see RiderChunkGate): Forge has every entity that is moved into a chunk load that chunk at once
 * (Entity.setPosRaw, "ensure target chunk is loaded"). For an entity carried fast the chunk is taken only if it is
 * there. Woven into vanilla: may name this mod's classes.
 */
@Mixin(value = Entity.class, priority = 1090)
public abstract class MixinEntityRiderNoSyncChunk {
	@Redirect(method = {"setPosRaw(DDD)V", "m_20343_(DDD)V"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;m_6325_(II)Lnet/minecraft/world/level/chunk/LevelChunk;"), remap = false, require = 0)
	private LevelChunk radaraddon$riderNoSyncLoad(Level level, int cx, int cz) {
		if (level instanceof ServerLevel sl && RiderChunkGate.onServerThread()) {
			LevelChunk now = sl.getChunkSource().getChunkNow(cx, cz);
			if (now != null) return now;
			Entity moved = (Entity) (Object) this;
			// Forge's setPosRaw check only ensures residency. The runtime has already swept
			// this move and separately requests exact terrain for contacts that need it.
			if (ChunkFreeWeapons.active(moved) || (ChunkFreeWeapons.supportsLogicalFlight(moved) && MunitionRuntime.managed(moved))
					|| RiderChunkGate.open(sl, cx, cz) || RiderChunkGate.fast(moved)) {
				RiderChunkGate.sawHook(16);
				RiderChunkGate.countAnswered();
				return null;
			}
		}
		return level.getChunk(cx, cz);
	}
}
