package com.verr1.taov.network.packets.worldmap;

import com.verr1.taov.foundation.data.islands.fleets.TaovFleetData;
import net.minecraft.network.FriendlyByteBuf;

public record FleetRenderEntry(long key, int posX, int posZ, int range) {
   public static FleetRenderEntry fromFleet(TaovFleetData fleet) {
      return new FleetRenderEntry(fleet.fleetId, (int)fleet.pos.f_82479_, (int)fleet.pos.f_82481_, (int)fleet.range);
   }

   public static void encode(FleetRenderEntry e, FriendlyByteBuf buf) {
      buf.writeLong(e.key());
      buf.writeInt(e.posX());
      buf.writeInt(e.posZ());
      buf.writeInt(e.range());
   }

   public static FleetRenderEntry decode(FriendlyByteBuf buf) {
      long key = buf.readLong();
      int posX = buf.readInt();
      int posZ = buf.readInt();
      int range = buf.readInt();
      return new FleetRenderEntry(key, posX, posZ, range);
   }
}
