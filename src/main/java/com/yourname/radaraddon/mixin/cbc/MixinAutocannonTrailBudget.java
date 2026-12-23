package com.yourname.radaraddon.mixin.cbc;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.effects.particles.smoke.TrailSmokeParticleData;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

/** Client only. The integrated server shares this transformed class, so it must always pass through. */
@Mixin(value = AbstractAutocannonProjectile.class, remap = false)
abstract class MixinAutocannonTrailBudget {
    @Unique private static MethodHandle radar$trailStart, radar$trailSelect, radar$trailEnd, radar$trailLife;
    @Unique private static boolean radar$trailUnavailable;
    @Unique private int radar$trailRequested, radar$trailEmitted, radar$trailMask;
    @Unique private long radar$trailStarted;

    @Inject(method = {"m_8119_()V", "tick()V"}, at = @At("HEAD"), remap = false, require = 0)
    private void radar$trailBegin(CallbackInfo ci) {
        if (!((Entity) (Object) this).level().isClientSide || radar$trailUnavailable) return;
        radar$trailRequested = radar$trailEmitted = 0;
        try {
            if (radar$trailStart == null) {
                Object mod = ModList.get().getModContainerById("radaraddon").orElseThrow().getMod();
                Class<?> bridge = Class.forName("com.yourname.radaraddon.client.perf.CbcVisualWork", true,
                        mod.getClass().getClassLoader());
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                radar$trailLife = lookup.findStatic(bridge, "trailLife", MethodType.methodType(int.class, int.class));
                radar$trailSelect = lookup.findStatic(bridge, "select", MethodType.methodType(int.class, Entity.class, int.class));
                radar$trailEnd = lookup.findStatic(bridge, "endTick", MethodType.methodType(void.class, long.class, int.class, int.class));
                radar$trailStart = lookup.findStatic(bridge, "startTick", MethodType.methodType(long.class));
            }
            radar$trailStarted = (long) radar$trailStart.invokeExact();
        } catch (Throwable ex) {
            radar$trailFallback(ex);
        }
    }

    @ModifyArg(method = {"m_8119_()V", "tick()V"}, index = 0, remap = false, require = 0,
            at = @At(value = "INVOKE", target = "Lrbasamoyai/createbigcannons/effects/particles/smoke/TrailSmokeParticleData;<init>(I)V"))
    private int radar$smokeLife(int original) {
        if (radar$trailUnavailable || radar$trailLife == null || !((Entity)(Object)this).level().isClientSide) return original;
        try { return (int) radar$trailLife.invokeExact(original); }
        catch (Throwable ex) { radar$trailFallback(ex); return original; }
    }

    // CBC 5.8.3edited has exactly two such calls (10 + optionally 20 samples).
    // Keep all its interpolation, sounds, impacts and shared RNG draws intact.
    @WrapWithCondition(method = {"m_8119_()V", "tick()V"}, remap = false, require = 0,
            at = {
                @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;m_6485_(Lnet/minecraft/core/particles/ParticleOptions;ZDDDDDD)V"),
                @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;addAlwaysVisibleParticle(Lnet/minecraft/core/particles/ParticleOptions;ZDDDDDD)V")
            })
    private boolean radar$trailParticle(Level level, ParticleOptions particle, boolean force,
                                         double x, double y, double z, double vx, double vy, double vz) {
        if (!level.isClientSide || radar$trailUnavailable || radar$trailStart == null
                || !(particle instanceof TrailSmokeParticleData)) return true;
        int sample = radar$trailRequested++;
        if (sample % 10 == 0) {
            try {
                radar$trailMask = (int) radar$trailSelect.invokeExact((Entity) (Object) this, sample / 10);
            } catch (Throwable ex) {
                radar$trailFallback(ex);
                return true;
            }
        }
        if ((radar$trailMask & (1 << (sample % 10))) == 0) return false;
        radar$trailEmitted++;
        return true;
    }

    @Inject(method = {"m_8119_()V", "tick()V"}, at = @At("RETURN"), remap = false, require = 0)
    private void radar$trailFinish(CallbackInfo ci) {
        if (radar$trailStarted == 0 || radar$trailUnavailable) return;
        try {
            radar$trailEnd.invokeExact(radar$trailStarted, radar$trailRequested, radar$trailEmitted);
        } catch (Throwable ex) {
            radar$trailFallback(ex);
        }
    }

    @Unique
    private static void radar$trailFallback(Throwable ex) {
        if (ex instanceof VirtualMachineError fatal) throw fatal;
        if (ex instanceof ThreadDeath death) throw death;
        radar$trailUnavailable = true;
        System.err.println("[RadarAddon] CBC smoke bridge unavailable, using original trail. " + ex);
    }
}
