package com.verr1.taov.foundation.ai.air.pivots;

import com.verr1.taov.foundation.ai.context.IWorld;
import com.verr1.taov.util.Iterate;
import net.minecraft.core.BlockPos;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class CollideContext3d {
   public boolean hasCollision = false;
   public Vector3dc bestDirection = new Vector3d();
   public Vector3dc worstDirection = new Vector3d();
   public double bestDistance = -Double.MAX_VALUE;
   public double worstDistance = Double.MAX_VALUE;

   public static double collideDistance(IWorld world, Vector3dc start, Vector3dc direction, double distance, int inflate) {
      return collideDistance(world, start, start.add(direction.mul(distance, new Vector3d()), new Vector3d()), inflate);
   }

   public static boolean isAirSingle(int x, int y, int z, int inflate, IWorld world) {
      if (inflate == 0) {
         return world.getBlockState(new BlockPos(x, y, z)).m_60795_();
      } else if (!isAirSingle(x, y, z, 0, world)) {
         return false;
      } else {
         for (int xs : Iterate.NP_ONE) {
            for (int zs : Iterate.NP_ONE) {
               for (int ys : Iterate.NP_ONE) {
                  if (!isAirSingle(x + xs * inflate, y + ys * inflate, z + zs * inflate, 0, world)) {
                     return false;
                  }
               }
            }
         }

         return true;
      }
   }

   public static double collideDistance(IWorld world, Vector3dc from, Vector3dc to, int inflate) {
      Vector3dc dir = to.sub(from, new Vector3d());
      double length = dir.length();
      if (length < 1.0E-6) {
         return 0.0;
      } else {
         Vector3dc dirNorm = dir.mul(1.0 / length, new Vector3d());
         int steps = (int)(length / 2.0);

         for (int i = 0; i <= steps; i++) {
            double t = (double)i / (double)steps;
            Vector3dc point = from.add(dirNorm.mul(t * length, new Vector3d()), new Vector3d());
            if (!isAirSingle((int)point.x(), (int)point.y(), (int)point.z(), inflate, world)) {
               return t * length;
            }
         }

         return length;
      }
   }

   public void receive(Vector3dc direction, double collideDistance) {
      if (collideDistance < this.worstDistance) {
         this.worstDistance = collideDistance;
         this.worstDirection = direction;
      }

      if (collideDistance > this.bestDistance) {
         this.bestDistance = collideDistance;
         this.bestDirection = direction;
      }
   }
}
