package com.verr1.taov.mixin.explosion;

import com.verr1.taov.misc.track.ProjectileTracker;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.ImpactResult;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

@Mixin({AbstractBigCannonProjectile.class})
public class MixinAbstractBigCannonProjectile {
   @Inject(
      method = {"calculateBlockPenetration"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/level/Level;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z",
         remap = true
      )},
      remap = false
   )
   void track(ProjectileContext projectileContext, BlockState state, BlockHitResult blockHitResult, CallbackInfoReturnable<ImpactResult> cir) {
      AbstractBigCannonProjectile self = AbstractBigCannonProjectile.class.cast(this);
      if (state != null) {
         ProjectileTracker.onProjectilePenetrate(self.m_9236_(), self, state);
      }
   }
}
