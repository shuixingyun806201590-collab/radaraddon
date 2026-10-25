package com.yourname.radaraddon.mixin.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.client.perf.GpuProbe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * GpuProbe (idle since /gpuprobe was removed 10-25): times RenderSystem.flipFrame (hand the frame to the driver) and the pollEvents inside it (window/input messages) apart.
 * Both names are unobfuscated at runtime (hitch stacks show RenderSystem.flipFrame / RenderSystem.pollEvents). Observation only;
 * optional (require = 0). Top-level mixin, no inner types.
 */
@Mixin(RenderSystem.class)
public abstract class MixinRenderSystemFlipProbe {

	@Inject(method = "flipFrame", at = @At("HEAD"), remap = false, require = 0)
	private static void radaraddon$flipHead(long window, CallbackInfo ci) {
		GpuProbe.flipBegin();
	}

	@Inject(method = "flipFrame", at = @At("RETURN"), remap = false, require = 0)
	private static void radaraddon$flipReturn(long window, CallbackInfo ci) {
		GpuProbe.flipEnd();
	}

	@Inject(method = "pollEvents", at = @At("HEAD"), remap = false, require = 0)
	private static void radaraddon$pollHead(CallbackInfo ci) {
		GpuProbe.pollBegin();
	}

	@Inject(method = "pollEvents", at = @At("RETURN"), remap = false, require = 0)
	private static void radaraddon$pollReturn(CallbackInfo ci) {
		GpuProbe.pollEnd();
	}
}
