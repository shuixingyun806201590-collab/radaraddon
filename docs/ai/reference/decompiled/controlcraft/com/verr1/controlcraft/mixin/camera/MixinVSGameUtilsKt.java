/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.player.LocalPlayer
 *  net.minecraft.world.entity.Entity
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.injection.At
 *  org.spongepowered.asm.mixin.injection.Inject
 *  org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable
 *  org.valkyrienskies.mod.common.VSGameUtilsKt
 *  org.valkyrienskies.mod.common.entity.ShipMountedToData
 */
package com.verr1.controlcraft.mixin.camera;

import com.verr1.controlcraft.foundation.managers.ClientCameraManager;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.entity.ShipMountedToData;

@Mixin(value={VSGameUtilsKt.class})
public abstract class MixinVSGameUtilsKt {
    @Inject(method={"getShipMountedToData"}, at={@At(value="RETURN")}, remap=false, cancellable=true)
    private static void controlCraft$getShipMountedToData(Entity passenger, Float partialTicks, CallbackInfoReturnable<ShipMountedToData> cir) {
        if (passenger instanceof LocalPlayer && passenger.m_9236_().f_46443_ && ClientCameraManager.getLinkedCamera() != null) {
            cir.setReturnValue(null);
        }
    }
}

