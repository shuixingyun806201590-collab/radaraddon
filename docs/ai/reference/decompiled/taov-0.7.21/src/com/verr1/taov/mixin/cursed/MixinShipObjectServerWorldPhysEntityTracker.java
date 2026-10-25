package com.verr1.taov.mixin.cursed;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.verr1.controlcraft.utils.MinecraftUtils;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.valkyrienskies.core.apigame.physics.PhysicsEntityServer;
import org.valkyrienskies.core.apigame.world.IPlayer;
import org.valkyrienskies.core.impl.shadow.Ab;
import org.valkyrienskies.core.impl.shadow.Ac;

@Mixin({Ac.class})
public class MixinShipObjectServerWorldPhysEntityTracker {
   @Inject(
      method = {"a(Ljava/util/Set;Ljava/util/Set;Ljava/lang/Iterable;Ljava/lang/Iterable;)Lorg/valkyrienskies/core/impl/shadow/Ab;"},
      at = {@At(
         value = "INVOKE",
         target = "Lkotlin/jvm/internal/Intrinsics;checkNotNull(Ljava/lang/Object;)V",
         remap = false
      )},
      cancellable = true,
      remap = false
   )
   private void avoidNPE0(
      Set<? extends IPlayer> players,
      Set<? extends IPlayer> lastTickPlayers,
      Iterable<PhysicsEntityServer> physEntities,
      Iterable<Long> deletedPhysEntities,
      CallbackInfoReturnable<Ab> cir
   ) {
      cir.cancel();
   }

   @WrapOperation(
      method = {"a(Ljava/util/Set;Ljava/util/Set;Ljava/lang/Iterable;Ljava/lang/Iterable;)Lorg/valkyrienskies/core/impl/shadow/Ab;"},
      at = {@At(
         value = "INVOKE",
         target = "Ljava/util/Set;remove(Ljava/lang/Object;)Z",
         ordinal = 1,
         remap = false
      )},
      remap = false
   )
   private boolean avoidNPE1(Set<?> instance, Object e, Operation<Boolean> original) {
      if (instance != null) {
         return (Boolean)original.call(new Object[]{instance, e});
      } else {
         MinecraftUtils.broadcastMessage("Taov Mixin Has Rejected A Possible NPE");
         return false;
      }
   }
}
