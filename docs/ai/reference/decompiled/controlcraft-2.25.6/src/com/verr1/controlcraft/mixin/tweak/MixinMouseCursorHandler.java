package com.verr1.controlcraft.mixin.tweak;

import com.getitemfromblock.create_tweaked_controllers.input.MouseCursorHandler;
import com.verr1.controlcraft.content.compact.tweak.TweakMouseLockState;
import com.verr1.controlcraft.utils.VSAccessUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({MouseCursorHandler.class})
public class MixinMouseCursorHandler {
   @Inject(
      method = {"CancelPlayerTurn"},
      at = {@At("HEAD")},
      cancellable = true,
      remap = false
   )
   private static void controlCraft$stabilizeMountedView(CallbackInfo ci) {
      LocalPlayer player = Minecraft.m_91087_().f_91074_;
      if (player != null && TweakMouseLockState.isActive()) {
         if (VSAccessUtils.getShipMountedTo(player) != null) {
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
      }
   }

   @Inject(
      method = {"ActivateMouseLock"},
      at = {@At("TAIL")},
      remap = false
   )
   private static void controlCraft$captureLockedView(CallbackInfo ci) {
      LocalPlayer player = Minecraft.m_91087_().f_91074_;
      if (player == null) {
         TweakMouseLockState.deactivate();
      } else {
         TweakMouseLockState.activate(player.m_146909_(), player.m_146908_());
      }
   }

   @Inject(
      method = {"DeactivateMouseLock"},
      at = {@At("TAIL")},
      remap = false
   )
   private static void controlCraft$clearLockedView(CallbackInfo ci) {
      TweakMouseLockState.deactivate();
   }
}
