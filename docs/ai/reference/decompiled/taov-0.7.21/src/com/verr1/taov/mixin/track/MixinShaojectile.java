package com.verr1.taov.mixin.track;

import com.llamalad7.mixinextras.sugar.Local;
import com.verr1.cbcswap.projectile.AbstractCannonShaojectile;
import com.verr1.taov.misc.track.ConstraintClusterUtil;
import com.verr1.taov.mixinduck.ITrackableEntityDuck;
import java.lang.reflect.Field;
import net.minecraft.world.entity.Entity;
import net.shao.shaolib.projectile.Shaojectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.core.api.ships.Ship;

@Mixin({Shaojectile.class})
public class MixinShaojectile {
   @Inject(
      method = {"spawn"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/shao/shaolib/projectile/ShaoServerLevel;addProjectile(Lnet/shao/shaolib/projectile/Shaojectile;)V"
      )},
      remap = false
   )
   void trackFireShip(CallbackInfo ci, @Local Ship ship) {
      if (ship != null) {
         Shaojectile self = Shaojectile.class.cast(this);
         if (self instanceof AbstractCannonShaojectile acs) {
            try {
               Field f = AbstractCannonShaojectile.class.getDeclaredField("original");
               f.setAccessible(true);
               Entity o = (Entity)f.get(acs);
               o.getPersistentData().m_128356_("source_ship_id", ship.getId());
               ITrackableEntityDuck od = (ITrackableEntityDuck)o;
               od.taovmod$sources().clear();
               od.taovmod$sources().addAll(ConstraintClusterUtil.clusterOf(ship.getId()));
            } catch (IllegalAccessException | ClassCastException | NoSuchFieldException var8) {
            }
         }
      }
   }
}
