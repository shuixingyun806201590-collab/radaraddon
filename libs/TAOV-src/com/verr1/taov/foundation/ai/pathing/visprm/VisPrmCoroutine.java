package com.verr1.taov.foundation.ai.pathing.visprm;

import com.google.common.graph.Graph;
import com.verr1.taov.TaovMod;
import com.verr1.taov.TaovServer;
import com.verr1.taov.annotations.Asynchronized;
import com.verr1.taov.foundation.ai.context.IWorld;
import com.verr1.taov.foundation.ai.pathing.ICoroutine;
import com.verr1.taov.foundation.ai.pathing.astart.AstarCoroutine;
import com.verr1.taov.foundation.ai.pathing.astart.Status;
import com.verr1.taov.foundation.ai.pathing.data.AstarResult;
import com.verr1.taov.foundation.ai.pathing.data.ClearanceGrid;
import com.verr1.taov.foundation.ai.pathing.data.Waypoint;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class VisPrmCoroutine {
   @Asynchronized
   public static ClearanceGrid sampleGrid(int centerChunkX, int centerChunkZ, int chunkRadius, IWorld world) {
      int startX = (centerChunkX - chunkRadius) * 16;
      int startZ = (centerChunkZ - chunkRadius) * 16;
      int endX = (centerChunkX + chunkRadius) * 16;
      int endZ = (centerChunkZ + chunkRadius) * 16;
      int cols = endZ - startZ + 1;
      int rows = endX - startX + 1;
      ClearanceGrid grid = new ClearanceGrid(startX, startZ, rows, cols);

      for (int x = startX; x <= endX; x++) {
         for (int z = startZ; z <= endZ; z++) {
            int clearanceValue = TaovServer.CLEARANCE_WORKER.getAsync(x, z, world).value();
            grid.setWorldClearance(x, z, clearanceValue);
         }
      }

      return grid;
   }

   @Asynchronized
   public static VisPrm computeNavigationGraph(int centerChunkX, int centerChunkZ, int chunkRadius, IWorld world) {
      ClearanceGrid grid = sampleGrid(centerChunkX, centerChunkZ, chunkRadius, world);
      VisPrm algorithm = new VisPrm();
      algorithm.run(grid);
      return algorithm;
   }

   @Asynchronized
   public static List<Waypoint> navigate(Waypoint start, Waypoint goal, IWorld world) {
      double distance = Math.hypot(goal.x() - start.x(), goal.z() - start.z());
      double centerX = (start.x() + goal.x()) / 2.0;
      double centerZ = (start.z() + goal.z()) / 2.0;
      int centerChunkX = (int)Math.floor(centerX / 16.0);
      int centerChunkZ = (int)Math.floor(centerZ / 16.0);
      int chunkRadius = (int)Math.ceil(distance / 16.0) + 1;
      VisPrm navGraph = computeNavigationGraph(centerChunkX, centerChunkZ, chunkRadius, world);
      Graph<Waypoint> graph = navGraph.constructGraph();
      Waypoint offsetStart = start.offset((double)(-navGraph.worldX()), (double)(-navGraph.worldZ()));
      Waypoint offsetGoal = goal.offset((double)(-navGraph.worldX()), (double)(-navGraph.worldZ()));
      Waypoint mappedStart = navGraph.closestDirect(graph, offsetStart);
      Waypoint mappedGoal = navGraph.closestDirect(graph, offsetGoal);
      ICoroutine<AstarResult<Waypoint>> coroutine = AstarCoroutine.<Waypoint>create(graph).startSearch(mappedStart, mappedGoal);

      while (coroutine.count() <= 12800) {
         AstarResult<Waypoint> res = coroutine.resume(128);
         if (res.status() == Status.COMPLETED) {
            return res.found()
               ? withHeadAndGoalThenOffset(offsetStart, Objects.requireNonNull(res.path()), offsetGoal, (double)navGraph.worldX(), (double)navGraph.worldZ())
               : null;
         }
      }

      TaovMod.LOGGER.warn("A* coroutine exceeded maximum allowed steps, aborting pathfinding");
      return List.of();
   }

   public static List<Waypoint> withHeadAndGoalThenOffset(Waypoint head, List<Waypoint> path, Waypoint goal, double offX, double offZ) {
      List<Waypoint> fullPath = new ArrayList<>();
      fullPath.add(head.offset(offX, offZ));
      fullPath.addAll(path.stream().map(p -> p.offset(offX, offZ)).toList());
      fullPath.add(goal.offset(offX, offZ));
      return fullPath;
   }
}
