package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.foundation.type.world.WorldStatus;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

public class TaovWorldStatsStorage extends SavedData {
   public static final String DATA_NAME = "taov_core_world_stats_storage";
   private final Long2ObjectOpenHashMap<TaovWorldStatsData> map = new Long2ObjectOpenHashMap();
   private static final Serializer<Map<Long, TaovWorldStatsData>> SER = SerializeUtils.ofMap(
      SerializeUtils.LONG, SerializeUtils.of(TaovWorldStatsData::serialize, TaovWorldStatsData::deserialize)
   );

   public TaovWorldStatsData get(long id) {
      return (TaovWorldStatsData)this.map.get(id);
   }

   public TaovWorldStatsData getOrCreate(long id) {
      TaovWorldStatsData data = (TaovWorldStatsData)this.map.get(id);
      if (data == null) {
         data = new TaovWorldStatsData(1.0, 1.0, WorldStatus.NOTHING_HAPPENS, WorldStatus.NOTHING_HAPPENS, 0);
         this.put(id, data);
      }

      return data;
   }

   public void put(long id, TaovWorldStatsData shipInfo) {
      this.map.put(id, shipInfo);
      this.m_77762_();
   }

   public TaovWorldStatsData remove(long id) {
      TaovWorldStatsData old = (TaovWorldStatsData)this.map.remove(id);
      if (old != null) {
         this.m_77762_();
      }

      return old;
   }

   public void updateTradeAndEnemyCoef(double tradeCoef, double enemyCoef) {
      TaovWorldStatsData oldData = this.getOrCreate(0L);
      this.put(0L, new TaovWorldStatsData(enemyCoef, tradeCoef, oldData.currentWorldStatus, oldData.nextWorldStatus, oldData.days));
   }

   public void changeDays(int day) {
      TaovWorldStatsData oldData = this.getOrCreate(0L);
      this.put(
         0L, new TaovWorldStatsData(oldData.enemyStrengthModifier, oldData.stockAmplitudeModifier, oldData.currentWorldStatus, oldData.nextWorldStatus, day)
      );
   }

   public int getAndIncreaseDay() {
      TaovWorldStatsData oldData = this.getOrCreate(0L);
      this.put(
         0L,
         new TaovWorldStatsData(
            oldData.enemyStrengthModifier, oldData.stockAmplitudeModifier, oldData.currentWorldStatus, oldData.nextWorldStatus, oldData.days + 1
         )
      );
      return oldData.days + 1;
   }

   public int getDays() {
      TaovWorldStatsData oldData = this.getOrCreate(0L);
      return oldData.days;
   }

   public boolean contains(long id) {
      return this.map.containsKey(id);
   }

   public Long2ObjectOpenHashMap<TaovWorldStatsData> getMap() {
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
      tag.m_128365_("map", SER.serialize(this.map));
      return tag;
   }

   private static TaovWorldStatsStorage deserialize(@NotNull CompoundTag tag) {
      TaovWorldStatsStorage data = new TaovWorldStatsStorage();
      data.map.putAll((Map)SER.deserialize(tag.m_128469_("map")));
      return data;
   }

   public static TaovWorldStatsStorage get(ServerLevel level) {
      return (TaovWorldStatsStorage)level.m_8895_().m_164861_(TaovWorldStatsStorage::deserialize, TaovWorldStatsStorage::new, "taov_core_world_stats_storage");
   }
}
