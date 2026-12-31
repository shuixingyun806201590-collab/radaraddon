package com.yourname.radaraddon.mixin.vs;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.spongepowered.asm.mixin.Unique;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.core.apigame.world.chunks.TerrainUpdate;

@Mixin(value = ServerLevel.class, priority = 1100)
public abstract class MixinVsTerrainFilter {
    @Unique private static MethodHandle radar$terrainGuard;
    @Unique private static boolean radar$terrainUnavailable;

    // Merged by the fingerprinted terrain mixin before the injection pass.
    @Inject(method = "vs$loadChunk(Lnet/minecraft/world/level/chunk/ChunkAccess;Ljava/util/List;)V",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void radar$terrain(ChunkAccess chunk, List<TerrainUpdate> updates, CallbackInfo ci) {
        if (radar$terrainUnavailable) return;
        try {
            if (radar$terrainGuard == null) {
                var lookup = MethodHandles.lookup();
                // Resolve the private merged loader from its own class, without opening modules.
                var loader = lookup.findVirtual(ServerLevel.class,"vs$loadChunk",
                        MethodType.methodType(void.class,ChunkAccess.class,List.class));
                var owner = Class.forName("com.yourname.radaraddon.vs2.GiantTerrain");
                var guard = MethodHandles.publicLookup().findStatic(owner,"skip",MethodType.methodType(
                        boolean.class,ServerLevel.class,ChunkAccess.class,List.class,MethodHandle.class));
                radar$terrainGuard = MethodHandles.insertArguments(guard,3,loader);
            }
            if ((boolean)radar$terrainGuard.invokeExact((ServerLevel)(Object)this,chunk,updates)) ci.cancel();
        } catch (Throwable error) {
            if (error instanceof VirtualMachineError fatal) throw fatal;
            radar$terrainUnavailable = true;
            System.getLogger("radaraddon").log(System.Logger.Level.WARNING,"VS terrain filter disabled",error);
        }
    }
}
