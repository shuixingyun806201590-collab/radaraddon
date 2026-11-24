package com.verr1.taov.util;

import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.fleets.AbstractFleetMission;
import com.verr1.taov.foundation.data.islands.fleets.IConflictFleetMission;
import com.verr1.taov.foundation.data.islands.fleets.TaovFleetData;
import com.verr1.taov.foundation.data.islands.fleets.TaovFleetStorage;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.unstable.AIServer;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.phys.Vec3;

public class TaovFleetUtils {
   private static final int PATH_CELL_SIZE = 512;
   private static final int PATH_MAX_ITERATIONS = 200;

   public static List<Vec3> planOceanPath(ServerLevel level, Vec3 from, Vec3 to) {
      List<Vec3> direct = new ArrayList<>();
      direct.add(to);
      if (from.m_82554_(to) < 512.0) {
         return direct;
      } else {
         long startCell = cellOf(from);
         long goalCell = cellOf(to);
         Map<Long, Long> cameFrom = new HashMap<>();
         Map<Long, Double> gScore = new HashMap<>();
         Set<Long> closed = new HashSet<>();
         Map<Long, Boolean> passable = new HashMap<>();
         passable.put(startCell, true);
         passable.put(goalCell, true);
         PriorityQueue<long[]> open = new PriorityQueue<>((a, b) -> Double.compare(Double.longBitsToDouble(a[1]), Double.longBitsToDouble(b[1])));
         gScore.put(startCell, 0.0);
         open.add(new long[]{startCell, Double.doubleToLongBits(cellDistance(startCell, goalCell))});
         int iterations = 0;
         boolean found = false;

         while (!open.isEmpty() && iterations++ < 200) {
            long current = open.poll()[0];
            if (current == goalCell) {
               found = true;
               break;
            }

            if (closed.add(current)) {
               int cx = cellX(current);
               int cz = cellZ(current);

               for (int dx = -1; dx <= 1; dx++) {
                  for (int dz = -1; dz <= 1; dz++) {
                     if (dx != 0 || dz != 0) {
                        long neighbor = cellKey(cx + dx, cz + dz);
                        if (!closed.contains(neighbor) && passable.computeIfAbsent(neighbor, c -> isCellOcean(level, c))) {
                           double g = gScore.get(current) + (dx != 0 && dz != 0 ? 1.414 : 1.0);
                           if (g < gScore.getOrDefault(neighbor, Double.MAX_VALUE)) {
                              gScore.put(neighbor, g);
                              cameFrom.put(neighbor, current);
                              open.add(new long[]{neighbor, Double.doubleToLongBits(g + cellDistance(neighbor, goalCell))});
                           }
                        }
                     }
                  }
               }
            }
         }

         if (!found) {
            return direct;
         } else {
            List<Vec3> waypoints = new ArrayList<>();

            for (long cell = goalCell; cell != startCell; cell = cameFrom.get(cell)) {
               waypoints.add(0, cellCenter(cell, to.f_82480_));
            }

            while (!waypoints.isEmpty() && waypoints.get(waypoints.size() - 1).m_82554_(to) < 512.0) {
               waypoints.remove(waypoints.size() - 1);
            }

            waypoints.add(to);
            return waypoints;
         }
      }
   }

   public static double getPathLength(List<Vec3> path) {
      double length = 0.0;

      for (int i = 1; i < path.size(); i++) {
         length += path.get(i - 1).m_82554_(path.get(i));
      }

      return length;
   }

   private static boolean isCellOcean(ServerLevel level, long cell) {
      Vec3 center = cellCenter(cell, (double)level.m_5736_());
      return TaovBiomeUtil.getBiomeAt(level, new BlockPos((int)center.f_82479_, (int)center.f_82480_, (int)center.f_82481_)).m_203656_(BiomeTags.f_207603_);
   }

   private static long cellOf(Vec3 pos) {
      return cellKey(Math.floorDiv((int)Math.floor(pos.f_82479_), 512), Math.floorDiv((int)Math.floor(pos.f_82481_), 512));
   }

   private static long cellKey(int cx, int cz) {
      return (long)cx << 32 | (long)cz & 4294967295L;
   }

   private static int cellX(long cell) {
      return (int)(cell >> 32);
   }

   private static int cellZ(long cell) {
      return (int)cell;
   }

   private static Vec3 cellCenter(long cell, double y) {
      return new Vec3((double)cellX(cell) * 512.0 + 256.0, y, (double)cellZ(cell) * 512.0 + 256.0);
   }

   private static double cellDistance(long a, long b) {
      double dx = (double)(cellX(a) - cellX(b));
      double dz = (double)(cellZ(a) - cellZ(b));
      return Math.sqrt(dx * dx + dz * dz);
   }

   public static Vec3 moveTowards(Vec3 from, Vec3 to, double delta) {
      Vec3 diff = to.m_82546_(from);
      double dist = diff.m_82553_();
      return dist <= delta ? to : from.m_82549_(diff.m_82490_(delta / dist));
   }

