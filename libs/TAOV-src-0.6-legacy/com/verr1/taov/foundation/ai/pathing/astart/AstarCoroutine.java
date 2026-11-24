package com.verr1.taov.foundation.ai.pathing.astart;

import com.google.common.graph.Graph;
import com.verr1.taov.foundation.ai.pathing.ICoroutine;
import com.verr1.taov.foundation.ai.pathing.data.AstarResult;
import com.verr1.taov.foundation.ai.pathing.data.GraphNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

public class AstarCoroutine<N extends GraphNode> {
   final Graph<N> graph;

   public static <N extends GraphNode> AstarCoroutine<N> create(Graph<N> graph) {
      return new AstarCoroutine<>(graph);
   }

   AstarCoroutine(Graph<N> graph) {
      this.graph = graph;
   }

   @NotNull
   public ICoroutine<AstarResult<N>> startSearch(N start, N goal) {
      return (ICoroutine<AstarResult<N>>)(this.isNavigable(start) && this.isNavigable(goal)
         ? new AstarCoroutine.CommonCoroutine(start, goal)
         : new AstarCoroutine.EmptyCoroutine<>());
   }

   private boolean isNavigable(N node) {
      return this.graph.nodes().contains(node);
   }

   private double cost(N from, N to) {
      return from.costWith(to);
   }

   private static <N extends GraphNode> double heuristic(N a, N b) {
      return a.costWith(b);
   }

   private List<N> getNeighbors(N current) {
      return new ArrayList<>(this.graph.successors(current));
   }

   private static <N> List<N> reconstructPath(Map<N, N> cameFrom, N current) {
      List<N> path = new ArrayList<>();

      while (current != null) {
         path.add(current);
         current = cameFrom.get(current);
      }

      Collections.reverse(path);
      return path;
   }

   private static class AStarEntry<N> implements Comparable<AstarCoroutine.AStarEntry<N>> {
      N node;
      double f;

      public AStarEntry(N node, double f) {
         this.node = node;
         this.f = f;
      }

      public int compareTo(AstarCoroutine.AStarEntry o) {
         return Double.compare(this.f, o.f);
      }
   }

   public class CommonCoroutine implements ICoroutine<AstarResult<N>> {
      private final N start;
      private final N goal;
      private final PriorityQueue<AstarCoroutine.AStarEntry<N>> openSet = new PriorityQueue<>();
      private final Set<N> closed = new HashSet<>();
      private final Map<N, N> cameFrom = new HashMap<>();
      private final Map<N, Double> gScore = new HashMap<>();
      private final Map<N, Double> fScore = new HashMap<>();
      private int count = 0;

      private CommonCoroutine(N start, N goal) {
         this.start = start;
         this.goal = goal;
         this.gScore.put(start, 0.0);
         double h = AstarCoroutine.heuristic(start, goal);
         this.fScore.put(start, h);
         this.openSet.add(new AstarCoroutine.AStarEntry<>(start, h));
      }

      @Override
      public int count() {
         return this.count;
      }

      public AstarResult<N> resume(int maxSteps) {
         this.count++;
         int steps = 0;

         while (!this.openSet.isEmpty() && steps < maxSteps) {
            AstarCoroutine.AStarEntry<N> entry = this.openSet.poll();
            N current = entry.node;
            if (!this.closed.contains(current)) {
               this.closed.add(current);
               if (current.equals(this.goal)) {
                  return new AstarResult<>(Status.COMPLETED, true, AstarCoroutine.reconstructPath(this.cameFrom, current));
               }

               for (N neighbor : AstarCoroutine.this.getNeighbors(current)) {
                  double tentG = this.gScore.getOrDefault(current, Double.POSITIVE_INFINITY) + AstarCoroutine.this.cost(current, neighbor);
                  if (tentG < this.gScore.getOrDefault(neighbor, Double.POSITIVE_INFINITY)) {
                     this.cameFrom.put(neighbor, current);
                     this.gScore.put(neighbor, tentG);
                     double newF = tentG + AstarCoroutine.heuristic(neighbor, this.goal);
                     this.fScore.put(neighbor, newF);
                     this.openSet.add(new AstarCoroutine.AStarEntry<>(neighbor, newF));
                  }
               }

               steps++;
            }
         }

         return this.openSet.isEmpty() ? new AstarResult<>(Status.COMPLETED, false, null) : new AstarResult<>(Status.IN_PROGRESS, false, null);
      }
   }

   public static class EmptyCoroutine<N extends GraphNode> implements ICoroutine<AstarResult<N>> {
      public AstarResult<N> resume(int steps) {
         return new AstarResult<>(Status.COMPLETED, false, null);
      }

      @Override
      public int count() {
         return 0;
      }
   }
}
