/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.Pseudo
 *  org.spongepowered.asm.mixin.injection.At
 *  org.spongepowered.asm.mixin.injection.Inject
 *  org.spongepowered.asm.mixin.injection.callback.CallbackInfo
 *  org.valkyrienskies.core.impl.shadow.At
 */
package com.verr1.controlcraft.mixin;

import com.verr1.controlcraft.events.ControlCraftEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value={org.valkyrienskies.core.impl.shadow.At.class})
public abstract class MixinAt {
    @Inject(method={"a(Lorg/joml/Vector3dc;D)V"}, at={@At(value="HEAD")}, remap=false)
    void ControlCraft$onPhysicsTickStart(CallbackInfo ci) {
        ControlCraftEvents.onPhysicsTickStart();
    }

    @Inject(method={"a(Lorg/joml/Vector3dc;D)V"}, at={@At(value="TAIL")}, remap=false)
    void ControlCraft$onPhysicsTickEnd(CallbackInfo ci) {
        ControlCraftEvents.onPhysicsTickEnd();
    }
}

