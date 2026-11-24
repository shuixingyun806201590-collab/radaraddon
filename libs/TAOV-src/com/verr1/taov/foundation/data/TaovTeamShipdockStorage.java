package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

public class TaovTeamShipdockStorage extends SavedData {
   public static final String DATA_NAME = "taov_core_team_shipdock_storage";
   private final Object2ObjectOpenHashMap<String, TaovTeamShipdockData> map = new Object2ObjectOpenHashMap();
   private static final Serializer<Map<String, TaovTeamShipdockData>> SER = SerializeUtils.ofMap(SerializeUtils.STRING, TaovTeamShipdockData.SER);

   public TaovTeamShipdockData get(String teamId) {
      return (TaovTeamShipdockData)this.map.get(teamId);
   }

   public TaovTeamShipdockData getOrCreate(String teamId) {
      TaovTeamShipdockData data = (TaovTeamShipdockData)this.map.get(teamId);
      if (data == null) {
         data = TaovTeamShipdockData.getDefault();
         this.put(teamId, data);
      }

      return data;
   }

   public void put(String teamId, TaovTeamShipdockData data) {
      this.map.put(teamId, data);
      this.m_77762_();
   }

   public TaovTeamShipdockData remove(String teamId) {
      TaovTeamShipdockData old = (TaovTeamShipdockData)this.map.remove(teamId);
      if (old != null) {
         this.m_77762_();
      }

      return old;
   }

   public boolean contains(String teamId) {
      return this.map.containsKey(teamId);
   }

   public Object2ObjectOpenHashMap<String, TaovTeamShipdockData> getMap() {
      return this.map;
   }

   public int size() {
      return this.map.size();
   }

   public void onServerStarted() {
      this.map.forEach((teamId, data) -> {
         data.reserved.addAll(data.deployed);
         data.deployed = new ArrayList<>();
         data.deployedShipId = new ArrayList<>();
      });
      this.m_77762_();
   }

   @NotNull
   public CompoundTag m_7176_(@NotNull CompoundTag tag) {
      tag.m_128365_("map", SER.serialize(this.map));
      return tag;
   }

   private static TaovTeamShipdockStorage deserialize(@NotNull CompoundTag tag) {
      TaovTeamShipdockStorage storage = new TaovTeamShipdockStorage();
      storage.map.putAll((Map)SER.deserialize(tag.m_128469_("map")));
      return storage;
   }

   public static TaovTeamShipdockStorage get(ServerLevel level) {
      return (TaovTeamShipdockStorage)level.m_8895_()
         .m_164861_(TaovTeamShipdockStorage::deserialize, TaovTeamShipdockStorage::new, "taov_core_team_shipdock_storage");
   }
}
