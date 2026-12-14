package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.ChunkFreeWeapons;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Only the per-entity tick lambda, not the general chunk ticket tracker. */
@Mixin(ServerLevel.class)
public abstract class MixinServerLevelChunkFreeTick {
    @Redirect(method = "name=/^(m_184063_|lambda\\$tick\\$[0-9]+)$/ desc=/^\\(Lnet\\/minecraft\\/util\\/profiling\\/ProfilerFiller;Lnet\\/minecraft\\/world\\/entity\\/Entity;\\)V$/",
        at = @At(value="INVOKE", target="Lnet/minecraft/server/level/DistanceManager;m_183913_(J)Z"),
        remap=false, require=0)
    private boolean radaraddon$chunkFreeRangeSrg(DistanceManager manager, long chunk, ProfilerFiller profiler, Entity entity) {
        return entity instanceof com.yourname.radaraddon.testflight.craft.EscapeSeat
            || ChunkFreeWeapons.active(entity) || manager.inEntityTickingRange(chunk);
    }
    @Redirect(method = "name=/^(m_184063_|lambda\\$tick\\$[0-9]+)$/ desc=/^\\(Lnet\\/minecraft\\/util\\/profiling\\/ProfilerFiller;Lnet\\/minecraft\\/world\\/entity\\/Entity;\\)V$/",
        at = @At(value="INVOKE", target="Lnet/minecraft/server/level/DistanceManager;inEntityTickingRange(J)Z"),
        remap=false, require=0)
    private boolean radaraddon$chunkFreeRangeMoj(DistanceManager manager, long chunk, ProfilerFiller profiler, Entity entity) {
        return entity instanceof com.yourname.radaraddon.testflight.craft.EscapeSeat
            || ChunkFreeWeapons.active(entity) || manager.inEntityTickingRange(chunk);
    }
}
