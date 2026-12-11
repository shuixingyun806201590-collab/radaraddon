package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.worldgen.continent.NoiseChunkWrappedAccess;

import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.Map;

/** Explicit mapped/SRG field names: this project's build does not emit a refmap. */
@Mixin(NoiseChunk.class)
public abstract class MixinNoiseChunkWrapped implements NoiseChunkWrappedAccess {
    @Shadow(aliases = "f_209161_", remap = false) @Final
    private Map<DensityFunction, DensityFunction> wrapped;

    @Override
    public Map<DensityFunction, DensityFunction> radaraddon$wrapped() { return wrapped; }
}