   public static boolean reachPoint(Vec3 from, Vec3 to) {
      return to.m_82546_(from).m_82553_() <= 1.0;
   }

   public static void removeFleet(long fleetId, ServerLevel level) {
      TaovFleetStorage fleetStorage = TaovFleetStorage.get(level);
      TaovFleetData fleet = fleetStorage.get(fleetId);
      if (fleet != null) {
         if (fleet.hasFaction) {
            TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
            TaovFactionData faction = factionStorage.get(fleet.factionId);
            if (faction != null) {
               faction.fleets.removeIf(id -> id == fleet.fleetId);
               faction.deployedFleets = faction.fleets.size();
            }

            factionStorage.m_77762_();
         }

         for (long shipId : fleet.deployedShipIds) {
            AIServer.MANAGER.discard(shipId);
         }

         fleetStorage.remove(fleetId);
         TaovNetworks.syncFleetRemove(fleetId);
      }
   }

   public static List<TaovFleetData> getAvailableFleetsAt(ServerLevel level, Vec3 pos) {
      TaovFleetStorage fleetStorage = TaovFleetStorage.get(level);
      List<TaovFleetData> fleets = new ArrayList<>();
      ObjectIterator var4 = fleetStorage.getMap().values().iterator();

      while (var4.hasNext()) {
         TaovFleetData fleet = (TaovFleetData)var4.next();
         if (!fleet.anchored && fleet.pos.m_82554_(pos) <= fleet.range) {
            fleets.add(fleet);
         }
      }

      return fleets;
   }

   public static List<TaovFleetData> getFactionFleets(ServerLevel level, TaovFactionData faction, boolean available) {
      TaovFleetStorage fleetStorage = TaovFleetStorage.get(level);
      List<TaovFleetData> fleets = new ArrayList<>();
      long factionId = faction.factionId;
      ObjectIterator var7 = fleetStorage.getMap().values().iterator();

      while (var7.hasNext()) {
         TaovFleetData fleet = (TaovFleetData)var7.next();
         if ((!fleet.anchored || !available) && fleet.factionId == factionId) {
            fleets.add(fleet);
         }
      }

      return fleets;
   }

   public static Optional<TaovFleetData> getClosestFactionFleets(ServerLevel level, TaovFactionData faction, Vec3 pos) {
      TaovFleetStorage fleetStorage = TaovFleetStorage.get(level);
      long factionId = faction.factionId;
      TaovFleetData closest = null;
      double closestDist = Double.MAX_VALUE;
      ObjectIterator var9 = fleetStorage.getMap().values().iterator();

      while (var9.hasNext()) {
         TaovFleetData fleet = (TaovFleetData)var9.next();
         if (!fleet.anchored && fleet.factionId == factionId) {
            double dist = fleet.pos.m_82554_(pos);
            if (dist < closestDist) {
               closestDist = dist;
               closest = fleet;
            }
         }
      }

      return Optional.ofNullable(closest);
   }

   public static Optional<TaovFleetData> getStrongestFactionFleets(ServerLevel level, TaovFactionData faction) {
      TaovFleetStorage fleetStorage = TaovFleetStorage.get(level);
      long factionId = faction.factionId;
      TaovFleetData strongest = null;
      int maxStrength = -1;
      ObjectIterator var7 = fleetStorage.getMap().values().iterator();

      while (var7.hasNext()) {
         TaovFleetData fleet = (TaovFleetData)var7.next();
         if (!fleet.anchored && fleet.factionId == factionId) {
            int strength = 0;

            for (AIVehicleUnit ship : fleet.reservedShips) {
               strength += ship.strengthReference;
            }

            for (AIVehicleUnit ship : fleet.deployedShips) {
               strength += ship.strengthReference;
            }

            if (strength > maxStrength) {
               maxStrength = strength;
               strongest = fleet;
            }
         }
      }

      return Optional.ofNullable(strongest);
   }

   public static void removeFleetOnConflictEnd(TaovFactionData faction, String teamKey, ServerLevel level) {
      TaovFleetStorage fleetStorage = TaovFleetStorage.get(level);
      List<Long> toRemove = new ArrayList<>();
      ObjectIterator var5 = fleetStorage.getMap().entrySet().iterator();

      while (var5.hasNext()) {
         Entry<Long, TaovFleetData> entry = (Entry<Long, TaovFleetData>)var5.next();
         TaovFleetData fleet = entry.getValue();
         if (fleet.hasFaction && fleet.factionId == faction.factionId) {
            AbstractFleetMission var9 = fleet.mission;
            if (var9 instanceof IConflictFleetMission) {
               IConflictFleetMission cfm = (IConflictFleetMission)var9;
               if (cfm.getConflictTeam().equals(teamKey)) {
                  toRemove.add(entry.getKey());
               }
            }
         }
      }

      for (long id : toRemove) {
         removeFleet(id, level);
      }
   }
}
