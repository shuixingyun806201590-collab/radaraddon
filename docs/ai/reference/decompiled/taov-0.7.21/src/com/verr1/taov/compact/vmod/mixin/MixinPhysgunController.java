package com.verr1.taov.compact.vmod.mixin;

import com.verr1.taov.TaovMod;
import com.verr1.taov.compact.vmod.AIPhysgunGuard;
import kotlin.jvm.functions.Function1;
import net.spaceeye.vmod.physgun.PlayerPhysgunState;
import net.spaceeye.vmod.shipAttachments.PhysgunController;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.core.api.ships.PhysShip;

@Mixin(
   value = {PhysgunController.class},
   remap = false
)
public class MixinPhysgunController {
   @Shadow
   private PlayerPhysgunState sharedState;

   @Inject(
      method = {"applyForcesAndLookupPhysShips"},
      at = {@At("HEAD")},
      cancellable = true,
      remap = false
   )
   private void taov$blockNonCreativeOnAIShips(PhysShip physShip, Function1<? super Long, ? extends PhysShip> lookupPhysShip, CallbackInfo ci) {
      PlayerPhysgunState state = this.sharedState;
      if (state != null && AIPhysgunGuard.shouldBlock(physShip.getId(), state.getServerPlayer())) {
         TaovMod.LOGGER.debug("avoided control from vmod");
         state.setMainShipId(-1L);
         state.getCaughtShipIds().clear();
         this.sharedState = null;
         ci.cancel();
      }
   }
}
