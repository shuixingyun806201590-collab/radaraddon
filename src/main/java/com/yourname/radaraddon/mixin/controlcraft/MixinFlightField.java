package com.yourname.radaraddon.mixin.controlcraft;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Preserve CC writers, including Lua. Only leased actuator fields expose the short-lived pilot demand. */
@Pseudo
@Mixin(targets="com.verr1.controlcraft.foundation.data.SynchronizedField",remap=false)
public abstract class MixinFlightField {
    @Unique public volatile Double radar$pilotDemand;
    @Unique public volatile long radar$pilotExpiry;

    @Inject(method="read()Ljava/lang/Object;",at=@At("HEAD"),cancellable=true,remap=false,require=0)
    private void radar$pilotRead(CallbackInfoReturnable<Object> result) {
        Double value=radar$pilotDemand;
        if(value!=null && System.nanoTime()-radar$pilotExpiry<0) result.setReturnValue(value);
    }
}
