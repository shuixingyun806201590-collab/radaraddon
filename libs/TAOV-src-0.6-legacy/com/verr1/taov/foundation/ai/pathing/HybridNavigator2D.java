package com.verr1.taov.foundation.ai.pathing;

import com.verr1.taov.foundation.ai.context.IWorld;
import com.verr1.taov.unstable.pathing.path.CombinedPath;
import com.verr1.taov.unstable.pathing.path.IPath;
import com.verr1.taov.unstable.pathing.path.LinePath;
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

public class HybridNavigator2D {
   final IWorld world;
   int gs = 4;
   int maxDepthSearch = 64;
   float minTurnRadius = 5.0F;
   float shipWidth = 3.0F;
   int numHeadings = 16;
   double[] headings;

   public HybridNavigator2D(IWorld world) {
      this.world = world;
      this.headings = new double[this.numHeadings];

      for (int i = 0; i < this.numHeadings; i++) {
         this.headings[i] = (double)(i * 2) * Math.PI / (double)this.numHeadings;
      }
   }

   private int getWaterDepth(int x, int z) {
      return this.world.getDepth(x, z);
   }

   private double toWorldX(int gx) {
      return (double)(gx * this.gs) + (double)this.gs / 2.0;
   }

   private double toWorldZ(int gz) {
      return (double)(gz * this.gs) + (double)this.gs / 2.0;
   }

   private int quantizeHeading(double theta) {
      theta = (theta + (Math.PI * 2)) % (Math.PI * 2);
      return (int)Math.round(theta * (double)this.numHeadings / (Math.PI * 2)) % this.numHeadings;
   }

   public List<HybridNavigator2D.HybridNode> findPath(double startX, double startZ, double startTheta, double goalX, double goalZ, double goalTheta) {
      int startGx = (int)(startX / (double)this.gs);
      int startGz = (int)(startZ / (double)this.gs);
      int goalGx = (int)(goalX / (double)this.gs);
      int goalGz = (int)(goalZ / (double)this.gs);
      int startHeading = this.quantizeHeading(startTheta);
      int goalHeading = this.quantizeHeading(goalTheta);
      HybridNavigator2D.HybridNode start = new HybridNavigator2D.HybridNode(startGx, startGz, startHeading);
      HybridNavigator2D.HybridNode goal = new HybridNavigator2D.HybridNode(goalGx, goalGz, goalHeading);
      if (!this.isNavigableSingle(startGx, startGz)) {
         return null;
      } else if (!this.isNavigableSingle(goalGx, goalGz)) {
         return null;
      } else {
         PriorityQueue<HybridNavigator2D.AStarEntry> openSet = new PriorityQueue<>();
         Set<HybridNavigator2D.HybridNode> closed = new HashSet<>();
         Map<HybridNavigator2D.HybridNode, HybridNavigator2D.HybridNode> cameFrom = new HashMap<>();
         Map<HybridNavigator2D.HybridNode, Double> gScore = new HashMap<>();
         Map<HybridNavigator2D.HybridNode, Double> fScore = new HashMap<>();
         gScore.put(start, 0.0);
         double h = this.reedsSheppDistance(
            this.toWorldX(startGx),
            this.toWorldZ(startGz),
            this.headings[startHeading],
            this.toWorldX(goalGx),
            this.toWorldZ(goalGz),
            this.headings[goalHeading]
         );
         fScore.put(start, h);
         openSet.add(new HybridNavigator2D.AStarEntry(start, h));

         while (!openSet.isEmpty()) {
            HybridNavigator2D.AStarEntry entry = openSet.poll();
            HybridNavigator2D.HybridNode current = entry.node;
            if (!closed.contains(current)) {
               closed.add(current);
               if (Math.abs(current.gx - goal.gx) <= 1
                  && Math.abs(current.gz - goal.gz) <= 1
                  && Math.abs(this.headings[current.headingIndex] - this.headings[goal.headingIndex]) < Math.PI / (double)this.numHeadings) {
                  return this.reconstructPath(cameFrom, current);
               }

               for (HybridNavigator2D.HybridNode neighbor : this.getHybridNeighbors(current)) {
                  double tentG = gScore.getOrDefault(current, Double.POSITIVE_INFINITY) + this.cost(current, neighbor);
                  if (tentG < gScore.getOrDefault(neighbor, Double.POSITIVE_INFINITY)) {
                     cameFrom.put(neighbor, current);
                     gScore.put(neighbor, tentG);
                     double newH = this.reedsSheppDistance(
                        this.toWorldX(neighbor.gx),
                        this.toWorldZ(neighbor.gz),
                        this.headings[neighbor.headingIndex],
                        this.toWorldX(goal.gx),
                        this.toWorldZ(goal.gz),
                        this.headings[goal.headingIndex]
                     );
                     double newF = tentG + newH;
                     fScore.put(neighbor, newF);
                     openSet.add(new HybridNavigator2D.AStarEntry(neighbor, newF));
                  }
               }
            }
         }

         return null;
      }
   }

