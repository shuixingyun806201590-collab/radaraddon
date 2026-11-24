package com.verr1.taov.mixin.explosion;

import com.verr1.taov.mixinduck.INerfableExplosion;
import com.verr1.taov.util.TaovShipUtils;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({ExplosionDamageCalculator.class})
public class MixinDamageCalculator {
   @Inject(
      method = {"getBlockExplosionResistance"},
      at = {@At("RETURN")},
      cancellable = true
   )
   void modifyResistance(
      Explosion explosion, BlockGetter world, BlockPos pos, BlockState blockState, FluidState fluidState, CallbackInfoReturnable<Optional<Float>> cir
   ) {
      if (explosion instanceof INerfableExplosion duck) {
         double ratio = duck.taovmod$explosionResistanceModifier();
         double add = TaovShipUtils.isOnShipFastCheck(pos) ? 0.0 : duck.taovmod$additionalExplosionResistance();
         cir.setReturnValue(((Optional)cir.getReturnValue()).map(f -> f * (float)ratio + (float)add));
      }
   }
}
