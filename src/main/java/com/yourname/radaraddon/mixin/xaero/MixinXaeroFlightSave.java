package com.yourname.radaraddon.mixin.xaero;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.world.FlightWorkPressure;
import com.yourname.radaraddon.world.RiderChunkGate;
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
    @Unique private static long radaraddon$lastMapReport;
    @Unique private static int radaraddon$mapReads;

    @Inject(method="lambda$buildRegion$1(Lnet/minecraft/server/level/ServerLevel;)V",
            at=@At("HEAD"), cancellable=true, require=0, remap=false)
    private static void radaraddon$readLastSave(ServerLevel level, CallbackInfo ci) {
        var server = level.getServer();
        if (!server.isSameThread() || server.isDedicatedServer() || !server.isRunning()) return;
        boolean flying = FlightWorkPressure.active();
        if (!flying) {
            for (var p : level.players()) {
                if (p.getVehicle() != null && RiderChunkGate.tooFast(p)) {
                    flying = true;
                    break;
                }
            }
        }
        if (!flying) return;
        ci.cancel();
        radaraddon$mapReads++;
        long now = System.nanoTime();
        if (radaraddon$lastMapReport == 0 || now - radaraddon$lastMapReport >= 30_000_000_000L) {
            RadarAddonMod.LOGGER.info("[MapFlight86] extra region saves avoided={}", radaraddon$mapReads);
            radaraddon$lastMapReport = now;
            radaraddon$mapReads = 0;
        }
    }
}
