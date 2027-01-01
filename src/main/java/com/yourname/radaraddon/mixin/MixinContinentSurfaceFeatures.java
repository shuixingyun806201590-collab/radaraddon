package com.yourname.radaraddon.mixin;

import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.RandomPatchFeature;
import net.minecraft.world.level.levelgen.feature.LakeFeature;
import net.minecraft.world.level.levelgen.feature.SpringFeature;
import net.minecraft.world.level.levelgen.feature.TreeFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** Native targets retain only JDK/Minecraft types; mod-side policy is resolved after mod initialization. */
@Mixin({TreeFeature.class, LakeFeature.class, SpringFeature.class, RandomPatchFeature.class})
public abstract class MixinContinentSurfaceFeatures {
    @Unique private static volatile Method radaraddon$continentFeaturePolicy;

    @Inject(method = {"place(Lnet/minecraft/world/level/levelgen/feature/FeaturePlaceContext;)Z",
            "m_142674_(Lnet/minecraft/world/level/levelgen/feature/FeaturePlaceContext;)Z"},
            at = @At("HEAD"), cancellable = true, remap = false, require = 1)
    private void radaraddon$checkContinentFeature(FeaturePlaceContext<?> context, CallbackInfoReturnable<Boolean> result) {
        if ((Object)this instanceof RandomPatchFeature && !(context.level() instanceof net.minecraft.server.level.WorldGenRegion)) return;
        try {
            Method hook = radaraddon$continentFeaturePolicy;
            if (hook == null) radaraddon$continentFeaturePolicy = hook = Class.forName(
                    "com.yourname.radaraddon.worldgen.continent.ContinentPlacementGuards")
                    .getMethod("placeFeature", Object.class, FeaturePlaceContext.class);
            Boolean decision = (Boolean) hook.invoke(null, this, context);
            if (decision != null) result.setReturnValue(decision);
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new IllegalStateException("Continent feature policy failed", cause);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Continent feature policy bridge is missing", failure);
        }
    }
}
