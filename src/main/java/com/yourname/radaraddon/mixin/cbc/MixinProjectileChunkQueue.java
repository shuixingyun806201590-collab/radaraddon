package com.yourname.radaraddon.mixin.cbc;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * RPL 2.1.1 only (checked by class digest). The loop's empty test immediately
 * precedes dequeue. Breaking there leaves FIFO, persistence and inQueue intact
 * and still executes the original ticket expiry pass.
 */
@Pseudo
@Mixin(targets = "rbasamoyai.ritchiesprojectilelib.chunkloading.ChunkManager", remap = false)
public abstract class MixinProjectileChunkQueue {
    @Shadow @Final private LongArrayFIFOQueue queue;
    @Shadow @Final private Long2IntOpenHashMap loaded;
    @Unique private long radar87$started;
    @Unique private int radar87$processed;
    @Unique private int radar87$yielded;
    @Unique private int radar87$minimum;
    @Unique private static MethodHandle radar87$probe;
    @Unique private static boolean radar87$resolved;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true, require = 0)
    private void radar87$start(ServerLevel level, CallbackInfo ci) {
        radar87$processed = radar87$yielded = 0;
        if (queue.isEmpty() && loaded.isEmpty()) {
            ci.cancel();
            return;
        }
        radar87$started = System.nanoTime();
        // Progress even on slow disks. Under sustained pressure ramp back up
        // toward the library limit so a cold head cannot starve the queue.
        radar87$minimum = 1 + queue.size() / 16;
    }

    @Redirect(method = "tick", at = @At(value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/longs/LongArrayFIFOQueue;isEmpty()Z"), require = 0)
    private boolean radar87$yieldBeforeColdRead(LongArrayFIFOQueue pending, ServerLevel level) {
        if (pending.isEmpty()) return true;
        if (radar87$minimum > 0 && radar87$processed >= radar87$minimum
                && System.nanoTime() - radar87$started >= 2_000_000L) {
            long key = pending.firstLong();
            if (loaded.getOrDefault(key, -1) < 0 && !level.getForcedChunks().contains(key)
                    && level.getChunkSource().getChunkNow((int) key, (int) (key >>> 32)) == null) {
                radar87$yielded = 1;
                return true;
            }
        }
        ++radar87$processed;
        return false;
    }

    @Inject(method = "tick", at = @At("RETURN"), require = 0)
    private void radar87$record(ServerLevel level, CallbackInfo ci) {
        if (radar87$processed == 0) return;
        long elapsed = System.nanoTime() - radar87$started;
        // Do not link RPL's module to addon classes. Measurement is optional.
        try {
            if (!radar87$resolved) {
                radar87$resolved = true;
                Object mod = net.minecraftforge.fml.ModList.get().getModContainerById("radaraddon")
                        .map(net.minecraftforge.fml.ModContainer::getMod).orElse(null);
                ClassLoader loader = mod == null ? Thread.currentThread().getContextClassLoader()
                        : mod.getClass().getClassLoader();
                Class<?> cls = Class.forName("com.yourname.radaraddon.debug.AirCombatProbe", true, loader);
                radar87$probe = MethodHandles.publicLookup().findStatic(cls, "projectileQueue",
                        MethodType.methodType(void.class, int.class, int.class, long.class));
            }
            if (radar87$probe != null) radar87$probe.invokeExact(radar87$processed, radar87$yielded, elapsed);
        } catch (Throwable unavailable) {
            if (unavailable instanceof VirtualMachineError fatal) throw fatal;
            if (unavailable instanceof ThreadDeath death) throw death;
            radar87$probe = null;
            System.err.println("[RadarAddon] RPL queue timing unavailable. " + unavailable);
        }
    }
}
