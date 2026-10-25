package com.verr1.taov.network.packets.cluster_track;

import com.verr1.taov.TaovClient;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent.Context;

public record ClusterSync(List<Long> cluster) {
   public static void encode(ClusterSync m, FriendlyByteBuf buf) {
      buf.writeInt(m.cluster.size());

      for (Long c : m.cluster) {
         buf.writeLong(c);
      }
   }

   public static ClusterSync decode(FriendlyByteBuf buf) {
      ArrayList<Long> cluster = new ArrayList<>();
      int size = buf.readInt();

      for (int i = 0; i < size; i++) {
         cluster.add(buf.readLong());
      }

      return new ClusterSync(cluster);
   }

   public static void handle(ClusterSync m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> TaovClient.CLUSTER_PROXY.told(Set.copyOf(m.cluster)));
      c.setPacketHandled(true);
   }
}
