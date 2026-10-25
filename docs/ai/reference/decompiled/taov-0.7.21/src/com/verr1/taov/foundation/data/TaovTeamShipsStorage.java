package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

public class TaovTeamShipsStorage extends SavedData {
   public static final String DATA_NAME = "taov_core_team_ships_storage";
   private final Long2ObjectOpenHashMap<TaovTeamShipsData> map = new Long2ObjectOpenHashMap();
   private static final Serializer<Map<Long, TaovTeamShipsData>> SER = SerializeUtils.ofMap(
      SerializeUtils.LONG, SerializeUtils.of(TaovTeamShipsData::serialize, TaovTeamShipsData::deserialize)
   );

   public TaovTeamShipsData get(long shipId) {
      return (TaovTeamShipsData)this.map.get(shipId);
   }

   public TaovTeamShipsData getOrCreate(long shipId) {
      TaovTeamShipsData data = (TaovTeamShipsData)this.map.get(shipId);
      if (data == null) {
         data = TaovTeamShipsData.getDefault();
         this.put(shipId, data);
      }

      return data;
   }

   public void put(long shipId, TaovTeamShipsData data) {
      this.map.put(shipId, data);
      this.m_77762_();
   }

   public TaovTeamShipsData remove(long shipId) {
      TaovTeamShipsData old = (TaovTeamShipsData)this.map.remove(shipId);
      if (old != null) {
         this.m_77762_();
      }

      return old;
   }

   public boolean contains(long shipId) {
      return this.map.containsKey(shipId);
   }

   public Long2ObjectOpenHashMap<TaovTeamShipsData> getMap() {
      return this.map;
   }

   public int size() {
      return this.map.size();
   }

   public void clearAll() {
      this.map.clear();
      this.m_77762_();
   }

   @NotNull
   public CompoundTag m_7176_(@NotNull CompoundTag tag) {
      tag.m_128365_("map", SER.serialize(this.map));
      return tag;
   }

   private static TaovTeamShipsStorage deserialize(@NotNull CompoundTag tag) {
      TaovTeamShipsStorage storage = new TaovTeamShipsStorage();
      storage.map.putAll((Map)SER.deserialize(tag.m_128469_("map")));
      return storage;
   }

   public static TaovTeamShipsStorage get(ServerLevel level) {
      return (TaovTeamShipsStorage)level.m_8895_().m_164861_(TaovTeamShipsStorage::deserialize, TaovTeamShipsStorage::new, "taov_core_team_ships_storage");
   }
}
