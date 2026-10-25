package com.verr1.controlcraft.foundation.cimulink.core.utils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.Map.Entry;

public class GraphUtils {
   public static <T> List<T> TopologySort(Map<T, Set<T>> graph) {
      Map<T, Integer> inDegree = new HashMap<>();

      for (T node : graph.keySet()) {
         inDegree.put(node, 0);
      }

      for (Set<T> neighbors : graph.values()) {
         for (T neighbor : neighbors) {
            inDegree.put(neighbor, inDegree.getOrDefault(neighbor, 0) + 1);
         }
      }

      Queue<T> queue = new LinkedList<>();

      for (Entry<T, Integer> entry : inDegree.entrySet()) {
         if (entry.getValue() == 0) {
            queue.add(entry.getKey());
         }
      }

      List<T> sortedList = new ArrayList<>();

      while (!queue.isEmpty()) {
         T current = queue.poll();
         sortedList.add(current);
         if (graph.containsKey(current)) {
            for (T neighbor : graph.get(current)) {
               inDegree.put(neighbor, inDegree.get(neighbor) - 1);
               if (inDegree.get(neighbor) == 0) {
                  queue.add(neighbor);
               }
            }
         }
      }

      if (sortedList.size() < inDegree.size()) {
         throw new IllegalArgumentException("Graph contains a cycle, topological sort not possible.");
      } else {
         return sortedList;
      }
   }
}
