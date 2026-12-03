package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.weather.RegionalWeatherAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Keep native loaded-chunk snow, cauldrons and lightning mechanics, but gate them by the local weather field. */
@Mixin(ServerLevel.class)
public abstract class MixinRegionalWeatherChunk {
 @Group(name="regional_rainGate",min=1,max=1)
 @Redirect(method={"tickChunk(Lnet/minecraft/world/level/chunk/LevelChunk;I)V","m_8714_(Lnet/minecraft/world/level/chunk/LevelChunk;I)V"},at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerLevel;isRaining()Z"),remap=false,require=0)
 private boolean radaraddon$rainGate0(ServerLevel level){return RegionalWeatherAccess.enabled(level)||level.isRaining();}
 @Group(name="regional_rainGate",min=1,max=1)
 @Redirect(method={"tickChunk(Lnet/minecraft/world/level/chunk/LevelChunk;I)V","m_8714_(Lnet/minecraft/world/level/chunk/LevelChunk;I)V"},at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerLevel;m_46471_()Z"),remap=false,require=0)
 private boolean radaraddon$rainGate1(ServerLevel level){return RegionalWeatherAccess.enabled(level)||level.isRaining();}
 @Group(name="regional_thunderGate",min=1,max=1)
 @Redirect(method={"tickChunk(Lnet/minecraft/world/level/chunk/LevelChunk;I)V","m_8714_(Lnet/minecraft/world/level/chunk/LevelChunk;I)V"},at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerLevel;isThundering()Z"),remap=false,require=0)
 private boolean radaraddon$thunderGate0(ServerLevel level){return RegionalWeatherAccess.enabled(level)||level.isThundering();}
 @Group(name="regional_thunderGate",min=1,max=1)
 @Redirect(method={"tickChunk(Lnet/minecraft/world/level/chunk/LevelChunk;I)V","m_8714_(Lnet/minecraft/world/level/chunk/LevelChunk;I)V"},at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerLevel;m_46470_()Z"),remap=false,require=0)
 private boolean radaraddon$thunderGate1(ServerLevel level){return RegionalWeatherAccess.enabled(level)||level.isThundering();}
 @Group(name="regional_strikeGate",min=1,max=1)
 @Redirect(method={"tickChunk(Lnet/minecraft/world/level/chunk/LevelChunk;I)V","m_8714_(Lnet/minecraft/world/level/chunk/LevelChunk;I)V"},at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerLevel;isRainingAt(Lnet/minecraft/core/BlockPos;)Z"),remap=false,require=0)
 private boolean radaraddon$strikeGate0(ServerLevel level,BlockPos pos){return RegionalWeatherAccess.enabled(level)?RegionalWeatherAccess.stormingAt(level,pos):level.isRainingAt(pos);}
 @Group(name="regional_strikeGate",min=1,max=1)
 @Redirect(method={"tickChunk(Lnet/minecraft/world/level/chunk/LevelChunk;I)V","m_8714_(Lnet/minecraft/world/level/chunk/LevelChunk;I)V"},at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerLevel;m_46758_(Lnet/minecraft/core/BlockPos;)Z"),remap=false,require=0)
 private boolean radaraddon$strikeGate1(ServerLevel level,BlockPos pos){return RegionalWeatherAccess.enabled(level)?RegionalWeatherAccess.stormingAt(level,pos):level.isRainingAt(pos);}
 @Group(name="regional_snowGate",min=1,max=1)
 @Redirect(method={"tickChunk(Lnet/minecraft/world/level/chunk/LevelChunk;I)V","m_8714_(Lnet/minecraft/world/level/chunk/LevelChunk;I)V"},at=@At(value="INVOKE",target="Lnet/minecraft/world/level/biome/Biome;shouldSnow(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)Z"),remap=false,require=0)
 private boolean radaraddon$snowGate0(Biome biome,LevelReader reader,BlockPos pos){return (!(reader instanceof Level level)||!RegionalWeatherAccess.enabled(level)||RegionalWeatherAccess.precipitationAt(level,pos))&&biome.shouldSnow(reader,pos);}
 @Group(name="regional_snowGate",min=1,max=1)
 @Redirect(method={"tickChunk(Lnet/minecraft/world/level/chunk/LevelChunk;I)V","m_8714_(Lnet/minecraft/world/level/chunk/LevelChunk;I)V"},at=@At(value="INVOKE",target="Lnet/minecraft/world/level/biome/Biome;m_47519_(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)Z"),remap=false,require=0)
 private boolean radaraddon$snowGate1(Biome biome,LevelReader reader,BlockPos pos){return (!(reader instanceof Level level)||!RegionalWeatherAccess.enabled(level)||RegionalWeatherAccess.precipitationAt(level,pos))&&biome.shouldSnow(reader,pos);}
 @Group(name="regional_surfaceGate",min=1,max=1)
 @Redirect(method={"tickChunk(Lnet/minecraft/world/level/chunk/LevelChunk;I)V","m_8714_(Lnet/minecraft/world/level/chunk/LevelChunk;I)V"},at=@At(value="INVOKE",target="Lnet/minecraft/world/level/biome/Biome;getPrecipitationAt(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/biome/Biome$Precipitation;"),remap=false,require=0)
 private Biome.Precipitation radaraddon$surfaceGate0(Biome biome,BlockPos pos){Level level=(Level)(Object)this;return RegionalWeatherAccess.enabled(level)&&!RegionalWeatherAccess.precipitationAt(level,pos)?Biome.Precipitation.NONE:biome.getPrecipitationAt(pos);}
 @Group(name="regional_surfaceGate",min=1,max=1)
 @Redirect(method={"tickChunk(Lnet/minecraft/world/level/chunk/LevelChunk;I)V","m_8714_(Lnet/minecraft/world/level/chunk/LevelChunk;I)V"},at=@At(value="INVOKE",target="Lnet/minecraft/world/level/biome/Biome;m_264600_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/biome/Biome$Precipitation;"),remap=false,require=0)
 private Biome.Precipitation radaraddon$surfaceGate1(Biome biome,BlockPos pos){Level level=(Level)(Object)this;return RegionalWeatherAccess.enabled(level)&&!RegionalWeatherAccess.precipitationAt(level,pos)?Biome.Precipitation.NONE:biome.getPrecipitationAt(pos);}
}
