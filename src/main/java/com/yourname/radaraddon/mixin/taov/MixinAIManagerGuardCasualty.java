package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity;
import java.lang.reflect.Method;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** TAOV class-loader boundary. Only registered guard tanks enter the casualty implementation. */
@Mixin(value = AIManagerBlockEntity.class, remap = false)
public abstract class MixinAIManagerGuardCasualty {
    @Shadow protected double initialMass;
    @Shadow public abstract double massDeadline();
    @Unique private static Method radarGuard$tick, radarGuard$crash, radarGuard$replace;
    @Unique private static boolean radarGuard$looked, radarGuard$warned;

    @Inject(method = "tickAI", at = @At("RETURN"), remap = false)
    private void radarGuard$health(CallbackInfo ci) {
        try { radarGuard$resolve(); if (radarGuard$tick != null) radarGuard$tick.invoke(null, this, initialMass, massDeadline()); }
        catch (ReflectiveOperationException | LinkageError | RuntimeException error) { radarGuard$warn(error); }
    }
    /** Native NO_MASS schedules discard twice. Our identity-checked terminal queue owns a guard wreck instead. */
    @Inject(method = "scheduleDiscardEvaluation", at = @At("HEAD"), cancellable = true, remap = false)
    private void radarGuard$beforeEvaluation(CallbackInfo ci) {
        try {
            radarGuard$resolve();
            if (radarGuard$tick != null) radarGuard$tick.invoke(null, this, initialMass, massDeadline());
            if (radarGuard$replace != null && Boolean.TRUE.equals(radarGuard$replace.invoke(null, this))) ci.cancel();
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) { radarGuard$warn(error); }
    }
    @Inject(method = "scheduleCrash", at = @At("HEAD"), cancellable = true, remap = false)
    private void radarGuard$fatal(CallbackInfo ci) {
        try {
            radarGuard$resolve();
            if (radarGuard$crash != null) radarGuard$crash.invoke(null, this);
            if (radarGuard$replace != null && Boolean.TRUE.equals(radarGuard$replace.invoke(null, this))) ci.cancel();
        }
        catch (ReflectiveOperationException | LinkageError | RuntimeException error) { radarGuard$warn(error); }
    }
    /** A native buff can reach NO_MASS before the HUD is zero. Its outer branch also owns a bare delayed discard. */
    @Inject(method = "discardOnCondition", at = @At(value = "INVOKE",
            target = "Lcom/verr1/taov/blocks/ai_manager/AIManagerBlockEntity;scheduleCrash()V",
            shift = At.Shift.AFTER), cancellable = true, remap = false)
    private void radarGuard$afterNativeCrash(CallbackInfo ci) {
        try {
            radarGuard$resolve();
            if (radarGuard$replace != null && Boolean.TRUE.equals(radarGuard$replace.invoke(null, this))) ci.cancel();
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) { radarGuard$warn(error); }
    }
    @Inject(method = "selfExplode", at = @At("HEAD"), cancellable = true, remap = false)
    private void radarGuard$nativeExplosion(CallbackInfo ci) {
        try {
            radarGuard$resolve();
            if (radarGuard$replace != null && Boolean.TRUE.equals(radarGuard$replace.invoke(null, this))) ci.cancel();
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) { radarGuard$warn(error); }
    }
    @Unique private static void radarGuard$resolve() throws ReflectiveOperationException {
        if (radarGuard$looked) return;
        radarGuard$looked = true;
        Object mod = net.minecraftforge.fml.ModList.get().getModContainerById("radaraddon")
                .map(net.minecraftforge.fml.ModContainer::getMod).orElse(null);
        ClassLoader cl = mod == null ? Thread.currentThread().getContextClassLoader() : mod.getClass().getClassLoader();
        Class<?> type = Class.forName("com.yourname.radaraddon.ai.ground.guards.GroundGuardCasualties", true, cl);
        radarGuard$tick = type.getMethod("managerTick", Object.class, double.class, double.class);
        radarGuard$crash = type.getMethod("managerCrash", Object.class);
        radarGuard$replace = type.getMethod("replacesExplosion", Object.class);
    }
    @Unique private static void radarGuard$warn(Throwable error) {
        if (radarGuard$warned) return;
        radarGuard$warned = true;
        org.slf4j.LoggerFactory.getLogger("radaraddon").warn("Guard TAOV casualty hook failed", error);
    }
}
