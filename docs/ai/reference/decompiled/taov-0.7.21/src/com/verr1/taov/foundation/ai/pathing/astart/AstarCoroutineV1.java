package com.verr1.taov.foundation.ai.pathing.astart;

import com.verr1.taov.foundation.ai.context.IWorld;
import com.verr1.taov.foundation.ai.pathing.data.AstarResultV1;
import com.verr1.taov.foundation.ai.pathing.data.GridNode;
import com.verr1.taov.unstable.pathing.path.CombinedPath;
import com.verr1.taov.unstable.pathing.path.IPath;
import com.verr1.taov.unstable.pathing.path.LinePath;
import com.verr1.taov.util.Iterate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class AstarCoroutineV1 {
   final IWorld world;
   int gs;
   int inflate;
   int depthTolerant;

   public static AstarCoroutineV1 create(IWorld world, int gs, int inflate, int depthTolerant) {
      return new AstarCoroutineV1(world, gs, inflate, depthTolerant);
   }

   AstarCoroutineV1(IWorld world, int gs, int inflate, int depthTolerant) {
      this.world = world;
      this.gs = gs;
      this.inflate = inflate;
      this.depthTolerant = depthTolerant;
   }

   private int getWaterDepth(int x, int z) {
      return this.world.getDepth(x, z);
   }

   @NotNull
   public IAstarCoroutine startSearch(double startX, double startZ, double goalX, double goalZ) {
      return this.startSearch((int)startX, (int)startZ, (int)goalX, (int)goalZ);
   }

   @NotNull
   public IAstarCoroutine startSearch(int startX, int startZ, int goalX, int goalZ) {
      GridNode start = new GridNode(startX / this.gs, startZ / this.gs);
      GridNode goal = new GridNode(goalX / this.gs, goalZ / this.gs);
      return (IAstarCoroutine)(this.isNavigableSingle(start, this.inflate) && this.isNavigableSingle(goal, this.inflate)
         ? Optional.ofNullable(this.tryStraight(start, goal)).orElseGet(() -> new AstarCoroutineV1.CommonCoroutine(start, goal))
         : new AstarCoroutineV1.EmptyCoroutine());
   }

   @Nullable
   private AstarCoroutineV1.StraightCoroutine tryStraight(GridNode start, GridNode end) {
      List<GridNode> path = new ArrayList<>();
      int dx = end.gx - start.gx;
      int dz = end.gz - start.gz;
      int steps = Math.max(Math.abs(dx), Math.abs(dz));
      if (steps == 0) {
         path.add(start);
         return new AstarCoroutineV1.StraightCoroutine(path);
      } else {
         double stepX = (double)dx / (double)steps;
         double stepZ = (double)dz / (double)steps;

         for (int i = 0; i <= steps; i++) {
            int gx = (int)Math.round((double)start.gx + (double)i * stepX);
            int gz = (int)Math.round((double)start.gz + (double)i * stepZ);
            GridNode node = new GridNode(gx, gz);
            if (!this.isNavigableSingle(node, this.inflate)) {
               return null;
            }

            if (path.isEmpty() || !node.equals(path.get(path.size() - 1))) {
               path.add(node);
            }
         }

         return new AstarCoroutineV1.StraightCoroutine(path);
      }
   }

   @Nullable
   public static IPath toPath(@Nullable List<GridNode> nodes, int gs, int yLevel) {
      if (nodes != null && !nodes.isEmpty()) {
         List<Vector3dc> points = new ArrayList<>();

         for (GridNode node : nodes) {
            int x = node.gx * gs + gs / 2;
            int z = node.gz * gs + gs / 2;
            points.add(new Vector3d((double)x, (double)yLevel, (double)z));
         }

         return concat(points);
      } else {
         return null;
      }
   }

   @Nullable
   public static IPath concat(List<Vector3dc> wayPoints) {
      int size = wayPoints.size();
      if (size < 2) {
         return null;
      } else if (size == 2) {
         return new LinePath(wayPoints.get(0), wayPoints.get(1));
      } else {
         IPath[] paths = new IPath[size - 1];

         for (int i = 0; i < size - 1; i++) {
            paths[i] = new LinePath(wayPoints.get(i), wayPoints.get(i + 1));
         }

         return new CombinedPath(List.of(paths));
      }
   }

   private boolean isNavigableSingle(GridNode node, int inflate) {
      int x = this.toWorld(node.gx);
      int z = this.toWorld(node.gz);
      return this.isNavigableSingle(x, z, inflate);
   }

   private boolean isNavigableSingle(int x, int z, int inflate) {
      if (inflate == 0) {
         return this.getWaterDepth(x, z) > this.depthTolerant;
      } else if (!this.isNavigableSingle(x, z, 0)) {
         return false;
      } else {
         for (int xs : Iterate.NP_ONE) {
            for (int zs : Iterate.NP_ONE) {
               if (!this.isNavigableSingle(x + xs * inflate, z + zs * inflate, 0)) {
                  return false;
               }
            }
         }

         return true;
      }
   }

   private int toWorld(int grid) {
      return grid * this.gs + this.gs / 2;
   }

   private double cost(GridNode from, GridNode to) {
      int dx = Math.abs(from.gx - to.gx);
      int dz = Math.abs(to.gz - from.gz);
      if (dx <= 1 && dz <= 1) {
         double baseDist = dx != 0 && dz != 0 ? (double)this.gs * Math.sqrt((double)this.gs / 2.0) : (double)this.gs;
         int x = this.toWorld(to.gx);
         int z = this.toWorld(to.gz);
         int depth = this.getWaterDepth(x, z);
         if (depth <= -1) {
            return Double.POSITIVE_INFINITY;
         } else {
            double factor = 10.0 / ((double)depth + 1.0);
            return baseDist * factor;
         }
      } else {
         return Double.POSITIVE_INFINITY;
      }
   }

   private static double heuristic(GridNode a, GridNode b, int gs) {
      double dx = (double)(Math.abs(a.gx - b.gx) * gs);
      double dz = (double)(Math.abs(a.gz - b.gz) * gs);
      double minFactor = 0.1;
      return minFactor * Math.sqrt(dx * dx + dz * dz);
   }

   private static List<GridNode> getNeighbors(GridNode current, int span) {
      List<GridNode> neighbors = new ArrayList<>();

      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            if (dx != 0 || dz != 0) {
               neighbors.add(new GridNode(current.gx + dx * span, current.gz + dz * span));
            }
         }
      }

      return neighbors;
   }

   private static List<GridNode> reconstructPath(Map<GridNode, GridNode> cameFrom, GridNode current) {
      List<GridNode> path = new ArrayList<>();

      while (current != null) {
         path.add(current);
         current = cameFrom.get(current);
      }

      Collections.reverse(path);
      return path;
   }

   private static class AStarEntry implements Comparable<AstarCoroutineV1.AStarEntry> {
      GridNode node;
      double f;

      public AStarEntry(GridNode node, double f) {
         this.node = node;
         this.f = f;
      }

      public int compareTo(AstarCoroutineV1.AStarEntry o) {
         return Double.compare(this.f, o.f);
      }
   }

   public class CommonCoroutine implements IAstarCoroutine {
      private final GridNode start;
      private final GridNode goal;
      private final PriorityQueue<AstarCoroutineV1.AStarEntry> openSet = new PriorityQueue<>();
      private final Set<GridNode> closed = new HashSet<>();
      private final Map<GridNode, GridNode> cameFrom = new HashMap<>();
      private final Map<GridNode, Double> gScore = new HashMap<>();
      private final Map<GridNode, Double> fScore = new HashMap<>();
      private int count = 0;

      private CommonCoroutine(GridNode start, GridNode goal) {
         this.start = start;
         this.goal = goal;
         this.gScore.put(start, 0.0);
         double h = AstarCoroutineV1.heuristic(start, goal, AstarCoroutineV1.this.gs);
         this.fScore.put(start, h);
         this.openSet.add(new AstarCoroutineV1.AStarEntry(start, h));
      }

      @Override
      public int count() {
         return this.count;
      }

      @Override
      public AstarResultV1 resume(int maxSteps) {
         this.count++;
         int steps = 0;

         while (!this.openSet.isEmpty() && steps < maxSteps) {
            AstarCoroutineV1.AStarEntry entry = this.openSet.poll();
            GridNode current = entry.node;
            if (!this.closed.contains(current)) {
               this.closed.add(current);
               if (current.equals(this.goal)) {
                  return new AstarResultV1(Status.COMPLETED, true, AstarCoroutineV1.reconstructPath(this.cameFrom, current));
               }

               for (GridNode neighbor : AstarCoroutineV1.getNeighbors(current, 1)) {
                  if (AstarCoroutineV1.this.isNavigableSingle(neighbor, AstarCoroutineV1.this.inflate)) {
                     double tentG = this.gScore.getOrDefault(current, Double.POSITIVE_INFINITY) + AstarCoroutineV1.this.cost(current, neighbor);
                     if (tentG < this.gScore.getOrDefault(neighbor, Double.POSITIVE_INFINITY)) {
                        this.cameFrom.put(neighbor, current);
                        this.gScore.put(neighbor, tentG);
                        double newF = tentG + AstarCoroutineV1.heuristic(neighbor, this.goal, AstarCoroutineV1.this.gs);
                        this.fScore.put(neighbor, newF);
                        this.openSet.add(new AstarCoroutineV1.AStarEntry(neighbor, newF));
                     }
                  }
               }

               steps++;
            }
         }

         return this.openSet.isEmpty() ? new AstarResultV1(Status.COMPLETED, false, null) : new AstarResultV1(Status.IN_PROGRESS, false, null);
      }
   }

   public static class EmptyCoroutine implements IAstarCoroutine {
      @Override
      public AstarResultV1 resume(int steps) {
         return new AstarResultV1(Status.COMPLETED, false, null);
      }

      @Override
      public int count() {
         return 0;
      }
   }

   public static class StraightCoroutine implements IAstarCoroutine {
      List<GridNode> straightPath;

      public StraightCoroutine(List<GridNode> straightPath) {
         this.straightPath = straightPath;
      }

      @Override
      public AstarResultV1 resume(int steps) {
         return new AstarResultV1(Status.COMPLETED, true, this.straightPath);
      }

      @Override
      public int count() {
         return 0;
      }
   }
}
