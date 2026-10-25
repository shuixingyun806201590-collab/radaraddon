package com.verr1.taov.misc.track;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.network.FriendlyByteBuf;

public class ClusterTracker {
   public Set<Set<Long>> clusters = new HashSet<>();

   public static void writeToNetwork(FriendlyByteBuf buf, Set<Set<Long>> clusters) {
      buf.writeInt(clusters.size());

      for (Set<Long> subGroup : clusters) {
         buf.writeInt(subGroup.size());

         for (Long aLong : subGroup) {
            buf.writeLong(aLong);
         }
      }
   }

   public void readFromNetwork(FriendlyByteBuf buf) {
      this.clusters.clear();
      int total = buf.readInt();

      for (int i = 0; i < total; i++) {
         Set<Long> newList = new HashSet<>();
         int subTotal = buf.readInt();

         for (int j = 0; j < subTotal; j++) {
            newList.add(buf.readLong());
         }

         this.clusters.add(newList);
      }
   }
}
