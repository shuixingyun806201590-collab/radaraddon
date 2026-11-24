package com.verr1.taov.mixin.explosion;

import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.FuzedRackedProjectile;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.verr1.taov.Config;
import com.verr1.taov.blocks.rocket_rack.IAvoidShooter;
import com.verr1.taov.misc.track.ConstraintClusterUtil;
import com.verr1.taov.misc.track.ProjectileTracker;
import com.verr1.taov.mixinduck.ITrackableEntityDuck;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.shao.shaolib.api.LodRaycastAPI;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

@Mixin({AbstractCannonProjectile.class})
public class MixinAbstractCannonProjectile {
   @Redirect(
      method = {"clipAndDamage"},
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/level/Level;clip(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;",
         ordinal = 0
      )
   )
   private BlockHitResult dontHitShooter(Level instance, ClipContext clipContext) {
      AbstractCannonProjectile self = AbstractCannonProjectile.class.cast(this);
      boolean contains = self.getPersistentData().m_128441_("source_ship_id");
      if (Config.ENABLE_AVOID_SHOOTER && contains && filter(self)) {
         long id = self.getPersistentData().m_128454_("source_ship_id");
         List<Long> cluster = ((ITrackableEntityDuck)self).taovmod$sources();
         if (cluster.isEmpty()) {
            cluster.addAll(ConstraintClusterUtil.clusterOf(id));
         }

         Vec3 start = clipContext.m_45702_();
         Vec3 end = clipContext.m_45693_();
         return LodRaycastAPI.clipVanillaIncludeShips(instance, start, end, true, false, s -> s.getId() != id && !cluster.contains(s.getId()));
      } else {
         return instance.m_45547_(clipContext);
      }
   }

   @WrapOperation(
      method = {"clipAndDamage"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"
      )}
   )
   private List<Entity> dontHitShooterEntity(Level instance, Entity entity, AABB aabb, Operation<List<Entity>> original) {
      AbstractCannonProjectile self = AbstractCannonProjectile.class.cast(this);
      boolean contains = self.getPersistentData().m_128441_("source_ship_id");
      List<Entity> entities = (List<Entity>)original.call(new Object[]{instance, entity, aabb});
      if (Config.ENABLE_AVOID_SHOOTER && contains && filter(self)) {
         long id = self.getPersistentData().m_128454_("source_ship_id");
         return entities.stream().filter(e -> e instanceof Player && ProjectileTracker.info(e) != id).toList();
      } else {
         return entities;
      }
   }

   private static boolean filter(AbstractCannonProjectile projectile) {
      return projectile instanceof FuzedRackedProjectile || projectile instanceof AbstractAutocannonProjectile || projectile instanceof IAvoidShooter;
   }
}
