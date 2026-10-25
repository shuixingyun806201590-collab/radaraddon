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

public class TaovTeamStatisticsStorage extends SavedData {
   public static final String DATA_NAME = "taov_core_team_statistics_storage";
   private final Object2ObjectOpenHashMap<String, TaovTeamStatisticsData> map = new Object2ObjectOpenHashMap();
   private static final Serializer<Map<String, TaovTeamStatisticsData>> SER = SerializeUtils.ofMap(
      SerializeUtils.STRING, SerializeUtils.of(TaovTeamStatisticsData::serialize, TaovTeamStatisticsData::deserialize)
   );

   public TaovTeamStatisticsData get(String id) {
      return (TaovTeamStatisticsData)this.map.get(id);
   }

   public TaovTeamStatisticsData getOrCreate(String id) {
      TaovTeamStatisticsData data = (TaovTeamStatisticsData)this.map.get(id);
      if (data == null) {
         data = TaovTeamStatisticsData.getDefault();
         this.put(id, data);
      }

      return data;
   }

   public void put(String id, TaovTeamStatisticsData teamVault) {
      this.map.put(id, teamVault);
      this.m_77762_();
   }

   public TaovTeamStatisticsData remove(String id) {
      TaovTeamStatisticsData old = (TaovTeamStatisticsData)this.map.remove(id);
      if (old != null) {
         this.m_77762_();
      }

      return old;
   }

   public boolean contains(String id) {
      return this.map.containsKey(id);
   }

   public Object2ObjectOpenHashMap<String, TaovTeamStatisticsData> getMap() {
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

   private static TaovTeamStatisticsStorage deserialize(@NotNull CompoundTag tag) {
      TaovTeamStatisticsStorage data = new TaovTeamStatisticsStorage();
      data.map.putAll((Map)SER.deserialize(tag.m_128469_("map")));
      return data;
   }

   public static TaovTeamStatisticsStorage get(ServerLevel level) {
      return (TaovTeamStatisticsStorage)level.m_8895_()
         .m_164861_(TaovTeamStatisticsStorage::deserialize, TaovTeamStatisticsStorage::new, "taov_core_team_statistics_storage");
   }
}
