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

public class TaovPlayerStatsStorage extends SavedData {
   public static final String DATA_NAME = "taov_core_player_stats_storage";
   private final Object2ObjectOpenHashMap<String, TaovPlayerStatsData> map = new Object2ObjectOpenHashMap();
   private static final Serializer<Map<String, TaovPlayerStatsData>> SER = SerializeUtils.ofMap(
      SerializeUtils.STRING, SerializeUtils.of(TaovPlayerStatsData::serialize, TaovPlayerStatsData::deserialize)
   );

   public TaovPlayerStatsData get(String id) {
      return (TaovPlayerStatsData)this.map.get(id);
   }

   public TaovPlayerStatsData getOrCreate(String id) {
      TaovPlayerStatsData data = (TaovPlayerStatsData)this.map.get(id);
      if (data == null) {
         data = TaovPlayerStatsData.getDefault();
         data.teamKey = id;
         this.put(id, data);
      }

      return data;
   }

   public void put(String id, TaovPlayerStatsData playerInfo) {
      this.map.put(id, playerInfo);
      this.m_77762_();
   }

   public TaovPlayerStatsData remove(String id) {
      TaovPlayerStatsData old = (TaovPlayerStatsData)this.map.remove(id);
      if (old != null) {
         this.m_77762_();
      }

      return old;
   }

   public void changeReputation(String id, double reputation) {
      TaovPlayerStatsData old = (TaovPlayerStatsData)this.map.get(id);
      old.reputation = reputation;
   }

   public void addReputation(String id, double added) {
      TaovPlayerStatsData old = (TaovPlayerStatsData)this.map.get(id);
      old.reputation += added;
   }

   public void reduceReputation(String id, double reduced) {
      TaovPlayerStatsData old = (TaovPlayerStatsData)this.map.get(id);
      old.reputation -= reduced;
   }

   public void changeLevel(int pLevel, String id) {
      TaovPlayerStatsData oldInfo = (TaovPlayerStatsData)this.map.get(id);
      oldInfo.playerLevel = pLevel;
   }

   public void upgradeLevel(String id) {
      TaovPlayerStatsData oldInfo = (TaovPlayerStatsData)this.map.get(id);
      oldInfo.playerLevel++;
      oldInfo.experience = 0.0;
   }

   public void addExp(String id, double exp) {
      TaovPlayerStatsData oldInfo = (TaovPlayerStatsData)this.map.get(id);
      oldInfo.experience += exp;
   }

   public boolean contains(String id) {
      return this.map.containsKey(id);
   }

   public Object2ObjectOpenHashMap<String, TaovPlayerStatsData> getMap() {
      return this.map;
   }

   public int size() {
      return this.map.size();
   }

   public void reset() {
      this.m_77762_();
   }

   private void clearAll() {
      this.m_77762_();
   }

   public void tick() {
   }

   public void onServerStarted() {
      ControlCraftServer.SERVER_EXECUTOR.executeLater(this::reset, 20);
   }

   private MinecraftServer server() {
      return Objects.requireNonNull(ControlCraftServer.INSTANCE);
   }

   @NotNull
   public CompoundTag m_7176_(@NotNull CompoundTag tag) {
      tag.m_128365_("player_stats", SER.serialize(this.map));
      return tag;
   }

   private static TaovPlayerStatsStorage deserialize(@NotNull CompoundTag tag) {
      TaovPlayerStatsStorage data = new TaovPlayerStatsStorage();
      data.map.putAll((Map)SER.deserialize(tag.m_128469_("player_stats")));
      return data;
   }

   public static TaovPlayerStatsStorage get(ServerLevel level) {
      return (TaovPlayerStatsStorage)level.m_8895_()
         .m_164861_(TaovPlayerStatsStorage::deserialize, TaovPlayerStatsStorage::new, "taov_core_player_stats_storage");
   }
}
