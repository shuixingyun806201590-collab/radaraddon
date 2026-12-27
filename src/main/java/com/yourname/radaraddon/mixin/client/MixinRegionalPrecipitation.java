package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer;
import com.yourname.radaraddon.weather.client.RegionalRainAudio;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class MixinRegionalPrecipitation {
 @Inject(method={"renderSnowAndRain(Lnet/minecraft/client/renderer/LightTexture;FDDD)V","m_109703_(Lnet/minecraft/client/renderer/LightTexture;FDDD)V"},remap=false,at=@At("HEAD"),cancellable=true)
 private void radaraddon$regionalPrecipitation(CallbackInfo ci){if(RegionalPrecipitationRenderer.active())ci.cancel();}
 @Inject(method={"tickRain(Lnet/minecraft/client/Camera;)V","m_109693_(Lnet/minecraft/client/Camera;)V"},remap=false,at=@At("HEAD"),cancellable=true)
 private void radaraddon$regionalRainAudio(CallbackInfo ci){if(RegionalRainAudio.ownsRainTick())ci.cancel();}
}
