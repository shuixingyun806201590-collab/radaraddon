package com.verr1.taov.foundation.data.islands.fleets;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.util.TaovFleetUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

public class TaovFleetStorage extends SavedData {
   public static final String DATA_NAME = "taov_core_fleet_storage";
   private final Long2ObjectOpenHashMap<TaovFleetData> map = new Long2ObjectOpenHashMap();
   private static final Serializer<Map<Long, TaovFleetData>> SER = SerializeUtils.ofMap(SerializeUtils.LONG, TaovFleetData.SER);

   public TaovFleetData get(long fleetId) {
      return (TaovFleetData)this.map.get(fleetId);
   }

   public void put(long fleetId, TaovFleetData data) {
      this.map.put(fleetId, data);
      this.m_77762_();
   }

   public TaovFleetData remove(long fleetId) {
      TaovFleetData old = (TaovFleetData)this.map.remove(fleetId);
      if (old != null) {
         this.m_77762_();
      }

      return old;
   }

   public boolean contains(long fleetId) {
      return this.map.containsKey(fleetId);
   }

   public Long2ObjectOpenHashMap<TaovFleetData> getMap() {
      return this.map;
   }

   public int size() {
      return this.map.size();
   }

   public void onServerStarted(ServerLevel level) {
      ObjectIterator toRemove = this.map.values().iterator();

      while (toRemove.hasNext()) {
         TaovFleetData fleet = (TaovFleetData)toRemove.next();
         if (!fleet.deployedShips.isEmpty()) {
            fleet.reservedShips.addAll(fleet.deployedShips);
            fleet.deployedShips.clear();
            fleet.deployedShipIds.clear();
         }
      }

      List<Long> toRemovex = new ArrayList<>();
      ObjectIterator var7 = this.map.values().iterator();

      while (var7.hasNext()) {
         TaovFleetData fleet = (TaovFleetData)var7.next();
         if (fleet.reservedShips.isEmpty() && fleet.deployedShips.isEmpty()) {
            toRemovex.add(fleet.fleetId);
         }
      }

      for (long fleetId : toRemovex) {
         TaovFleetUtils.removeFleet(fleetId, level);
      }

      this.m_77762_();
   }

   @NotNull
   public CompoundTag m_7176_(@NotNull CompoundTag tag) {
      tag.m_128365_("map", SER.serialize(this.map));
      return tag;
   }

   private static TaovFleetStorage deserialize(@NotNull CompoundTag tag) {
      TaovFleetStorage storage = new TaovFleetStorage();
      storage.map.putAll((Map)SER.deserialize(tag.m_128469_("map")));
      return storage;
   }

   public static TaovFleetStorage get(ServerLevel level) {
      return (TaovFleetStorage)level.m_8895_().m_164861_(TaovFleetStorage::deserialize, TaovFleetStorage::new, "taov_core_fleet_storage");
   }
}
