package com.verr1.taov.mixin.gameplay;

import com.verr1.controlcraft.content.blocks.motor.AbstractMotor;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({AbstractMotor.class})
public class MixinAbstractMotor {
   @Shadow(
      remap = false
   )
   protected Vector3d selfOffset;
   @Shadow(
      remap = false
   )
   protected Vector3d compOffset;
   private static final double MIN = -32.0;
   private static final double MAX = 32.0;

   @Inject(
      method = {"setSelfOffset"},
      at = {@At(
         value = "INVOKE",
         target = "Lcom/verr1/controlcraft/content/blocks/motor/AbstractMotor;queueUpdate([Lcom/verr1/controlcraft/foundation/data/NetworkKey;)V",
         remap = false
      )},
      remap = false
   )
   void clamp0(Vector3dc selfOffset, CallbackInfo ci) {
      this.selfOffset = new Vector3d(
         Math.min(32.0, Math.max(-32.0, selfOffset.x())), Math.min(32.0, Math.max(-32.0, selfOffset.y())), Math.min(32.0, Math.max(-32.0, selfOffset.z()))
      );
   }

   @Inject(
      method = {"setCompOffset"},
      at = {@At("RETURN")},
      remap = false
   )
   void clamp1(Vector3dc selfOffset, CallbackInfo ci) {
      this.compOffset = new Vector3d(
         Math.min(32.0, Math.max(-32.0, selfOffset.x())), Math.min(32.0, Math.max(-32.0, selfOffset.y())), Math.min(32.0, Math.max(-32.0, selfOffset.z()))
      );
   }
}
