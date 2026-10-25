package com.verr1.taov.misc.track;

import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.cluster_track.ClusterRequest;
import com.verr1.taov.workers.TimeCache;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;

public class ClusterQueryProxy {
   private final Map<Long, ClusterQueryProxy.Entry> cache = new HashMap<>();

   public Set<Long> ask(long id) {
      ClusterQueryProxy.Entry e = this.cache.computeIfAbsent(id, ClusterQueryProxy.Entry::new);
      if (TimeCache.time() - e.timestamp > 15000L) {
         ClusterRequest p = new ClusterRequest(id);
         if (Minecraft.m_91087_().m_91403_() != null) {
            TaovNetworks.CHANNEL.sendToServer(p);
         }
      }

      return e.value;
   }

   public void told(Set<Long> cluster) {
      ClusterQueryProxy.Entry val = new ClusterQueryProxy.Entry(cluster);

      for (Long k : cluster) {
         this.cache.put(k, val);
      }
   }

   public List<Set<Long>> partition(List<Long> ids) {
      List<Set<Long>> result = new ArrayList<>();
      Set<Long> inputSet = new HashSet<>(ids);
      Set<Long> visited = new HashSet<>();

      for (Long id : ids) {
         if (!visited.contains(id)) {
            Set<Long> cluster = this.ask(id);
            Set<Long> group = new HashSet<>();

            for (Long peer : cluster) {
               if (inputSet.contains(peer)) {
                  group.add(peer);
               }
            }

            if (group.isEmpty() && inputSet.contains(id)) {
               group.add(id);
            }

            visited.addAll(group);
            result.add(group);
         }
      }

      return result;
   }

   public boolean sameCluster(long id0, long id1) {
      return this.ask(id0).contains(id1) || this.ask(id1).contains(id0);
   }

   private static class Entry {
      long timestamp = TimeCache.time();
      final Set<Long> value;

      private Entry(long singleVal) {
         this.value = Set.of(singleVal);
         this.timestamp = -1L;
      }

      private Entry(Set<Long> value) {
         this.value = value;
      }
   }
}
