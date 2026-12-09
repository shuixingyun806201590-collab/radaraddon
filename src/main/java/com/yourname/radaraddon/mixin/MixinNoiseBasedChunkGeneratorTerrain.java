package com.yourname.radaraddon.mixin;

import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Runtime-only getter override: the original settings field and its serialization remain untouched. */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class MixinNoiseBasedChunkGeneratorTerrain {
	@Unique private volatile Holder<NoiseGeneratorSettings> radaraddon$regionalTerrainSettings;

	/** Called reflectively so the woven vanilla class has no hard dependency on a mod implementation or interface. */
	@Unique
	public void radaraddon$setRegionalTerrainSettings(Holder<NoiseGeneratorSettings> settings) {
		radaraddon$regionalTerrainSettings = settings;
	}

	// AP remapping is disabled by the project. 1.20.1 official and MCPConfig SRG names are both explicit.
	@Inject(method = {"generatorSettings()Lnet/minecraft/core/Holder;", "m_224341_()Lnet/minecraft/core/Holder;"},
			at = @At("RETURN"), cancellable = true, remap = false, require = 1)
	private void radaraddon$regionalTerrainSettings(CallbackInfoReturnable<Holder<NoiseGeneratorSettings>> result) {
		Holder<NoiseGeneratorSettings> runtime = radaraddon$regionalTerrainSettings;
		if (runtime != null) result.setReturnValue(runtime);
	}
}
