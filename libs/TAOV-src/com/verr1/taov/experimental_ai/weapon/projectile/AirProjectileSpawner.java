package com.verr1.taov.experimental_ai.weapon.projectile;

import com.verr1.cbcswap.converter.ConvertAll;
import com.verr1.cbcswap.projectile.AbstractCannonShaojectile;
import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.taov.experimental_ai.weapon.AirWeaponPhysics;
import com.verr1.taov.experimental_ai.weapon.block.ExperimentalAIWeaponBlockEntity;
import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountContext;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Projectile;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class AirProjectileSpawner {
   private AirProjectileSpawner() {
   }

   public static boolean spawn(
      @NotNull AirWeaponMountContext context, @NotNull AirWeaponPhysics physics, @NotNull Vector3dc directionInShip, @NotNull Projectile projectile
   ) {
      Vector3d tossPosition = context.mount().tossPosition();
      Vector3d tossVelocity = context.mount().tossVelocity(physics, directionInShip);
      projectile.m_6034_(tossPosition.x(), tossPosition.y(), tossPosition.z());
      projectile.m_6686_(tossVelocity.x(), tossVelocity.y(), tossVelocity.z(), (float)(tossVelocity.length() / 20.0), (float)context.config().spread());
      projectile.getPersistentData().m_128356_("source_ship_id", fetchId(context));
      if (tossVelocity.length() > 200.0) {
         AbstractCannonShaojectile shao = ConvertAll.dispatch(projectile, (ServerLevel)projectile.m_9236_());
         if (shao != null) {
            shao.spawn();
            return true;
         }
      }

      return context.level().m_7967_(projectile);
   }

   public static long fetchId(AirWeaponMountContext context) {
      return Optional.ofNullable(context.delegate(ExperimentalAIWeaponBlockEntity.class)).<Long>map(OnShipBlockEntity::getShipOrGroundID).orElse(-1L);
   }
}
