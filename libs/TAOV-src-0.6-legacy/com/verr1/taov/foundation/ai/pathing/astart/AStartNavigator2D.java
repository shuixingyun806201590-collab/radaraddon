package com.verr1.taov.foundation.ai.pathing.astart;

import com.verr1.taov.foundation.ai.context.IWorld;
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
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.Set;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class AStartNavigator2D {
   final IWorld world;
   int gs = 4;
   int maxDepthSearch = 64;
   int inflate = 2;

   public AStartNavigator2D(IWorld world) {
      this.world = world;
   }

   public AStartNavigator2D(IWorld world, int gs, int maxDepthSearch, int inflate) {
      this.world = world;
      this.gs = gs;
      this.maxDepthSearch = maxDepthSearch;
      this.inflate = inflate;
   }

   private int getWaterDepth(int x, int z) {
      return this.world.getDepth(x, z);
   }

   public List<AStartNavigator2D.GridNode> findPath(double startX, double startZ, double goalX, double goalZ) {
      return this.findPath((int)startX, (int)startZ, (int)goalX, (int)goalZ);
   }

   public List<AStartNavigator2D.GridNode> findPath(int startX, int startZ, int goalX, int goalZ) {
      AStartNavigator2D.GridNode start = new AStartNavigator2D.GridNode(startX / this.gs, startZ / this.gs);
      AStartNavigator2D.GridNode goal = new AStartNavigator2D.GridNode(goalX / this.gs, goalZ / this.gs);
      if (this.isNavigableSingle(start, this.inflate) && this.isNavigableSingle(goal, this.inflate)) {
         PriorityQueue<AStartNavigator2D.AStarEntry> openSet = new PriorityQueue<>();
         Set<AStartNavigator2D.GridNode> closed = new HashSet<>();
         Map<AStartNavigator2D.GridNode, AStartNavigator2D.GridNode> cameFrom = new HashMap<>();
         Map<AStartNavigator2D.GridNode, Double> gScore = new HashMap<>();
         Map<AStartNavigator2D.GridNode, Double> fScore = new HashMap<>();
         gScore.put(start, 0.0);
         double h = this.heuristic(start, goal);
         fScore.put(start, h);
         openSet.add(new AStartNavigator2D.AStarEntry(start, h));

         while (!openSet.isEmpty()) {
            AStartNavigator2D.AStarEntry entry = openSet.poll();
            AStartNavigator2D.GridNode current = entry.node;
            if (!closed.contains(current)) {
               closed.add(current);
               if (current.equals(goal)) {
                  return this.reconstructPath(cameFrom, current);
               }

               for (AStartNavigator2D.GridNode neighbor : this.getNeighbors(current, 1)) {
                  if (this.isNavigableSingle(neighbor, this.inflate)) {
                     double tentG = gScore.getOrDefault(current, Double.POSITIVE_INFINITY) + this.cost(current, neighbor);
                     if (tentG < gScore.getOrDefault(neighbor, Double.POSITIVE_INFINITY)) {
                        cameFrom.put(neighbor, current);
                        gScore.put(neighbor, tentG);
                        double newF = tentG + this.heuristic(neighbor, goal);
                        fScore.put(neighbor, newF);
                        openSet.add(new AStartNavigator2D.AStarEntry(neighbor, newF));
                     }
                  }
               }
            }
         }

         return null;
      } else {
         return null;
      }
   }

   @Nullable
   public static IPath toPath(@Nullable List<AStartNavigator2D.GridNode> nodes, int gs, int yLevel) {
      if (nodes != null && !nodes.isEmpty()) {
         List<Vector3dc> points = new ArrayList<>();

         for (AStartNavigator2D.GridNode node : nodes) {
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

   private boolean isNavigableSingle(AStartNavigator2D.GridNode node, int inflate) {
      int x = this.toWorld(node.gx);
      int z = this.toWorld(node.gz);
      return this.isNavigableSingle(x, z, inflate);
   }

   private boolean isNavigableSingle(int x, int z, int inflate) {
      if (inflate == 1) {
         return this.getWaterDepth(x, z) > -1;
      } else if (!this.isNavigableSingle(x, z, 1)) {
         return false;
      } else {
         for (int xs : Iterate.NP_ONE) {
            for (int zs : Iterate.NP_ONE) {
               if (!this.isNavigableSingle(x + xs, z + zs, 1)) {
                  return false;
               }
            }
         }

         return true;
      }
   }

   private boolean isNavigableNeighbor(AStartNavigator2D.GridNode node, int span) {
      for (AStartNavigator2D.GridNode neighbor : this.getNeighbors(node, span)) {
         if (!this.isNavigableSingle(neighbor, 1)) {
            return false;
         }
      }

      return true;
   }

   private int toWorld(int grid) {
      return grid * this.gs + this.gs / 2;
   }

   private double cost(AStartNavigator2D.GridNode from, AStartNavigator2D.GridNode to) {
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

   private double heuristic(AStartNavigator2D.GridNode a, AStartNavigator2D.GridNode b) {
      double dx = (double)(Math.abs(a.gx - b.gx) * this.gs);
      double dz = (double)(Math.abs(a.gz - b.gz) * this.gs);
      double minFactor = 0.1;
      return minFactor * Math.sqrt(dx * dx + dz * dz);
   }

   private List<AStartNavigator2D.GridNode> getNeighbors(AStartNavigator2D.GridNode current, int span) {
      List<AStartNavigator2D.GridNode> neighbors = new ArrayList<>();

      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            if (dx != 0 || dz != 0) {
               neighbors.add(new AStartNavigator2D.GridNode(current.gx + dx * span, current.gz + dz * span));
            }
         }
      }

      return neighbors;
   }

   private List<AStartNavigator2D.GridNode> reconstructPath(
      Map<AStartNavigator2D.GridNode, AStartNavigator2D.GridNode> cameFrom, AStartNavigator2D.GridNode current
   ) {
      List<AStartNavigator2D.GridNode> path = new ArrayList<>();

      while (current != null) {
         path.add(current);
         current = cameFrom.get(current);
      }

      Collections.reverse(path);
      return path;
   }

   private static class AStarEntry implements Comparable<AStartNavigator2D.AStarEntry> {
      AStartNavigator2D.GridNode node;
      double f;

      public AStarEntry(AStartNavigator2D.GridNode node, double f) {
         this.node = node;
         this.f = f;
      }

      public int compareTo(AStartNavigator2D.AStarEntry o) {
         return Double.compare(this.f, o.f);
      }
   }

   public static class GridNode {
      public int gx;
      public int gz;

      public GridNode(int gx, int gz) {
         this.gx = gx;
         this.gz = gz;
      }

      @Override
      public boolean equals(Object o) {
         if (this == o) {
            return true;
         } else if (o != null && this.getClass() == o.getClass()) {
            AStartNavigator2D.GridNode node = (AStartNavigator2D.GridNode)o;
            return this.gx == node.gx && this.gz == node.gz;
         } else {
            return false;
         }
      }

      @Override
      public int hashCode() {
         return Objects.hash(this.gx, this.gz);
      }
   }
}
