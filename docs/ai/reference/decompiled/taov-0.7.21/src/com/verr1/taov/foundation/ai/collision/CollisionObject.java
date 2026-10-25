package com.verr1.taov.foundation.ai.collision;

import com.verr1.taov.util.TaovMathUtils;
import java.util.List;
import java.util.Optional;
import net.minecraft.world.entity.Entity;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBi;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.mod.common.util.VectorConversionsMCKt;

public interface CollisionObject {
   CollisionObject EMPTY = new CollisionObject() {
      @Override
      public Vector3dc velocity() {
         return new Vector3d();
      }

      @Override
      public Vector3dc position() {
         return new Vector3d();
      }

      @Override
      public double radius() {
         return 0.0;
      }
   };

   Vector3dc velocity();

   Vector3dc position();

   double radius();

   static CollisionObject relative(final Vector3dc p, final Vector3dc v, final double r, final CollisionObject reference) {
      return new CollisionObject() {
         @Override
         public Vector3dc velocity() {
            return reference.velocity().sub(v, new Vector3d());
         }

         @Override
         public Vector3dc position() {
            return reference.position().sub(p, new Vector3d());
         }

         @Override
         public double radius() {
            return r + reference.radius();
         }
      };
   }

   static CollisionObject of(final Vector3dc p, final Vector3dc v, final double r) {
      return new CollisionObject() {
         @Override
         public Vector3dc velocity() {
            return v;
         }

         @Override
         public Vector3dc position() {
            return p;
         }

         @Override
         public double radius() {
            return r;
         }
      };
   }

   static List<CollisionObject> ofSplit(ServerShip ship) {
      return CollisionObjectSplitter.getSplits(ship).stream().map(cnr -> ofShipLocation(cnr.center(), ship, cnr.radius())).toList();
   }

   static CollisionObject ofShipLocation(Vector3dc sLocation, final ServerShip ship, final double radius) {
      Vector3dc center = ship.getTransform().getPositionInShip();
      final Vector3dc rs = sLocation.sub(center, new Vector3d());
      return new CollisionObject() {
         private Vector3d wr() {
            return ship.getTransform().getShipToWorld().transformDirection(rs, new Vector3d());
         }

         private Vector3d sp() {
            return new Vector3d(ship.getTransform().getPositionInWorld());
         }

         @Override
         public Vector3dc velocity() {
            Vector3dc sv = ship.getVelocity();
            Vector3dc sw = ship.getOmega();
            return new Vector3d(sw).cross(this.wr()).add(sv);
         }

         @Override
         public Vector3dc position() {
            return this.sp().add(this.wr(), new Vector3d());
         }

         @Override
         public double radius() {
            return radius;
         }
      };
   }

   static CollisionObject ofShip(final ServerShip ship) {
      AABBi aabb = Optional.ofNullable(ship.getShipAABB()).<AABBi>map(AABBi::new).orElse(new AABBi());
      aabb.correctBounds();
      int m0 = aabb.getMax(0) - aabb.getMin(0);
      int m1 = aabb.getMax(1) - aabb.getMin(1);
      int m2 = aabb.getMax(2) - aabb.getMin(2);
      final double max = Math.sqrt((double)(m0 * m0 + m1 * m1 + m2 * m2));
      return new CollisionObject() {
         @Override
         public Vector3dc velocity() {
            return ship.getVelocity();
         }

         @Override
         public Vector3dc position() {
            return ship.getTransform().getPositionInWorld();
         }

         @Override
         public double radius() {
            return max / 2.0;
         }
      };
   }

   static CollisionObject ofIntendedVelocity(final Vector3dc intended, final ServerShip ship) {
      AABBi aabb = Optional.ofNullable(ship.getShipAABB()).<AABBi>map(AABBi::new).orElse(new AABBi());
      aabb.correctBounds();
      int m0 = aabb.getMax(0) - aabb.getMin(0);
      int m1 = aabb.getMax(1) - aabb.getMin(1);
      int m2 = aabb.getMax(2) - aabb.getMin(2);
      final double max = Math.sqrt((double)(m0 * m0 + m1 * m1 + m2 * m2));
      return new CollisionObject() {
         @Override
         public Vector3dc velocity() {
            return intended;
         }

         @Override
         public Vector3dc position() {
            return ship.getTransform().getPositionInWorld();
         }

         @Override
         public double radius() {
            return max / 2.0;
         }
      };
   }

   static CollisionObject ofEntity(final Entity projectile) {
      return new CollisionObject() {
         @Override
         public Vector3dc velocity() {
            return VectorConversionsMCKt.toJOML(projectile.m_20184_().m_82490_(20.0));
         }

         @Override
         public Vector3dc position() {
            return VectorConversionsMCKt.toJOML(projectile.m_20182_());
         }

         @Override
         public double radius() {
            return Math.max(projectile.m_20184_().m_82553_(), Math.pow(TaovMathUtils.volume(projectile.m_20191_()), 0.33));
         }
      };
   }

   static CollisionObject ofFixed(final Vector3dc position, final double radius) {
      return new CollisionObject() {
         @Override
         public Vector3dc velocity() {
            return new Vector3d();
         }

         @Override
         public Vector3dc position() {
            return position;
         }

         @Override
         public double radius() {
            return radius;
         }
      };
   }
}
