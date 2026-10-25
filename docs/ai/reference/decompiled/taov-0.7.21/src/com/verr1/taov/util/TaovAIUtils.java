package com.verr1.taov.util;

import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.foundation.ai.context.IWorld;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.pathing.path.IPath;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3i;
import org.joml.primitives.AABBd;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class TaovAIUtils {
   public static Vector3i clampToBlock(Vector3dc vec) {
      return new Vector3i((int)Math.floor(vec.x()), (int)Math.floor(vec.y()), (int)Math.floor(vec.z()));
   }

   public static boolean blockIsOnAI(BlockPos position, Level world) {
      return !VSGameUtilsKt.isBlockInShipyard(world, position)
         ? false
         : AIServer.MANAGER.getShipAt(WorldBlockPos.of(world, position)).map(s -> AIServer.MANAGER.isAI(s.getId())).orElse(false);
   }

   public static double[] sampleWithin(double min, double max, int n) {
      double[] res = new double[n];
      double leftStart = -max;
      double leftEnd = -min;
      double rightStart = min;
      double leftLen = leftEnd - leftStart;
      double rightLen = max - min;
      double totalLen = leftLen + rightLen;
      if (n <= 1) {
         res[0] = 0.0;
         return res;
      } else {
         double step = totalLen / (double)(n - 1);

         for (int i = 0; i < n; i++) {
            double pos = (double)i * step;
            if (pos < leftLen) {
               res[i] = leftStart + pos;
            } else {
               res[i] = rightStart + (pos - leftLen);
            }
         }

         return res;
      }
   }

   public static double[] sampleWithinPositive(double min, double max, int n) {
      double[] res = new double[n];
      if (n <= 0) {
         return res;
      } else if (n == 1) {
         res[0] = (min + max) / 2.0;
         return res;
      } else {
         double step = (max - min) / (double)(n - 1);

         for (int i = 0; i < n; i++) {
            res[i] = min + (double)i * step;
         }

         return res;
      }
   }

   public static Vector3dc lookAhead(IPath path, Vector3dc position, Vector3dc velocity, double minLookAhead, double maxLookAhead) {
      double speed = velocity.length();
      double lookAheadDist = MathUtils.clamp(speed * 3.0, minLookAhead, maxLookAhead);
      return path.point(path.closestDistanceFromStart(position) + lookAheadDist);
   }

   public static double velocityScore(double val, double penalty) {
      return val > 0.0 ? val : penalty * val;
   }

   public static int depth(Vector3i position, IWorld world, int inflate) {
      int d0 = world.getDepth(position.x, position.z);
      int d1 = world.getDepth(position.x + inflate, position.z + inflate);
      int d2 = world.getDepth(position.x - inflate, position.z + inflate);
      int d3 = world.getDepth(position.x - inflate, position.z - inflate);
      int d4 = world.getDepth(position.x + inflate, position.z - inflate);
      return Math.min(d0, Math.min(d1, Math.min(d2, Math.min(d3, d4))));
   }

   public static float[] sample(double min, double max, int n) {
      float[] arr = new float[n];
      double step = (max - min) / (double)(n - 1);

      for (int i = 0; i < n; i++) {
         arr[i] = (float)(min + step * (double)i);
      }

      return arr;
   }

   public static AABBd moveTo(AABBd original, Vector3dc absTranslation) {
      Vector3dc center = original.center(new Vector3d());
      AABBd sub = original.translate(center.mul(-1.0, new Vector3d()));
      return sub.translate(absTranslation);
   }

   public static void traverseBlocks(long id, Consumer<BlockPos> operation) {
      Ship ship = (Ship)AIServer.MANAGER.getShipOf(id).orElse(null);
      if (ship != null) {
         AABBic aabbic = ship.getShipAABB();
         if (aabbic != null) {
            for (int x = aabbic.minX(); x <= aabbic.maxX(); x++) {
               for (int y = aabbic.minY(); y <= aabbic.maxY(); y++) {
                  for (int z = aabbic.minZ(); z <= aabbic.maxZ(); z++) {
                     BlockPos pos = new BlockPos(x, y, z);
                     operation.accept(pos);
                  }
               }
            }
         }
      }
   }
}