   private List<HybridNavigator2D.HybridNode> getHybridNeighbors(HybridNavigator2D.HybridNode current) {
      List<HybridNavigator2D.HybridNode> neighbors = new ArrayList<>();
      double curX = this.toWorldX(current.gx);
      double curZ = this.toWorldZ(current.gz);
      double curTheta = this.headings[current.headingIndex];

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            if (dx != 0 || dz != 0) {
               int neighGx = current.gx + dx;
               int neighGz = current.gz + dz;
               if (this.isNavigableSingle(neighGx, neighGz)) {
                  for (int h = 0; h < this.numHeadings; h++) {
                     double neighTheta = this.headings[h];
                     HybridNavigator2D.ReedsSheppPath path = computeReedsSheppPath(
                        curX, curZ, curTheta, this.toWorldX(neighGx), this.toWorldZ(neighGz), neighTheta
                     );
                     if (path != null && !(path.length > (double)(this.gs * 2)) && this.isCollisionFree(path, this.shipWidth)) {
                        neighbors.add(new HybridNavigator2D.HybridNode(neighGx, neighGz, h));
                     }
                  }
               }
            }
         }
      }

      return neighbors;
   }

   private boolean isNavigableSingle(int gx, int gz) {
      int x = (int)this.toWorldX(gx);
      int z = (int)this.toWorldZ(gz);
      return this.getWaterDepth(x, z) > -1;
   }

   private boolean isCollisionFree(HybridNavigator2D.ReedsSheppPath path, float shipWidth) {
      for (double t = 0.0; t < path.length; t += 0.5) {
         Vector3d point = path.getPointAt(t);
         if (this.getWaterDepth((int)point.x, (int)point.z) <= -1) {
            return false;
         }

         double perpAngle = path.getTangentAt(t) + (Math.PI / 2);

         for (float offset = -shipWidth / 2.0F; offset <= shipWidth / 2.0F; offset++) {
            int offX = (int)(point.x + (double)offset * Math.cos(perpAngle));
            int offZ = (int)(point.z + (double)offset * Math.sin(perpAngle));
            if (this.getWaterDepth(offX, offZ) <= -1) {
               return false;
            }
         }
      }

      return true;
   }

   private double cost(HybridNavigator2D.HybridNode from, HybridNavigator2D.HybridNode to) {
      double fromX = this.toWorldX(from.gx);
      double fromZ = this.toWorldZ(from.gz);
      double fromTheta = this.headings[from.headingIndex];
      double toX = this.toWorldX(to.gx);
      double toZ = this.toWorldZ(to.gz);
      double toTheta = this.headings[to.headingIndex];
      HybridNavigator2D.ReedsSheppPath path = computeReedsSheppPath(fromX, fromZ, fromTheta, toX, toZ, toTheta);
      if (path == null) {
         return Double.POSITIVE_INFINITY;
      } else {
         double avgFactor = 0.0;
         int samples = 0;

         for (double t = 0.0; t < path.length; t += (double)this.gs) {
            Vector3d p = path.getPointAt(t);
            int depth = this.getWaterDepth((int)p.x, (int)p.z);
            if (depth <= -1) {
               return Double.POSITIVE_INFINITY;
            }

            avgFactor += 10.0 / ((double)depth + 1.0);
            samples++;
         }

         return path.length * (avgFactor / (double)samples);
      }
   }

   private double heuristic(HybridNavigator2D.HybridNode a, HybridNavigator2D.HybridNode b) {
      return this.reedsSheppDistance(
         this.toWorldX(a.gx), this.toWorldZ(a.gz), this.headings[a.headingIndex], this.toWorldX(b.gx), this.toWorldZ(b.gz), this.headings[b.headingIndex]
      );
   }

   private double reedsSheppDistance(double x1, double z1, double theta1, double x2, double z2, double theta2) {
      double dx = x2 - x1;
      double dz = z2 - z1;
      double dist = Math.sqrt(dx * dx + dz * dz) / (double)this.minTurnRadius;
      theta1 /= (double)this.minTurnRadius;
      theta2 /= (double)this.minTurnRadius;
      double minLen = Double.POSITIVE_INFINITY;
      double t = Math.atan2(dz, dx) - theta1;
      double u = dist - Math.sin(t);
      double v = theta2 - theta1 - t + Math.sin(t);
      minLen = Math.min(minLen, Math.abs(t) + Math.abs(u) + Math.abs(v));
      return minLen * (double)this.minTurnRadius;
   }

   private static HybridNavigator2D.ReedsSheppPath computeReedsSheppPath(double x1, double z1, double theta1, double x2, double z2, double theta2) {
      return null;
   }

   private List<HybridNavigator2D.HybridNode> reconstructPath(
      Map<HybridNavigator2D.HybridNode, HybridNavigator2D.HybridNode> cameFrom, HybridNavigator2D.HybridNode current
   ) {
      List<HybridNavigator2D.HybridNode> path = new ArrayList<>();

      while (current != null) {
         path.add(current);
         current = cameFrom.get(current);
      }

      Collections.reverse(path);
      return path;
   }

   @Nullable
   public static IPath toPath(@Nullable List<HybridNavigator2D.HybridNode> nodes, int gs, int yLevel, float minTurnRadius, double[] headings) {
      if (nodes != null && !nodes.isEmpty()) {
         List<IPath> segments = new ArrayList<>();

         for (int i = 0; i < nodes.size() - 1; i++) {
            HybridNavigator2D.HybridNode from = nodes.get(i);
            HybridNavigator2D.HybridNode to = nodes.get(i + 1);
            double fromX = (double)(from.gx * gs) + (double)gs / 2.0;
            double fromZ = (double)(from.gz * gs) + (double)gs / 2.0;
            double fromTheta = headings[from.headingIndex];
            double toX = (double)(to.gx * gs) + (double)gs / 2.0;
            double toZ = (double)(to.gz * gs) + (double)gs / 2.0;
            double toTheta = headings[to.headingIndex];
            HybridNavigator2D.ReedsSheppPath rsPath = computeReedsSheppPath(fromX, fromZ, fromTheta, toX, toZ, toTheta);
            if (rsPath == null) {
               return null;
            }

            segments.add(new LinePath(new Vector3d(fromX, (double)yLevel, fromZ), new Vector3d(toX, (double)yLevel, toZ)));
         }

         return new CombinedPath(segments);
      } else {
         return null;
      }
   }

   private static class AStarEntry implements Comparable<HybridNavigator2D.AStarEntry> {
      HybridNavigator2D.HybridNode node;
      double f;

      public AStarEntry(HybridNavigator2D.HybridNode node, double f) {
         this.node = node;
         this.f = f;
      }

      public int compareTo(HybridNavigator2D.AStarEntry o) {
         return Double.compare(this.f, o.f);
      }
   }

   public static class HybridNode {
      int gx;
      int gz;
      int headingIndex;

      public HybridNode(int gx, int gz, int headingIndex) {
         this.gx = gx;
         this.gz = gz;
         this.headingIndex = headingIndex;
      }

      @Override
      public boolean equals(Object o) {
         if (this == o) {
            return true;
         } else if (o != null && this.getClass() == o.getClass()) {
            HybridNavigator2D.HybridNode node = (HybridNavigator2D.HybridNode)o;
            return this.gx == node.gx && this.gz == node.gz && this.headingIndex == node.headingIndex;
         } else {
            return false;
         }
      }

      @Override
      public int hashCode() {
         return Objects.hash(this.gx, this.gz, this.headingIndex);
      }
   }

   private static class ReedsSheppPath {
      double length;

      public Vector3d getPointAt(double dist) {
         throw new UnsupportedOperationException();
      }

      public double getTangentAt(double dist) {
         throw new UnsupportedOperationException();
      }
   }
}
