package com.verr1.taov.mixin.track;

import com.verr1.taov.misc.track.ConstraintClusterUtil;
import com.verr1.taov.mixinduck.ITrackableEntityDuck;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.entity.handling.WorldEntityHandler;

@Mixin({WorldEntityHandler.class})
public class MixinWorldEntityHandler {
   @Inject(
      method = {"freshEntityInShipyard"},
      at = {@At("HEAD")},
      remap = false
   )
   void trackFireShip(Entity entity, Ship ship, CallbackInfo ci) {
      if (entity instanceof Projectile) {
         entity.getPersistentData().m_128356_("source_ship_id", ship.getId());
      }

      if (entity instanceof ITrackableEntityDuck od) {
         od.taovmod$sources().clear();
         od.taovmod$sources().addAll(ConstraintClusterUtil.clusterOf(ship.getId()));
      }
   }
}
