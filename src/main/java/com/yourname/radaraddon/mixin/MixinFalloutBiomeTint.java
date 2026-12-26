package com.yourname.radaraddon.mixin;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.spongepowered.asm.mixin.Unique;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ColorResolver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Vanilla RenderChunkRegion delegates to ClientLevel. Tint the result, never the cached samples. */
@Mixin(ClientLevel.class)
abstract class MixinFalloutBiomeTint {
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

    @Inject(method={"m_6171_", "getBlockTint"}, at=@At("RETURN"), cancellable=true, remap=false, require=0)
    private void radaraddon$falloutTint(BlockPos pos, ColorResolver source, CallbackInfoReturnable<Integer> result) throws Throwable {
        int kind = source == BiomeColors.GRASS_COLOR_RESOLVER ? 0 :
                source == BiomeColors.FOLIAGE_COLOR_RESOLVER ? 1 :
                source == BiomeColors.WATER_COLOR_RESOLVER ? 2 : -1;
        if (kind < 0) return;
        int original = result.getReturnValueI();
        int color = (int)radaraddon$linkTint().invokeExact(original,kind,pos.getX(),pos.getZ());
        if (original != color) result.setReturnValue(color);
    }
}
