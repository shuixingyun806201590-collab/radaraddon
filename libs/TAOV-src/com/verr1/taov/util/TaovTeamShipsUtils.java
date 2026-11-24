package com.verr1.taov.util;

import com.verr1.taov.foundation.data.TaovTeamShipsData;
import com.verr1.taov.foundation.data.TaovTeamShipsStorage;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap.Entry;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;

public class TaovTeamShipsUtils {
   public static List<Long> getShipIdsByTeam(String teamId, ServerLevel level) {
      TaovTeamShipsStorage storage = TaovTeamShipsStorage.get(level);
      List<Long> result = new ArrayList<>();
      ObjectIterator var4 = storage.getMap().long2ObjectEntrySet().iterator();

      while (var4.hasNext()) {
         Entry<TaovTeamShipsData> entry = (Entry<TaovTeamShipsData>)var4.next();
         if (teamId.equals(((TaovTeamShipsData)entry.getValue()).teamId)) {
            result.add(entry.getLongKey());
         }
      }

      return result;
   }

   public static List<TaovTeamShipsData> getShipsByTeam(String teamId, ServerLevel level) {
      TaovTeamShipsStorage storage = TaovTeamShipsStorage.get(level);
      List<TaovTeamShipsData> result = new ArrayList<>();
      ObjectIterator var4 = storage.getMap().values().iterator();

      while (var4.hasNext()) {
         TaovTeamShipsData data = (TaovTeamShipsData)var4.next();
         if (teamId.equals(data.teamId)) {
            result.add(data);
         }
      }

      return result;
   }
}
