/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.core.utils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class GraphUtils {
    public static <T> List<T> TopologySort(Map<T, Set<T>> graph) {
        HashMap<Object, Integer> inDegree = new HashMap<Object, Integer>();
        for (T t : graph.keySet()) {
            inDegree.put(t, 0);
        }
        for (Set set : graph.values()) {
            for (Object neighbor : set) {
                inDegree.put(neighbor, inDegree.getOrDefault(neighbor, 0) + 1);
            }
        }
        LinkedList<Object> queue = new LinkedList<Object>();
        for (Map.Entry entry : inDegree.entrySet()) {
            if ((Integer)entry.getValue() != 0) continue;
            queue.add(entry.getKey());
        }
        ArrayList arrayList = new ArrayList();
        while (!queue.isEmpty()) {
            Object e = queue.poll();
            arrayList.add(e);
            if (!graph.containsKey(e)) continue;
            for (T neighbor : graph.get(e)) {
                inDegree.put(neighbor, (Integer)inDegree.get(neighbor) - 1);
                if ((Integer)inDegree.get(neighbor) != 0) continue;
                queue.add(neighbor);
            }
        }
        if (arrayList.size() < inDegree.size()) {
            throw new IllegalArgumentException("Graph contains a cycle, topological sort not possible.");
        }
        return arrayList;
    }
}

