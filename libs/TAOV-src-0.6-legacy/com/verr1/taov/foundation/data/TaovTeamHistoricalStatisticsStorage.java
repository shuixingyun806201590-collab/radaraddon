package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

public class TaovTeamHistoricalStatisticsStorage extends SavedData {
   public static final String DATA_NAME = "taov_core_team_historical_statistics_storage";
   private final Object2ObjectOpenHashMap<String, TaovTeamHistoricalStatisticsData> map = new Object2ObjectOpenHashMap();
   private static final Serializer<Map<String, TaovTeamHistoricalStatisticsData>> SER = SerializeUtils.ofMap(
      SerializeUtils.STRING, SerializeUtils.of(TaovTeamHistoricalStatisticsData::serialize, TaovTeamHistoricalStatisticsData::deserialize)
   );

   public TaovTeamHistoricalStatisticsData get(String id) {
      return (TaovTeamHistoricalStatisticsData)this.map.get(id);
   }

   public TaovTeamHistoricalStatisticsData getOrCreate(String id) {
      TaovTeamHistoricalStatisticsData data = (TaovTeamHistoricalStatisticsData)this.map.get(id);
      if (data == null) {
         data = TaovTeamHistoricalStatisticsData.getDefault();
         this.put(id, data);
      }

      return data;
   }

   public void put(String id, TaovTeamHistoricalStatisticsData teamVault) {
      this.map.put(id, teamVault);
      this.m_77762_();
   }

   public TaovTeamHistoricalStatisticsData remove(String id) {
      TaovTeamHistoricalStatisticsData old = (TaovTeamHistoricalStatisticsData)this.map.remove(id);
      if (old != null) {
         this.m_77762_();
      }

      return old;
   }

   public boolean contains(String id) {
      return this.map.containsKey(id);
   }

   public Object2ObjectOpenHashMap<String, TaovTeamHistoricalStatisticsData> getMap() {
      return this.map;
   }

   public int size() {
      return this.map.size();
   }

   public void reset() {
      this.m_77762_();
   }

   public void clearAll() {
      this.map.clear();
      this.m_77762_();
   }

   public void onServerStarted() {
      ControlCraftServer.SERVER_EXECUTOR.executeLater(this::reset, 20);
   }

   private MinecraftServer server() {
      return Objects.requireNonNull(ControlCraftServer.INSTANCE);
   }

   @NotNull
   public CompoundTag m_7176_(@NotNull CompoundTag tag) {
      tag.m_128365_("map", SER.serialize(this.map));
      return tag;
   }

   private static TaovTeamHistoricalStatisticsStorage deserialize(@NotNull CompoundTag tag) {
      TaovTeamHistoricalStatisticsStorage data = new TaovTeamHistoricalStatisticsStorage();
      data.map.putAll((Map)SER.deserialize(tag.m_128469_("map")));
      return data;
   }

   public static TaovTeamHistoricalStatisticsStorage get(ServerLevel level) {
      return (TaovTeamHistoricalStatisticsStorage)level.m_8895_()
         .m_164861_(TaovTeamHistoricalStatisticsStorage::deserialize, TaovTeamHistoricalStatisticsStorage::new, "taov_core_team_historical_statistics_storage");
   }
}
