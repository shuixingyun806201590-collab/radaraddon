package com.verr1.taov.network.packets.ship_track;

import com.verr1.taov.foundation.client.ClientShipTracker;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent.Context;

public record ClientShipTrackSyncPacket(List<Long> allShips) {
   public static void encode(ClientShipTrackSyncPacket m, FriendlyByteBuf buf) {
      buf.writeInt(m.allShips.size());

      for (Long id : m.allShips) {
         buf.writeLong(id);
      }
   }

   public static ClientShipTrackSyncPacket decode(FriendlyByteBuf buf) {
      int size = buf.readInt();
      List<Long> ids = new ArrayList<>();

      for (int i = 0; i < size; i++) {
         ids.add(buf.readLong());
      }

      return new ClientShipTrackSyncPacket(ids);
   }

   public static void handle(ClientShipTrackSyncPacket m, Supplier<Context> ctx) {
      Context context = ctx.get();
      context.enqueueWork(() -> m.allShips.forEach(ClientShipTracker::computeIfAbsent));
      context.setPacketHandled(true);
   }
}
