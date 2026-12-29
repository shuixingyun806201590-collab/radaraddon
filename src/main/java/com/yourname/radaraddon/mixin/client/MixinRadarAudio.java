package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.audio.RadarAudioClient;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Mojmap + 1.20.1 SRG. Scope ownership before vanilla resolution, including delayed requests. */
@Mixin(value=SoundEngine.class, remap=false)
abstract class MixinRadarAudio {
    @Inject(method={"play","m_120312_"}, at=@At("HEAD"), cancellable=true, require=1)
    private void radaraddon$play(SoundInstance s, CallbackInfo ci) {
        if (RadarAudioClient.play(s, 0, false)) ci.cancel();
    }

    @Inject(method={"playDelayed","m_120276_"}, at=@At("HEAD"), cancellable=true, require=1)
    private void radaraddon$delay(SoundInstance s, int ticks, CallbackInfo ci) {
        if (RadarAudioClient.play(s, ticks, false)) ci.cancel();
    }

    @Inject(method={"queueTickingSound","m_120282_"}, at=@At("HEAD"), cancellable=true, require=1)
    private void radaraddon$queue(TickableSoundInstance s, CallbackInfo ci) {
        if (RadarAudioClient.play(s, 1, false)) ci.cancel();
    }

    @Inject(method={"isActive","m_120305_"}, at=@At("HEAD"), cancellable=true, require=1)
    private void radaraddon$active(SoundInstance s, CallbackInfoReturnable<Boolean> ci) {
        if (RadarAudioClient.owns(s)) ci.setReturnValue(RadarAudioClient.active(s));
    }

    @Inject(method={"stop(Lnet/minecraft/client/resources/sounds/SoundInstance;)V","m_120274_"},
            at=@At("HEAD"), cancellable=true, require=1)
    private void radaraddon$stop(SoundInstance s, CallbackInfo ci) {
        if (RadarAudioClient.owns(s)) {
            RadarAudioClient.stop(s);
            ci.cancel();
        }
    }

    @Inject(method={"stop(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/sounds/SoundSource;)V","m_120299_"},
            at=@At("HEAD"), require=1)
    private void radaraddon$stopMatching(ResourceLocation id, SoundSource category, CallbackInfo ci) {
        RadarAudioClient.stopMatching(id, category);
    }

    @Inject(method={"stopAll","m_120311_"}, at=@At("HEAD"), require=1)
    private void radaraddon$clear(CallbackInfo ci) {
        RadarAudioClient.clear();
    }
}
