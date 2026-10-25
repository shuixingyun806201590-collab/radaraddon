package com.verr1.controlcraft.mixin.controlchair;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.InputConstants.Key;
import com.verr1.controlcraft.foundation.input.ControlChairClientInput;
import com.verr1.controlcraft.foundation.managers.ClientControlChairManager;
import com.verr1.controlcraft.registry.ControlCraftAllKeyBindings;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({KeyboardHandler.class})
public class MixinKeyboardHandler {
   @Inject(
      method = {"keyPress"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void controlCraft$captureChairKeyboard(long windowPointer, int key, int scanCode, int action, int modifiers, CallbackInfo ci) {
      Minecraft minecraft = Minecraft.m_91087_();
      if (windowPointer == minecraft.m_91268_().m_85439_()) {
         if (ClientControlChairManager.isInputCaptured() && minecraft.f_91080_ == null) {
            Key inputKey = InputConstants.m_84827_(key, scanCode);
            if (key != 256
               && !minecraft.f_91066_.f_92103_.isActiveAndMatches(inputKey)
               && !((KeyMapping)ControlCraftAllKeyBindings.LINK_LAST_CAMERA.get()).isActiveAndMatches(inputKey)
               && !ClientControlChairManager.isReservedKey(key, scanCode)) {
               boolean pressed = action != 0;
               ControlChairClientInput.onCapturedKeyInput(key, pressed);
               ci.cancel();
            }
         }
      }
   }
}
