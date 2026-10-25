package com.verr1.taov.network.packets.cluster_track;

import com.verr1.taov.misc.track.ConstraintClusterUtil;
import com.verr1.taov.network.TaovNetworks;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record ClusterRequest(long id) {
   public static void encode(ClusterRequest m, FriendlyByteBuf buf) {
      buf.writeLong(m.id);
   }

   public static ClusterRequest decode(FriendlyByteBuf buf) {
      return new ClusterRequest(buf.readLong());
   }

   public static void handle(ClusterRequest m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer sender = c.getSender();
         if (sender != null) {
            Set<Long> cluster = ConstraintClusterUtil.clusterOf(m.id());
            ClusterSync p = new ClusterSync(cluster.stream().toList());
            TaovNetworks.sendToPlayer(p, sender);
         }
      });
      c.setPacketHandled(true);
   }
}
