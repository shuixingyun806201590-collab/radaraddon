package com.verr1.taov.experimental_ai.navigation.planner.terrain;

import com.verr1.taov.experimental_ai.navigation.planner.model.AirPlannerConstraints;
import com.verr1.taov.experimental_ai.navigation.planner.model.AirPlannerRequest;
import com.verr1.taov.foundation.ai.context.IWorld;
import java.util.Arrays;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.shao.shaolib.ShaoLib;

public final class AirTerrainWindowBuilder {
   private static final double SQRT_2 = Math.sqrt(2.0);

   private AirTerrainWindowBuilder() {
   }

   public static AirTerrainWindow buildCached(ServerLevel level, AirPlannerRequest request) {
      IWorld world = IWorld.ofCached(level, ShaoLib.WORKER);
      return build(world, level.m_46472_(), level.m_141937_(), request);
   }

   public static AirTerrainWindow build(IWorld world, ResourceKey<Level> dimension, int minBuildHeight, AirPlannerRequest request) {
      AirPlannerConstraints constraints = request.constraints();
      int cellSize = constraints.cellSize();
      double centerX = 0.5 * (request.startX() + request.goalX());
      double centerZ = 0.5 * (request.startZ() + request.goalZ());
      double maxSpan = Math.max(Math.abs(request.goalX() - request.startX()), Math.abs(request.goalZ() - request.startZ()));
      int halfCells = (int)Math.ceil(maxSpan / (2.0 * (double)cellSize)) + constraints.extraPaddingCells();
      int cols = halfCells * 2 + 1;
      int rows = cols;
      int originX = (int)Math.round(centerX) - halfCells * cellSize;
      int originZ = (int)Math.round(centerZ) - halfCells * cellSize;
      double baseLevelY = Math.max(computeBaseLevelY(request), (double)minBuildHeight);
      int[] surfaceY = new int[cols * cols];
      boolean[] flyable = new boolean[constraints.levelCount() * cols * cols];
      double[] clearance = new double[flyable.length];

      for (int cellZ = 0; cellZ < rows; cellZ++) {
         for (int cellX = 0; cellX < cols; cellX++) {
            double sampleX = (double)originX + (double)cellX * (double)cellSize;
            double sampleZ = (double)originZ + (double)cellZ * (double)cellSize;
            surfaceY[cellZ * cols + cellX] = sampleSurfaceConservative(world, sampleX, sampleZ, cellSize, constraints.surfaceSamplesPerCell());
         }
      }

      for (int levelId = 0; levelId < constraints.levelCount(); levelId++) {
         double levelY = baseLevelY + (double)levelId * constraints.levelStep();
         boolean[] blocked = new boolean[cols * rows];

         for (int cellZ = 0; cellZ < rows; cellZ++) {
            for (int cellX = 0; cellX < cols; cellX++) {
               int idx = cellZ * cols + cellX;
               blocked[idx] = levelY - (double)surfaceY[idx] < constraints.minAgl();
               flyable[levelId * cols * rows + idx] = !blocked[idx];
            }
         }

         double[] levelClearance = computeChamferClearance(blocked, cols, rows, cellSize);
         System.arraycopy(levelClearance, 0, clearance, levelId * cols * rows, levelClearance.length);
      }

      return new AirTerrainWindow(
         dimension,
         originX,
         originZ,
         cols,
         rows,
         cellSize,
         baseLevelY,
         constraints.levelStep(),
         constraints.levelCount(),
         constraints.minAgl(),
         constraints.safeClearance(),
         surfaceY,
         flyable,
         clearance
      );
   }

   private static double computeBaseLevelY(AirPlannerRequest request) {
      AirPlannerConstraints constraints = request.constraints();
      double preferred = request.preferredAltitude();
      double minY = Math.min(Math.min(request.startY(), request.goalY()), preferred);
      double maxY = Math.max(Math.max(request.startY(), request.goalY()), preferred);
      double span = (double)(constraints.levelCount() - 1) * constraints.levelStep();
      double halfSpan = 0.5 * span;
      double center;
      if (maxY - minY > span) {
         center = 0.5 * (minY + maxY);
      } else {
         double lower = maxY - halfSpan;
         double upper = minY + halfSpan;
         center = clamp(preferred, lower, upper);
      }

      return center - halfSpan;
   }

   private static int sampleSurfaceConservative(IWorld world, double centerX, double centerZ, int cellSize, int samplesPerCell) {
      if (samplesPerCell <= 1) {
         return world.getHeight(Types.WORLD_SURFACE, (int)Math.round(centerX), (int)Math.round(centerZ));
      } else {
         int max = Integer.MIN_VALUE;
         double half = 0.5 * (double)cellSize;
         double step = (double)cellSize / (double)(samplesPerCell - 1);

         for (int ix = 0; ix < samplesPerCell; ix++) {
            for (int iz = 0; iz < samplesPerCell; iz++) {
               double ox = -half + (double)ix * step;
               double oz = -half + (double)iz * step;
               int sampleX = (int)Math.round(centerX + ox);
               int sampleZ = (int)Math.round(centerZ + oz);
               max = Math.max(max, world.getHeight(Types.WORLD_SURFACE, sampleX, sampleZ));
            }
         }

         return max;
      }
   }

   private static double[] computeChamferClearance(boolean[] blocked, int cols, int rows, int cellSize) {
      double[] dist = new double[blocked.length];
      Arrays.fill(dist, Double.POSITIVE_INFINITY);

      for (int idx = 0; idx < blocked.length; idx++) {
         if (blocked[idx]) {
            dist[idx] = 0.0;
         }
      }

      for (int z = 0; z < rows; z++) {
         for (int x = 0; x < cols; x++) {
            int idxx = z * cols + x;
            dist[idxx] = Math.min(dist[idxx], neighbor(dist, x - 1, z, cols, 1.0));
            dist[idxx] = Math.min(dist[idxx], neighbor(dist, x, z - 1, cols, 1.0));
            dist[idxx] = Math.min(dist[idxx], neighbor(dist, x - 1, z - 1, cols, SQRT_2));
            dist[idxx] = Math.min(dist[idxx], neighbor(dist, x + 1, z - 1, cols, SQRT_2));
         }
      }

      for (int z = rows - 1; z >= 0; z--) {
         for (int x = cols - 1; x >= 0; x--) {
            int idxx = z * cols + x;
            dist[idxx] = Math.min(dist[idxx], neighbor(dist, x + 1, z, cols, 1.0));
            dist[idxx] = Math.min(dist[idxx], neighbor(dist, x, z + 1, cols, 1.0));
            dist[idxx] = Math.min(dist[idxx], neighbor(dist, x + 1, z + 1, cols, SQRT_2));
            dist[idxx] = Math.min(dist[idxx], neighbor(dist, x - 1, z + 1, cols, SQRT_2));
         }
      }

      for (int idxx = 0; idxx < dist.length; idxx++) {
         if (Double.isFinite(dist[idxx])) {
            dist[idxx] *= (double)cellSize;
         }
      }

      return dist;
   }

   private static double neighbor(double[] dist, int x, int z, int cols, double cost) {
      if (x >= 0 && z >= 0) {
         int rows = dist.length / cols;
         if (x < cols && z < rows) {
            double value = dist[z * cols + x];
            return Double.isFinite(value) ? value + cost : Double.POSITIVE_INFINITY;
         } else {
            return Double.POSITIVE_INFINITY;
         }
      } else {
         return Double.POSITIVE_INFINITY;
      }
   }

   private static double clamp(double value, double min, double max) {
      return Math.max(min, Math.min(max, value));
   }
}
