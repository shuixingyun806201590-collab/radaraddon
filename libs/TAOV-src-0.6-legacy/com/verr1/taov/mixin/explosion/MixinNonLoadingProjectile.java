package com.verr1.taov.mixin.explosion;

import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.FuzedRackedProjectile;
import com.verr1.cbcswap.projectile.AbstractCannonShaojectile;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.shao.shaolib.api.LodRaycastAPI;
import net.shao.shaolib.projectile.NonLoadingProjectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

@Mixin({NonLoadingProjectile.class})
public class MixinNonLoadingProjectile {
   @Inject(
      method = {"hitBlock"},
      at = {@At("HEAD")},
      cancellable = true,
      remap = false
   )
   void doNotHitShooter(ServerLevel level, Vec3 position, Vec3 nextPosition, boolean includeFluids, CallbackInfoReturnable<BlockHitResult> cir) {
      long id = -1L;
      NonLoadingProjectile self = NonLoadingProjectile.class.cast(this);
      if (self instanceof AbstractCannonShaojectile acs) {
         AbstractCannonProjectile original = acs.original();
         if (filter(original)) {
            id = original.getPersistentData().m_128454_("source_ship_id");
         }
      }

      long finalId = id;
      cir.setReturnValue(LodRaycastAPI.clipActualOrCachedIncludeShips(level, position, nextPosition, true, includeFluids, s -> s.getId() != finalId));
      cir.cancel();
   }

   private static boolean filter(AbstractCannonProjectile projectile) {
      return projectile instanceof FuzedRackedProjectile || projectile instanceof AbstractAutocannonProjectile;
   }
}
