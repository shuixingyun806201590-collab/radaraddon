package com.yourname.radaraddon.mixin;

import java.lang.reflect.Method;
import java.util.ArrayDeque;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Soft link from Minecraft's committed hurt result; missing bridge leaves UNKNOWN, never inferred damage. */
@Mixin(LivingEntity.class)
public abstract class MixinLivingAppliedDamage {
    @Unique private final ArrayDeque<Object> radaraddon$hurtFrames = new ArrayDeque<>();
    @Unique private long radaraddon$hurtTick = Long.MIN_VALUE;
    @Unique private static Method radaraddon$begin, radaraddon$end;
    @Unique private static long radaraddon$lastWarning;

    @Inject(method = {"hurt", "m_6469_"}, at = @At("HEAD"), require = 0, remap = false)
    private void radaraddon$beforeHurt(DamageSource source, float amount, CallbackInfoReturnable<Boolean> ci) {
        LivingEntity self = (LivingEntity)(Object)this;
        if (!(self.level() instanceof ServerLevel level)) return;
        if (radaraddon$hurtTick != level.getGameTime()) { radaraddon$hurtFrames.clear(); radaraddon$hurtTick = level.getGameTime(); }
        Object token = null;
        try {
            if (radaraddon$begin == null) {
                Class<?> bridge = Class.forName("com.yourname.radaraddon.deadlystrike.DsHurtReceipts", true,
                        Thread.currentThread().getContextClassLoader());
                radaraddon$begin = bridge.getMethod("begin", LivingEntity.class, DamageSource.class);
                radaraddon$end = bridge.getMethod("end", Object.class, boolean.class);
            }
            token = radaraddon$begin.invoke(null, self, source);
        } catch (ReflectiveOperationException failure) { radaraddon$warn(failure); }
        radaraddon$hurtFrames.push(token == null ? Boolean.FALSE : token);
    }

    @Inject(method = {"hurt", "m_6469_"}, at = @At("RETURN"), require = 0, remap = false)
    private void radaraddon$afterHurt(DamageSource source, float amount, CallbackInfoReturnable<Boolean> ci) {
        if (radaraddon$hurtFrames.isEmpty()) return;
        Object token = radaraddon$hurtFrames.pop();
        if (token == Boolean.FALSE || radaraddon$end == null) return;
        try { radaraddon$end.invoke(null, token, Boolean.TRUE.equals(ci.getReturnValue())); }
        catch (ReflectiveOperationException failure) { radaraddon$warn(failure); }
    }

    @Unique private static void radaraddon$warn(Exception failure) {
        long now = System.nanoTime();
        if (radaraddon$lastWarning != 0 && now - radaraddon$lastWarning < 10_000_000_000L) return;
        radaraddon$lastWarning = now;
        org.slf4j.LoggerFactory.getLogger("radaraddon-hurt-receipt").warn("Applied damage bridge unavailable; outcome stays UNKNOWN", failure);
    }
}
