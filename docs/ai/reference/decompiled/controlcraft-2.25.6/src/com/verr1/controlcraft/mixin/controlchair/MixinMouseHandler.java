package com.verr1.controlcraft.mixin.controlchair;

import com.verr1.controlcraft.foundation.input.ControlChairClientInput;
import com.verr1.controlcraft.foundation.managers.ClientControlChairManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({MouseHandler.class})
public class MixinMouseHandler {
   @Inject(
      method = {"onPress"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void controlCraft$captureChairMouseButtons(long windowPointer, int button, int action, int modifiers, CallbackInfo ci) {
      Minecraft minecraft = Minecraft.m_91087_();
      if (windowPointer == minecraft.m_91268_().m_85439_()) {
         if (ClientControlChairManager.isInputCaptured() && minecraft.f_91080_ == null) {
            boolean pressed = action != 0;
            ControlChairClientInput.onCapturedMouseButton(button, pressed);
            ci.cancel();
         }
      }
   }

   @Inject(
      method = {"turnPlayer"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void controlCraft$captureChairMouseTurn(CallbackInfo ci) {
      if (!ClientControlChairManager.hasActiveChair()) {
         ControlChairClientInput.resetMouseTurnBaseline();
      } else if (ClientControlChairManager.shouldCancelMouseTurn()) {
         MouseHandler self = (MouseHandler)this;
         ControlChairClientInput.captureLockedMouseTurn(self.getXVelocity(), self.getYVelocity());
         ClientControlChairManager.applyLockedView();
         ci.cancel();
      } else {
         ControlChairClientInput.resetMouseTurnBaseline();
      }
   }
}
