/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.getitemfromblock.create_tweaked_controllers.input.MouseCursorHandler
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.player.LocalPlayer
 *  net.minecraft.world.entity.Entity
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.injection.At
 *  org.spongepowered.asm.mixin.injection.Inject
 *  org.spongepowered.asm.mixin.injection.callback.CallbackInfo
 */
package com.verr1.controlcraft.mixin.tweak;

import com.getitemfromblock.create_tweaked_controllers.input.MouseCursorHandler;
import com.verr1.controlcraft.content.compact.tweak.TweakMouseLockState;
import com.verr1.controlcraft.utils.VSAccessUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value={MouseCursorHandler.class})
public class MixinMouseCursorHandler {
    @Inject(method={"CancelPlayerTurn"}, at={@At(value="HEAD")}, cancellable=true, remap=false)
    private static void controlCraft$stabilizeMountedView(CallbackInfo ci) {
        LocalPlayer player = Minecraft.m_91087_().f_91074_;
        if (player == null || !TweakMouseLockState.isActive()) {
            return;
        }
        if (VSAccessUtils.getShipMountedTo((Entity)player) == null) {
            return;
        }
        float lockedPitch = TweakMouseLockState.lockedPitch();
        float lockedYaw = TweakMouseLockState.lockedYaw();
        player.m_146926_(lockedPitch);
        player.m_146922_(lockedYaw);
        player.f_19860_ = lockedPitch;
        player.f_19859_ = lockedYaw;
        player.f_20885_ = lockedYaw;
        player.f_20886_ = lockedYaw;
        player.f_20883_ = lockedYaw;
        player.f_20884_ = lockedYaw;
        player.f_108586_ = lockedPitch;
        player.f_108585_ = lockedYaw;
        player.f_108588_ = lockedPitch;
        player.f_108587_ = lockedYaw;
        ci.cancel();
    }

    @Inject(method={"ActivateMouseLock"}, at={@At(value="TAIL")}, remap=false)
    private static void controlCraft$captureLockedView(CallbackInfo ci) {
        LocalPlayer player = Minecraft.m_91087_().f_91074_;
        if (player == null) {
            TweakMouseLockState.deactivate();
            return;
        }
        TweakMouseLockState.activate(player.m_146909_(), player.m_146908_());
    }

    @Inject(method={"DeactivateMouseLock"}, at={@At(value="TAIL")}, remap=false)
    private static void controlCraft$clearLockedView(CallbackInfo ci) {
        TweakMouseLockState.deactivate();
    }
}

