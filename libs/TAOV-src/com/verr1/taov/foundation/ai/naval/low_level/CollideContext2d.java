package com.verr1.taov.foundation.ai.naval.low_level;

import com.verr1.taov.foundation.ai.context.IWorld;
import com.verr1.taov.util.Iterate;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class CollideContext2d {
   public boolean hasCollision = false;
   public Vector3dc bestDirection = new Vector3d();
   public Vector3dc worstDirection = new Vector3d();
   public double bestDistance = -Double.MAX_VALUE;
   public double worstDistance = Double.MAX_VALUE;

   public static double collideDistance(IWorld world, Vector3dc start, Vector3dc direction, double distance, int inflate, int depthTolerant) {
      return collideDistance(world, start, start.add(direction.mul(distance, new Vector3d()), new Vector3d()), inflate, depthTolerant);
   }

   public static boolean isNavigableSingle(int x, int z, int inflate, int depthTolerant, IWorld world) {
      if (inflate == 0) {
         return world.getDepth(x, z) > depthTolerant;
      } else if (!isNavigableSingle(x, z, 0, depthTolerant, world)) {
         return false;
      } else {
         for (int xs : Iterate.NP_ONE) {
            for (int zs : Iterate.NP_ONE) {
               if (!isNavigableSingle(x + xs * inflate, z + zs * inflate, 0, depthTolerant, world)) {
                  return false;
               }
            }
         }

         return true;
      }
   }

   public static double collideDistance(IWorld world, Vector3dc from, Vector3dc to, int inflate, int depthTolerant) {
      Vector3dc dir = to.sub(from, new Vector3d());
      double length = dir.length();
      if (length < 1.0E-6) {
         return 0.0;
      } else {
         Vector3dc dirNorm = dir.mul(1.0 / length, new Vector3d());
         int steps = (int)(length * 0.5);

         for (int i = 0; i <= steps; i++) {
            double t = (double)i / (double)steps;
            Vector3dc point = from.add(dirNorm.mul(t * length, new Vector3d()), new Vector3d());
            if (!isNavigableSingle((int)point.x(), (int)point.z(), inflate, depthTolerant, world)) {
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
