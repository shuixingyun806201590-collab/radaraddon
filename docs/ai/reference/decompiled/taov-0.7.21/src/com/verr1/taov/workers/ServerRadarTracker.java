package com.verr1.taov.workers;

import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class ServerRadarTracker {
   private static final Set<UUID> EMPTY = new HashSet<>();
   private static final Map<UUID, WorldBlockPos> PLAYER_2_RADAR = new HashMap<>();
   private static final Map<WorldBlockPos, Set<UUID>> RADAR_2_PLAYERS = new HashMap<>();

   public static void track(UUID player, WorldBlockPos pos) {
      PLAYER_2_RADAR.put(player, pos);
      RADAR_2_PLAYERS.computeIfAbsent(pos, $ -> new HashSet<>()).add(player);
   }

   public static void detrack(UUID player) {
      WorldBlockPos wbp = PLAYER_2_RADAR.remove(player);
      if (wbp != null) {
         RADAR_2_PLAYERS.getOrDefault(wbp, EMPTY).remove(player);
         if (RADAR_2_PLAYERS.getOrDefault(wbp, EMPTY).isEmpty()) {
            RADAR_2_PLAYERS.remove(wbp);
         }
      }
   }

   public static boolean trackOrDetrack(UUID player, WorldBlockPos pos) {
      if (PLAYER_2_RADAR.containsKey(player)) {
         if (PLAYER_2_RADAR.get(player).equals(pos)) {
            detrack(player);
            return false;
         } else {
            detrack(player);
            track(player, pos);
            return true;
         }
      } else {
         track(player, pos);
         return true;
      }
   }

   public static Set<UUID> getTrackers(WorldBlockPos pos) {
      return Collections.unmodifiableSet(RADAR_2_PLAYERS.getOrDefault(pos, EMPTY));
   }
}
