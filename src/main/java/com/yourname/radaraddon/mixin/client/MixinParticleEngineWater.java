package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.client.ParticleWaterDepth;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 粒子通道开头把拷好的实心深度写回（无光影）。运行时是 SRG {@code m_107337_}。
 */
@Mixin(ParticleEngine.class)
public abstract class MixinParticleEngineWater {
	@Inject(method = "m_107337_", at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$restoreOpaqueDepth(CallbackInfo ci) {
		ParticleWaterDepth.restoreForParticles();
	}
}
