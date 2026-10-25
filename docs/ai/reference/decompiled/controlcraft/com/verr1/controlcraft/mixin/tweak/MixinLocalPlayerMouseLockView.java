/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.player.LocalPlayer
 *  net.minecraft.world.entity.Entity
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.Unique
 *  org.spongepowered.asm.mixin.injection.At
 *  org.spongepowered.asm.mixin.injection.Inject
 *  org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable
 *  org.valkyrienskies.mod.common.VSGameUtilsKt
 */
package com.verr1.controlcraft.mixin.tweak;

import com.verr1.controlcraft.content.compact.tweak.TweakMouseLockState;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

@Mixin(value={LocalPlayer.class}, priority=1500)
public abstract class MixinLocalPlayerMouseLockView {
    @Inject(method={"getViewYRot"}, at={@At(value="HEAD")}, cancellable=true)
    private void controlCraft$useLockedYaw(float partialTick, CallbackInfoReturnable<Float> cir) {
        if (this.controlCraft$shouldUseLockedView()) {
            cir.setReturnValue((Object)Float.valueOf(TweakMouseLockState.lockedYaw()));
        }
    }

    @Inject(method={"getViewXRot"}, at={@At(value="HEAD")}, cancellable=true)
    private void controlCraft$useLockedPitch(float partialTick, CallbackInfoReturnable<Float> cir) {
        if (this.controlCraft$shouldUseLockedView()) {
            cir.setReturnValue((Object)Float.valueOf(TweakMouseLockState.lockedPitch()));
        }
    }

    @Unique
    private boolean controlCraft$shouldUseLockedView() {
        if (!TweakMouseLockState.isActive()) {
            return false;
        }
        return VSGameUtilsKt.getShipMountedTo((Entity)((Entity)this)) != null;
    }
}

