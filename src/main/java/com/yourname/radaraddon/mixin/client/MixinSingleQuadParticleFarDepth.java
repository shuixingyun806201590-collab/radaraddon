package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.client.ParticleWaterDepth;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 远距演出粒子：不写深度，避免蘑菇云多层 Z-fight。
 * 必须保留深度测试，否则会画在 VS 船体前面（透过甲板/舱壁看见贴图）。
 * 大块不透明爆炸烟同时走 {@link ParticleWaterDepth}，不让水面深度切开公告板。
 */
@Mixin(SingleQuadParticle.class)
public abstract class MixinSingleQuadParticleFarDepth {
	@Inject(method = {"render(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V", "m_5744_(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V"}, at = @At("HEAD"), remap = false, require = 0, cancellable = true)
	private void radaraddon$farNoZFight(CallbackInfo ci) {
		if (com.yourname.radaraddon.client.WeatherParticlePass.defer((Particle)(Object)this)) { ci.cancel(); return; }
		ParticleWaterDepth.beginQuad((Particle) (Object) this);
	}

	@Inject(method = "m_5744_", at = @At("RETURN"), remap = false, require = 0)
	private void radaraddon$farRestoreDepth(CallbackInfo ci) {
		ParticleWaterDepth.endQuad();
	}
}
