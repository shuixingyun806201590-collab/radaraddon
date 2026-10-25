package com.verr1.taov.network.packets.worldmap;

import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.relation.IslandPlayerRelationData;
import java.util.ArrayList;
import java.util.List;
import java.util.Map.Entry;
import net.minecraft.network.FriendlyByteBuf;

public record FactionRenderEntry(long factionId, String name1, String name2, boolean hasMetropolitan, String metropolitanTeam, List<Long> islands) {
   public static FactionRenderEntry fromFaction(TaovFactionData faction) {
      boolean hasMetropolitan = false;
      String team = "-1";

      for (Entry<String, IslandPlayerRelationData> e : faction.playerRelations.entrySet()) {
         if (e.getValue().isMetropolitan) {
            hasMetropolitan = true;
            team = e.getKey();
            break;
         }
      }

      return new FactionRenderEntry(faction.factionId, faction.name1, faction.name2, hasMetropolitan, team, new ArrayList<>(faction.islands));
   }

   public static void encode(FactionRenderEntry e, FriendlyByteBuf buf) {
      buf.writeLong(e.factionId());
      buf.m_130070_(e.name1());
      buf.m_130070_(e.name2());
      buf.writeBoolean(e.hasMetropolitan());
      buf.m_130070_(e.metropolitanTeam());
      buf.writeInt(e.islands().size());

      for (long island : e.islands()) {
         buf.writeLong(island);
      }
   }

   public static FactionRenderEntry decode(FriendlyByteBuf buf) {
      long factionId = buf.readLong();
      String name1 = buf.m_130277_();
      String name2 = buf.m_130277_();
      boolean hasMetropolitan = buf.readBoolean();
      String metropolitanTeam = buf.m_130277_();
      int size = buf.readInt();
      List<Long> islands = new ArrayList<>(size);

      for (int i = 0; i < size; i++) {
         islands.add(buf.readLong());
      }

      return new FactionRenderEntry(factionId, name1, name2, hasMetropolitan, metropolitanTeam, islands);
   }
}
