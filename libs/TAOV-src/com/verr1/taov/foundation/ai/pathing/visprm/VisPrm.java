package com.verr1.taov.foundation.ai.pathing.visprm;

import com.google.common.graph.Graph;
import com.google.common.graph.GraphBuilder;
import com.google.common.graph.MutableGraph;
import com.verr1.taov.foundation.ai.pathing.data.ClearanceGrid;
import com.verr1.taov.foundation.ai.pathing.data.Waypoint;
import java.awt.geom.Point2D.Double;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.Map.Entry;
import javax.imageio.ImageIO;
import org.jetbrains.annotations.Nullable;

public class VisPrm {
   private static int power = 2;
   private ClearanceGrid grid;
   private int minClearance = 2;
   private int maxAttempts = 10000;
   private int maxConnectorAttemptsPerPair = 100;
   private double visibilityRange = 10.0;
   private final List<Double> guards = new ArrayList<>();
   private final List<Double> connectors = new ArrayList<>();
   private final Map<Double, List<Double>> graph = new HashMap<>();
   private final Random random = new Random();

   private boolean isVisible(Double a, Double b, double visibilityRange) {
      int x0 = (int)a.x;
      int y0 = (int)a.y;
      int x1 = (int)b.x;
      int y1 = (int)b.y;
      int dx = Math.abs(x1 - x0);
      int dy = Math.abs(y1 - y0);
      if ((double)(dx * dx + dy * dy) > visibilityRange * visibilityRange) {
         return false;
      } else {
         int sx = x0 < x1 ? 1 : -1;
         int sy = y0 < y1 ? 1 : -1;
         int err = dx - dy;

         while (this.grid.get(y0, x0) == CellType.WATER) {
            if (x0 == x1 && y0 == y1) {
               return true;
            }

            int e2 = 2 * err;
            if (e2 > -dy) {
               err -= dy;
               x0 += sx;
            }

            if (e2 < dx) {
               err += dx;
               y0 += sy;
            }
         }

         return false;
      }
   }

   public int worldX() {
      return this.grid.worldX;
   }

   public int worldZ() {
      return this.grid.worldZ;
   }

   public void setMinClearance(int minClearance) {
      this.minClearance = minClearance;
   }

   public void setMaxAttempts(int maxAttempts) {
      this.maxAttempts = maxAttempts;
   }

   public void setMaxConnectorAttemptsPerPair(int maxConnectorAttemptsPerPair) {
      this.maxConnectorAttemptsPerPair = maxConnectorAttemptsPerPair;
   }

   public void setVisibilityRange(double visibilityRange) {
      this.visibilityRange = visibilityRange;
   }

   private boolean isValid(Double p) {
      int col = (int)p.x;
      int row = (int)p.y;
      return col >= 0
         && col < this.grid.cols()
         && row >= 0
         && row < this.grid.rows()
         && this.grid.get(row, col) == CellType.WATER
         && this.grid.getClearance(row, col) >= this.minClearance;
   }

   private void sampleGuardsEven() {
      int attempts = 0;

      while (attempts++ < this.maxAttempts) {
         int col = this.random.nextInt(this.grid.cols());
         int row = this.random.nextInt(this.grid.rows());
         Double candidate = new Double((double)col, (double)row);
         if (this.isValid(candidate)) {
            boolean visibleToAny = false;

            for (Double guard : this.guards) {
               if (this.isVisible(candidate, guard, this.visibilityRange)) {
                  visibleToAny = true;
                  break;
               }
            }

            if (!visibleToAny) {
               this.guards.add(candidate);
            }
         }
      }

      System.out.println("Sampled " + this.guards.size() + " guard nodes.");
   }

   public double computeActualCoverage() {
      int coveredCells = 0;

      for (int row = 0; row < this.grid.rows(); row++) {
         for (int col = 0; col < this.grid.cols(); col++) {
            if (this.grid.get(row, col) == CellType.WATER) {
               Double cellCenter = new Double((double)col + 0.5, (double)row + 0.5);

               for (Double guard : this.guards) {
                  if (this.isVisible(cellCenter, guard, this.visibilityRange)) {
                     coveredCells++;
                     break;
                  }
               }
            }
         }
      }

      int totalWaterCells = 0;

      for (int row = 0; row < this.grid.rows(); row++) {
         for (int colx = 0; colx < this.grid.cols(); colx++) {
            if (this.grid.get(row, colx) == CellType.WATER) {
               totalWaterCells++;
            }
         }
      }

      return (double)coveredCells / (double)totalWaterCells;
   }

