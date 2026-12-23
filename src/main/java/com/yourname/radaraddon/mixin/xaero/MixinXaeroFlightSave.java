package com.yourname.radaraddon.mixin.xaero;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * WorldMap 1.38.8 queues an extra save(false) of the dimension and waits for
 * it before reading a region. During flight keep the server task/future and
 * read the most recent on-disk snapshot. Nothing here touches Minecraft
 * autosave, dirty flags, unload, manual save, or shutdown.
 */
@Pseudo
@Mixin(targets="xaero.map.file.worldsave.WorldDataReader", remap=false)
abstract class MixinXaeroFlightSave {
    @Unique private static MethodHandle radaraddon$readSaved;
    @Unique private static boolean radaraddon$mapUnavailable;

    @Inject(method="lambda$buildRegion$1(Lnet/minecraft/server/level/ServerLevel;)V",
            at=@At("HEAD"), cancellable=true, require=0, remap=false)
    private static void radaraddon$readLastSave(ServerLevel level, CallbackInfo ci) {
        if (radaraddon$mapUnavailable) return;
        try {
            if (radaraddon$readSaved == null) {
                Class<?> owner = Class.forName("com.yourname.radaraddon.world.FlightWorkPressure");
                radaraddon$readSaved = MethodHandles.publicLookup().findStatic(owner, "readSavedRegion",
                        MethodType.methodType(boolean.class, ServerLevel.class));
            }
            if ((boolean) radaraddon$readSaved.invokeExact(level)) ci.cancel();
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) throw fatal;
            if (failure instanceof ThreadDeath death) throw death;
            radaraddon$mapUnavailable = true;
            System.err.println("[RadarAddon] WorldMap flight bridge unavailable, using original save: " + failure);
        }
    }
}
