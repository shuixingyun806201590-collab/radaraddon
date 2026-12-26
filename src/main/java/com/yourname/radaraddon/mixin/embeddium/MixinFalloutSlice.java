package com.yourname.radaraddon.mixin.embeddium;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import me.jellysquid.mods.sodium.client.world.WorldSlice;
import me.jellysquid.mods.sodium.client.world.biome.BiomeColorCache;
import me.jellysquid.mods.sodium.client.world.biome.BiomeColorSource;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.world.level.ColorResolver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Both the Embeddium fast vertex path and its BlockAndTintGetter path bypass ClientLevel.
 * Resolve the bridge once, with primitive arguments and no mod class in the foreign signature. */
@Mixin(value=WorldSlice.class, remap=false)
abstract class MixinFalloutSlice {
    @Unique private static volatile MethodHandle radaraddon$fallout;

    @Unique private static MethodHandle radaraddon$linkTint() {
        MethodHandle handle = radaraddon$fallout;
        if (handle != null) return handle;
        try {
            Object mod = net.minecraftforge.fml.ModList.get().getModContainerById("radaraddon").orElseThrow().getMod();
            Class<?> type = Class.forName("com.yourname.radaraddon.client.FalloutTint",true,mod.getClass().getClassLoader());
            handle = MethodHandles.publicLookup().findStatic(type,"tint",
                    MethodType.methodType(int.class,int.class,int.class,int.class,int.class));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger("radaraddon").warn("Fallout terrain tint unavailable", e);
            handle = MethodHandles.dropArguments(MethodHandles.identity(int.class),1,int.class,int.class,int.class);
        }
        return radaraddon$fallout = handle;
    }

    @Redirect(method="getColor",require=0,at=@At(value="INVOKE",
            target="Lme/jellysquid/mods/sodium/client/world/biome/BiomeColorCache;getColor(Lme/jellysquid/mods/sodium/client/world/biome/BiomeColorSource;III)I"))
    private int radaraddon$tintFast(BiomeColorCache cache, BiomeColorSource source, int x, int y, int z) throws Throwable {
        int rgb=cache.getColor(source,x,y,z);
        int kind=source==BiomeColorSource.WATER ? 2 : source==BiomeColorSource.FOLIAGE ? 1 : 0;
        return (int)radaraddon$linkTint().invokeExact(rgb,kind,x,z);
    }

    @Redirect(method={"m_6171_", "getBlockTint"},require=0,at=@At(value="INVOKE",
            target="Lme/jellysquid/mods/sodium/client/world/biome/BiomeColorCache;getColor(Lnet/minecraft/world/level/ColorResolver;III)I"))
    private int radaraddon$tintVanilla(BiomeColorCache cache, ColorResolver source, int x, int y, int z) throws Throwable {
        int rgb=cache.getColor(source,x,y,z);
        int kind=source==BiomeColors.WATER_COLOR_RESOLVER ? 2 : source==BiomeColors.FOLIAGE_COLOR_RESOLVER ? 1 :
                source==BiomeColors.GRASS_COLOR_RESOLVER ? 0 : -1;
        return kind<0 ? rgb : (int)radaraddon$linkTint().invokeExact(rgb,kind,x,z);
    }
}