   private void sampleGuards() {
      List<Double> possiblePoints = new ArrayList<>();
      List<java.lang.Double> cumWeights = new ArrayList<>();
      double totalWeight = 0.0;

      for (int row = 0; row < this.grid.rows(); row++) {
         for (int col = 0; col < this.grid.cols(); col++) {
            if (this.grid.get(row, col) == CellType.WATER && this.grid.getClearance(row, col) >= this.minClearance) {
               Double p = new Double((double)col, (double)row);
               possiblePoints.add(p);
               double weight = (double)this.grid.getClearance(row, col);
               totalWeight += Math.pow(weight, (double)power);
               cumWeights.add(totalWeight);
            }
         }
      }

      if (possiblePoints.isEmpty()) {
         System.out.println("No valid points found.");
      } else {
         int attempts = 0;

         while (attempts++ < this.maxAttempts) {
            double r = this.random.nextDouble() * totalWeight;
            int index = Collections.binarySearch(cumWeights, r);
            if (index < 0) {
               index = -index - 1;
            }

            Double candidate = possiblePoints.get(index);
            boolean visibleToAny = false;

            for (Double guard : this.guards) {
               if (this.isVisible(candidate, guard, this.visibilityRange)) {
                  visibleToAny = true;
                  break;
               }
            }

            if (!visibleToAny) {
               this.guards.add(candidate);
            }
         }

         System.out.println("Sampled " + this.guards.size() + " guard nodes.");
      }
   }

   private void addConnectors() {
      this.buildTemporaryGraph();

      for (List<List<Double>> components = this.getConnectedComponents(); components.size() > 1; components = this.getConnectedComponents()) {
         boolean added = false;

         for (int i = 0; i < components.size(); i++) {
            for (int j = i + 1; j < components.size(); j++) {
               List<Double> comp1 = components.get(i);
               List<Double> comp2 = components.get(j);
               if (this.tryAddConnector(comp1, comp2)) {
                  added = true;
                  break;
               }
            }

            if (added) {
               break;
            }
         }

         if (!added) {
            System.out.println("Failed to connect all components after attempts.");
            break;
         }

         this.buildTemporaryGraph();
      }

      System.out.println("Added " + this.connectors.size() + " connector nodes. Total nodes: " + this.guards.size());
   }

   private void postAddConnection() {
      List<List<Double>> components = this.getConnectedComponents();

      for (int i = 0; i < components.size(); i++) {
         for (int j = i + 1; j < components.size(); j++) {
            List<Double> comp1 = components.get(i);
            List<Double> comp2 = components.get(j);
            this.tryConnectEveryPair(comp1, comp2);
         }
      }
   }

   private boolean tryConnectEveryPair(List<Double> comp1, List<Double> comp2) {
      for (Double p1 : comp1) {
         for (Double p2 : comp2) {
            if (this.isVisible(p1, p2, 10000.0)) {
               this.graph.computeIfAbsent(p1, k -> new ArrayList<>());
               this.graph.computeIfAbsent(p2, k -> new ArrayList<>());
               if (!this.graph.get(p1).contains(p2)) {
                  this.graph.get(p1).add(p2);
               }

               if (!this.graph.get(p2).contains(p1)) {
                  this.graph.get(p2).add(p1);
               }
            }
         }
      }

      return false;
   }

   private boolean tryAddConnector(List<Double> comp1, List<Double> comp2) {
      for (int attempt = 0; attempt < this.maxConnectorAttemptsPerPair; attempt++) {
         Double p1 = comp1.get(this.random.nextInt(comp1.size()));
         Double p2 = comp2.get(this.random.nextInt(comp2.size()));
         double t = this.random.nextDouble();
         double avgX = p1.x * (1.0 - t) + p2.x * t;
         double avgY = p1.y * (1.0 - t) + p2.y * t;
         Double candidate = new Double(avgX + this.random.nextGaussian() * 20.0, avgY + this.random.nextGaussian() * 20.0);
         int col = (int)candidate.x;
         int row = (int)candidate.y;
         if (this.isValid(candidate)) {
            boolean connectsComp1 = false;

            for (Double node : comp1) {
               if (this.isVisible(candidate, node, this.visibilityRange)) {
                  connectsComp1 = true;
                  break;
               }
            }

            boolean connectsComp2 = false;

            for (Double nodex : comp2) {
               if (this.isVisible(candidate, nodex, this.visibilityRange)) {
                  connectsComp2 = true;
                  break;
               }
            }

            if (connectsComp1 && connectsComp2) {
               this.connectors.add(candidate);
               this.guards.add(candidate);
               return true;
            }
         }
      }

      return false;
   }

   private void buildTemporaryGraph() {
      this.graph.clear();

      for (Double node : this.guards) {
         this.graph.put(node, new ArrayList<>());
      }

      for (int i = 0; i < this.guards.size(); i++) {
         for (int j = i + 1; j < this.guards.size(); j++) {
            Double a = this.guards.get(i);
            Double b = this.guards.get(j);
            double dist = a.distance(b);
            if (dist <= this.visibilityRange && this.isVisible(a, b, this.visibilityRange)) {
               this.graph.get(a).add(b);
               this.graph.get(b).add(a);
            }
         }
      }
   }

