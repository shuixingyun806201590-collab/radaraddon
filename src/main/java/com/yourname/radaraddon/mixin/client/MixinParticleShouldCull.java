package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.client.FarParticleCull;
import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Particle.class)
public abstract class MixinParticleShouldCull {
	@Inject(method = "shouldCull", at = @At("HEAD"), cancellable = true, remap = false)
	private void radaraddon$farSpectacleNoCull(CallbackInfoReturnable<Boolean> cir) {
		if (FarParticleCull.skip((Particle) (Object) this) || com.yourname.radaraddon.client.WeatherParticlePass.tracked((Particle)(Object)this)) {
			cir.setReturnValue(false);
		}
	}

	/** 运行时是 SRG：Particle.tick → m_5989_。remap=false 的 “tick” 会启动即崩。 */
	@Inject(method = "m_5989_", at = @At("HEAD"), remap = false)
	private void radaraddon$farRestoreLogical(CallbackInfo ci) {
		FarParticleCull.restoreOne((Particle) (Object) this);
	}

	@Inject(method = "m_5989_", at = @At("RETURN"), remap = false)
	private void radaraddon$farCaptureLogical(CallbackInfo ci) {
		FarParticleCull.captureOne((Particle) (Object) this);
	}
}
