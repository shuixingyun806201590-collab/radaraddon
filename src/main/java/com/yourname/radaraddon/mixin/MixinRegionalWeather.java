package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.weather.RegionalWeatherAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
public abstract class MixinRegionalWeather {
 @Inject(method={"isRainingAt(Lnet/minecraft/core/BlockPos;)Z","m_46758_(Lnet/minecraft/core/BlockPos;)Z"},remap=false,at=@At("HEAD"),cancellable=true)
 private void radaraddon$regionalRain(BlockPos pos,CallbackInfoReturnable<Boolean> result){
  Level level=(Level)(Object)this;if(RegionalWeatherAccess.enabled(level))result.setReturnValue(RegionalWeatherAccess.rainingAt(level,pos));
 }
 @Inject(method={"getRainLevel(F)F","m_46722_(F)F"},remap=false,at=@At("HEAD"),cancellable=true)
 private void radaraddon$localRainLevel(float partial,CallbackInfoReturnable<Float> result){float value=RegionalWeatherAccess.clientRain((Level)(Object)this,partial);if(Float.isFinite(value))result.setReturnValue(value);}
 @Inject(method={"getThunderLevel(F)F","m_46661_(F)F"},remap=false,at=@At("HEAD"),cancellable=true)
 private void radaraddon$localThunderLevel(float partial,CallbackInfoReturnable<Float> result){float value=RegionalWeatherAccess.clientThunder((Level)(Object)this,partial);if(Float.isFinite(value))result.setReturnValue(value);}
}
