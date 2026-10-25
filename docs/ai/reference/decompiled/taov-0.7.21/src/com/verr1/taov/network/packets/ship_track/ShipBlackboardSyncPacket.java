package com.verr1.taov.network.packets.ship_track;

import com.verr1.taov.TaovClient;
import com.verr1.taov.foundation.client.ClientShipTracker;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.network.NetworkEvent.Context;

public record ShipBlackboardSyncPacket(List<ShipBlackboardSyncPacket.Entry> entries) {
   public static void encode(ShipBlackboardSyncPacket m, FriendlyByteBuf buf) {
      buf.writeInt(m.entries.size());

      for (ShipBlackboardSyncPacket.Entry e : m.entries) {
         buf.writeLong(e.shipId());
         buf.m_130070_(e.name());
         buf.m_130070_(e.namespace());
         buf.writeFloat(e.hpRemain());
         buf.writeBoolean(e.friendly());
         buf.writeBoolean(e.elite());
         buf.m_130083_(e.belongs());
      }
   }

   public static ShipBlackboardSyncPacket decode(FriendlyByteBuf buf) {
      int size = buf.readInt();
      List<ShipBlackboardSyncPacket.Entry> entries = new ArrayList<>(size);

      for (int i = 0; i < size; i++) {
         entries.add(
            new ShipBlackboardSyncPacket.Entry(
               buf.readLong(), buf.m_130277_(), buf.m_130277_(), buf.readFloat(), buf.readBoolean(), buf.readBoolean(), buf.m_130238_()
            )
         );
      }

      return new ShipBlackboardSyncPacket(entries);
   }

   public static void handle(ShipBlackboardSyncPacket m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         for (ShipBlackboardSyncPacket.Entry e : m.entries) {
            ClientShipTracker.computeIfAbsent(e.shipId()).updateBlackboard(e.name(), e.namespace(), e.hpRemain(), e.friendly(), e.elite(), e.belongs);
            TaovClient.SHIP_BLACKBOARD_VIEW.activate(e.shipId());
         }
      });
      c.setPacketHandled(true);
   }

   public static record Entry(long shipId, String name, String namespace, float hpRemain, boolean friendly, boolean elite, Component belongs) {
   }
}
