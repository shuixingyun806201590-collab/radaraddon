package com.verr1.taov.foundation.data.islands;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

public class TaovIslandStatsStorage extends SavedData {
   public static final String DATA_NAME = "taov_core_island_stats_storage";
   private final Long2ObjectOpenHashMap<TaovIslandStatsData> map = new Long2ObjectOpenHashMap();
   private static final Serializer<Map<Long, TaovIslandStatsData>> SER = SerializeUtils.ofMap(
      SerializeUtils.LONG, SerializeUtils.of(TaovIslandStatsData::serialize, TaovIslandStatsData::deserialize)
   );

   public TaovIslandStatsData get(long id) {
      return (TaovIslandStatsData)this.map.get(id);
   }

   public TaovIslandStatsData getOrCreate(long id) {
      return (TaovIslandStatsData)this.map.get(id);
   }

   public void put(long id, TaovIslandStatsData islandInfo) {
      this.map.put(id, islandInfo);
      this.m_77762_();
   }

   public TaovIslandStatsData remove(long id) {
      TaovIslandStatsData old = (TaovIslandStatsData)this.map.remove(id);
      if (old != null) {
         this.m_77762_();
      }

      return old;
   }

   public boolean contains(long id) {
      return this.map.containsKey(id);
   }

   public Long2ObjectOpenHashMap<TaovIslandStatsData> getMap() {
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

   private static TaovIslandStatsStorage deserialize(@NotNull CompoundTag tag) {
      TaovIslandStatsStorage data = new TaovIslandStatsStorage();
      data.map.putAll((Map)SER.deserialize(tag.m_128469_("map")));
      return data;
   }

   public static TaovIslandStatsStorage get(ServerLevel level) {
      return (TaovIslandStatsStorage)level.m_8895_()
         .m_164861_(TaovIslandStatsStorage::deserialize, TaovIslandStatsStorage::new, "taov_core_island_stats_storage");
   }
}
