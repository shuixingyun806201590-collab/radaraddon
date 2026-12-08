package com.yourname.radaraddon.mixin.vs;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.HashSet;
import java.util.UUID;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Let VS perform its ordinary watch/unwatch lifecycle, instead of adding shipyard tickets. */
@Mixin(targets="org.valkyrienskies.mod.common.util.MinecraftPlayer", remap=false)
public abstract class MixinImpactShipWatch {
    @Shadow public abstract UUID getUuid();
    @Unique private static MethodHandle radar$impactWatch;
    @Inject(method="getForceWatchingShips()Ljava/util/HashSet;", at=@At("RETURN"), cancellable=true, require=1, remap=false)
    private void radar$watch(CallbackInfoReturnable<HashSet<Long>> cir) {
        try {
            if (radar$impactWatch == null) radar$impactWatch = MethodHandles.publicLookup().findStatic(
                    Class.forName("com.yourname.radaraddon.vs2.VsPhysics"), "impactWatches",
                    MethodType.methodType(HashSet.class, UUID.class, HashSet.class));
            HashSet<Long> result = (HashSet<Long>) radar$impactWatch.invokeExact(getUuid(), cir.getReturnValue());
            cir.setReturnValue(result);
        } catch (Throwable failure) {
            throw new IllegalStateException("Impact ship watch bridge failed", failure);
        }
    }
}
