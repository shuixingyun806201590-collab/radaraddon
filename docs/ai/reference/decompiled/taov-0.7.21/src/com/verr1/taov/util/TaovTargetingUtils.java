package com.verr1.taov.util;

import com.verr1.taov.foundation.data.TaovTeamShipsData;
import com.verr1.taov.foundation.data.TaovTeamShipsStorage;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.unstable.AIServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.valkyrienskies.core.api.ships.ServerShip;

public class TaovTargetingUtils {
   public static boolean isFromSameIsland(AIVehicleBlackboard targetData, AIVehicleBlackboard selfData) {
      return targetData == null || selfData == null ? false : targetData.hasBelonging && selfData.hasBelonging && targetData.faction == selfData.faction;
   }

   public static boolean isAllyShip(ServerShip targetShip, AIVehicleBlackboard targetData, AIVehicleBlackboard selfData, ServerLevel level) {
      if (AIServer.MANAGER.isAI(targetShip.getId())) {
         if (targetData == null) {
            return false;
         } else {
            String factionString = Long.toString(targetData.faction);
            return targetData.hasBelonging && selfData.allies.contains(factionString) ? true : targetData.hired && selfData.allies.contains(targetData.team);
         }
      } else {
         TaovTeamShipsData shipData = TaovTeamShipsStorage.get(level).get(targetShip.getId());
         return shipData == null ? false : selfData != null && selfData.allies.contains(shipData.teamId);
      }
   }

   public static boolean isAllyAiShip(long selfKey, AIVehicleBlackboard targetData, ServerLevel level) {
      TaovTeamShipsData shipData = TaovTeamShipsStorage.get(level).get(selfKey);
      if (shipData == null) {
         return false;
      } else {
         return targetData == null ? false : targetData.allies.contains(shipData.teamId);
      }
   }

   public static boolean isAllyPlayer(AIVehicleBlackboard selfData, ServerLevel level, ServerPlayer player) {
      String playerKey = TaovTeamUtils.getPlayerDataKey(player);
      return selfData != null && selfData.allies.contains(playerKey);
   }
}
