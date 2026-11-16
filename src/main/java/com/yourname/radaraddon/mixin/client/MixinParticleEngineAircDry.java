package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.airc.game.AircDry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * AIRC-4: the world's water still lies where a ship's dry cabin is, and the game goes on making its water particles there:
 * the drifting specks of the deep, bubbles, splashes. In the dry part of a chamber (over its own water) those are not made.
 * Only the game's water particles, and only there; everything else is left alone.
 */
@Mixin(value = ParticleEngine.class, priority = 900)
public abstract class MixinParticleEngineAircDry {
	@Inject(method = {"createParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)Lnet/minecraft/client/particle/Particle;",
			"m_107370_(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)Lnet/minecraft/client/particle/Particle;"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$aircNoWaterParticles(ParticleOptions options, double x, double y, double z, double vx, double vy, double vz, CallbackInfoReturnable<Particle> cir) {
		try {
			Object type = options.getType();
			if (type != ParticleTypes.UNDERWATER && type != ParticleTypes.BUBBLE && type != ParticleTypes.BUBBLE_POP && type != ParticleTypes.BUBBLE_COLUMN_UP && type != ParticleTypes.CURRENT_DOWN && type != ParticleTypes.SPLASH) return;
			double surface = AircDry.surfaceAt(Minecraft.getInstance().level, x, y, z);
			if (!Double.isNaN(surface) && y > surface) cir.setReturnValue(null);
		} catch (Throwable t) {
			AircDry.hookFailed("particle", t);
		}
	}
}