   private List<List<Double>> getConnectedComponents() {
      List<List<Double>> components = new ArrayList<>();
      Set<Double> visited = new HashSet<>();

      for (Double node : this.guards) {
         if (!visited.contains(node)) {
            List<Double> component = new ArrayList<>();
            this.dfs(node, visited, component);
            components.add(component);
         }
      }

      return components;
   }

   private void dfs(Double node, Set<Double> visited, List<Double> component) {
      visited.add(node);
      component.add(node);

      for (Double neighbor : this.graph.getOrDefault(node, new ArrayList<>())) {
         if (!visited.contains(neighbor)) {
            this.dfs(neighbor, visited, component);
         }
      }
   }

   public void printGraph() {
      System.out.println("Graph Nodes and Edges:");

      for (Entry<Double, List<Double>> entry : this.graph.entrySet()) {
         System.out.print("Node (" + (int)entry.getKey().x + "," + (int)entry.getKey().y + ") connected to: ");

         for (Double neighbor : entry.getValue()) {
            System.out.print("(" + (int)neighbor.x + "," + (int)neighbor.y + ") ");
         }

         System.out.println();
      }
   }

   public BufferedImage exportAsImage() {
      BufferedImage img = new BufferedImage(this.grid.cols(), this.grid.rows(), 1);

      for (int y = 0; y < this.grid.rows(); y++) {
         for (int x = 0; x < this.grid.cols(); x++) {
            CellType type = this.grid.get(y, x);

            img.setRGB(x, y, switch (type) {
               case OBSTACLE -> 16711680;
               case WATER -> 255;
               default -> 16777215;
            });
         }
      }

      for (Double guard : this.guards) {
         int x = (int)guard.x;
         int y = (int)guard.y;
         img.setRGB(x, y, 65280);
      }

      for (Double connector : this.connectors) {
         int x = (int)connector.x;
         int y = (int)connector.y;
         img.setRGB(x, y, 16776960);
      }

      for (Entry<Double, List<Double>> entry : this.graph.entrySet()) {
         Double from = entry.getKey();

         for (Double to : entry.getValue()) {
            int x0 = (int)from.x;
            int y0 = (int)from.y;
            int x1 = (int)to.x;
            int y1 = (int)to.y;
            int dx = Math.abs(x1 - x0);
            int dy = Math.abs(y1 - y0);
            int sx = x0 < x1 ? 1 : -1;
            int sy = y0 < y1 ? 1 : -1;
            int err = dx - dy;

            while (true) {
               img.setRGB(x0, y0, 11184810);
               if (x0 == x1 && y0 == y1) {
                  break;
               }

               int e2 = 2 * err;
               if (e2 > -dy) {
                  err -= dy;
                  x0 += sx;
               }

               if (e2 < dx) {
                  err += dx;
                  y0 += sy;
               }
            }
         }
      }

      return img;
   }

   @Nullable
   public Waypoint closestDirect(Graph<Waypoint> graph, Waypoint wp) {
      return graph.nodes()
         .stream()
         .filter(p -> this.isVisible(new Double(p.z(), p.x()), new Double(wp.z(), wp.x()), 10000.0))
         .min(Comparator.comparingDouble(p -> Math.hypot(p.x() - wp.x(), p.z() - wp.z())))
         .orElse(null);
   }

   public Graph<Waypoint> constructGraph() {
      MutableGraph<Waypoint> waypointGraph = GraphBuilder.undirected().allowsSelfLoops(true).build();
      Map<Double, Waypoint> pointToWaypoint = new HashMap<>();

      for (Double guard : this.guards) {
         Waypoint wp = new Waypoint((double)((int)guard.y), (double)((int)guard.x));
         waypointGraph.addNode(wp);
         pointToWaypoint.put(guard, wp);
      }

      for (Double connector : this.connectors) {
         Waypoint wp = new Waypoint((double)((int)connector.y), (double)((int)connector.x));
         waypointGraph.addNode(wp);
         pointToWaypoint.put(connector, wp);
      }

      for (Entry<Double, List<Double>> entry : this.graph.entrySet()) {
         Waypoint fromWp = pointToWaypoint.get(entry.getKey());

         for (Double to : entry.getValue()) {
            Waypoint toWp = pointToWaypoint.get(to);
            waypointGraph.putEdge(fromWp, toWp);
         }
      }

      return waypointGraph;
   }

   public void run(ClearanceGrid grid) {
      this.grid = grid;
      this.guards.clear();
      this.connectors.clear();
      this.graph.clear();
      this.sampleGuards();
      this.addConnectors();
      BufferedImage img = this.exportAsImage();

      try {
         ImageIO.write(img, "png", new File("visprm_output.png"));
         System.out.println("Output image written to visprm_output.png");
      } catch (IOException var4) {
         var4.printStackTrace();
      }
   }
}
