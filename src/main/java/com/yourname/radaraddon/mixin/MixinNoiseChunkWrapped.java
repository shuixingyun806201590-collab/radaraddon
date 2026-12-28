package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.worldgen.continent.NoiseChunkWrappedAccess;
import com.yourname.radaraddon.worldgen.continent.ContinentOcean;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.Map;
import java.util.function.Function;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.DensityFunctions;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Explicit mapped/SRG field names: this project's build does not emit a refmap. */
@Mixin(NoiseChunk.class)
public abstract class MixinNoiseChunkWrapped implements NoiseChunkWrappedAccess {
    @Shadow(aliases = "f_209161_", remap = false) @Final
    private Map<DensityFunction, DensityFunction> wrapped;

    @Shadow(aliases = "f_188728_", remap = false) @Final @Mutable
    private Aquifer aquifer;

    // Both fillFromNoise and the one-cell native column query read this field from the material rule.
    @Inject(method = "<init>", at = @At("RETURN"), remap = false, require = 1)
    private void radaraddon$openSea(int cells, RandomState state, int x, int z, NoiseSettings range,
                                    DensityFunctions.BeardifierOrMarker beard, NoiseGeneratorSettings settings,
                                    Aquifer.FluidPicker fluids, Blender blender, CallbackInfo ci) {
        aquifer = ContinentOcean.wrap(aquifer, state, x, z, cells * range.getCellWidth(),
                settings.seaLevel(), settings.defaultFluid());
    }

    // HolderHolder.mapAll has already mapped the direct child through this same visitor.
    // In 1.20.1 wrapNew only unwraps it. Avoid hashing that entire graph a second time.
    // Keep vanilla's factory (including other mods' changes), and all stateful marker keys.
    @Redirect(method = {"wrap(Lnet/minecraft/world/level/levelgen/DensityFunction;)Lnet/minecraft/world/level/levelgen/DensityFunction;",
            "m_209213_(Lnet/minecraft/world/level/levelgen/DensityFunction;)Lnet/minecraft/world/level/levelgen/DensityFunction;"},
            at = @At(value = "INVOKE", target = "Ljava/util/Map;computeIfAbsent(Ljava/lang/Object;Ljava/util/function/Function;)Ljava/lang/Object;"),
            remap = false, require = 0)
    private Object radaraddon$regionalWrap(Map<Object, Object> cache, Object key, Function<Object, Object> factory) {
        if (key instanceof DensityFunctions.HolderHolder holder && holder.function() instanceof Holder.Direct<?>
                && TerrainWorldSnapshot.bound() != null) return factory.apply(key);
        return cache.computeIfAbsent(key, factory);
    }

    @Override
    public Map<DensityFunction, DensityFunction> radaraddon$wrapped() { return wrapped; }
}
