package com.verr1.taov.foundation.ai.context;

import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.mixinducks.IEntityDuck;
import com.verr1.taov.blocks.cannon_control.big_cannon.TargetStatus;
import com.verr1.taov.misc.track.ProjectileTracker;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.targeting.IAITarget;
import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBd;
import org.joml.primitives.AABBdc;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;

public interface INonNullAITarget extends IAITarget {
   TargetStatus status();

   @NotNull
   @Override
   Vector3dc position();

   void clear();

   AABBdc aabb();

   @Override
   boolean isRemoved();

   default AABBdc normalizedAABB() {
      AABBdc aabb = this.aabb();
      if (aabb == null) {
         return new AABBd();
      } else {
         return (AABBdc)(Double.isFinite(aabb.maxX())
               && Double.isFinite(aabb.minX())
               && Double.isFinite(aabb.maxY())
               && Double.isFinite(aabb.minY())
               && Double.isFinite(aabb.maxZ())
               && Double.isFinite(aabb.minZ())
            ? aabb
            : new AABBd());
      }
   }

   static IAITarget ofDraggablePlayer(final ServerPlayer entity) {
      return new IAITarget() {
         private Optional<ServerShip> ship() {
            long id = ProjectileTracker.info(entity);
            return id == -1L ? Optional.empty() : AIServer.MANAGER.getShipOf(id);
         }

         private Vector3dc fallBackVelocity() {
            return entity instanceof IEntityDuck duck
               ? ValkyrienSkies.toJOML(duck.controlCraft$velocityObserver())
               : ValkyrienSkies.toJOML(entity.m_20184_()).mul(0.05);
         }

         @NotNull
         @Override
         public Vector3dc position() {
            return new Vector3d(entity.m_20185_(), entity.m_20186_(), entity.m_20189_());
         }

         @NotNull
         @Override
         public Vector3dc velocity() {
            Optional<ServerShip> shipOpt = this.ship();
            return shipOpt.<Vector3dc>map(Ship::getVelocity).orElseGet(this::fallBackVelocity);
         }

         @Override
         public boolean isRemoved() {
            return entity.m_213877_();
         }
      };
   }
}
