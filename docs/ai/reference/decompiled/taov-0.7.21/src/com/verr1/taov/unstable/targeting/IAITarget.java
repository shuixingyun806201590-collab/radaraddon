package com.verr1.taov.unstable.targeting;

import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.mixinducks.IEntityDuck;
import com.verr1.taov.unstable.AIServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBdc;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;

public interface IAITarget {
   @Nullable
   Vector3dc position();

   @NotNull
   Vector3dc velocity();

   default boolean isRemoved() {
      return false;
   }

   static IAITarget ofShip(final long id) {
      return new IAITarget() {
         @Override
         public Vector3dc position() {
            return (Vector3dc)AIServer.MANAGER.getShipOf(id).map(s -> {
               Vector3dc pos = s.getTransform().getPositionInWorld();
               AABBdc box = s.getWorldAABB();
               double deltaY = box.maxY() - box.minY();
               return new Vector3d(pos.x(), pos.y() + deltaY / 5.0, pos.z());
            }).orElse(null);
         }

         @NotNull
         @Override
         public Vector3dc velocity() {
            return AIServer.MANAGER.getShipOf(id).<Vector3dc>map(Ship::getVelocity).orElse(new Vector3d());
         }

         @Override
         public boolean isRemoved() {
            return AIServer.MANAGER.getShipOf(id).isEmpty();
         }
      };
   }

   static IAITarget ofFixed(final Vector3dc position) {
      return new IAITarget() {
         @Override
         public Vector3dc position() {
            return position;
         }

         @NotNull
         @Override
         public Vector3dc velocity() {
            return new Vector3d();
         }
      };
   }

   static IAITarget ofShipLocation(final Vector3dc blockPositionShip, final ServerLevel level) {
      return new IAITarget() {
         final BlockPos blockPos = BlockPos.m_274446_(ValkyrienSkies.toMinecraft(blockPositionShip));

         ServerShip ship() {
            return AIServer.MANAGER.getShipAt(WorldBlockPos.of(level, this.blockPos)).orElse(null);
         }

         @Nullable
         @Override
         public Vector3dc position() {
            ServerShip ship = this.ship();
            return (Vector3dc)(ship == null ? blockPositionShip : ship.getShipToWorld().transformPosition(blockPositionShip, new Vector3d()));
         }

         @NotNull
         @Override
         public Vector3dc velocity() {
            return IAITarget._velocity(blockPositionShip, level);
         }

         @Override
         public boolean isRemoved() {
            return this.ship() == null;
         }
      };
   }

   @NotNull
   static Vector3dc _velocity(Vector3dc blockPositionShip, ServerLevel level) {
      BlockPos blockPos = BlockPos.m_274446_(ValkyrienSkies.toMinecraft(blockPositionShip));
      ServerShip ship = AIServer.MANAGER.getShipAt(WorldBlockPos.of(level, blockPos)).orElse(null);
      if (ship == null) {
         return new Vector3d();
      } else {
         Vector3dc sv_wc = ship.getVelocity();
         Vector3dc sw_wc = ship.getOmega();
         Vector3dc r_sc = new Vector3d(blockPositionShip).sub(ship.getTransform().getPositionInShip());
         Vector3dc r_wc = ship.getShipToWorld().transformDirection(r_sc, new Vector3d());
         return new Vector3d(sv_wc).add(new Vector3d(sw_wc).cross(r_wc));
      }
   }

   static IAITarget ofEntity(final Entity entity) {
      return new IAITarget() {
         @Override
         public Vector3dc position() {
            return new Vector3d(entity.m_20185_(), entity.m_20186_(), entity.m_20189_());
         }

         @NotNull
         @Override
         public Vector3dc velocity() {
            return entity instanceof IEntityDuck duck
               ? ValkyrienSkies.toJOML(duck.controlCraft$velocityObserver())
               : ValkyrienSkies.toJOML(entity.m_20184_()).mul(0.05);
         }

         @Override
         public boolean isRemoved() {
            return entity.m_213877_();
         }
      };
   }
}
