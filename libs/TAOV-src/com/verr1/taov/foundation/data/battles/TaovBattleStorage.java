package com.verr1.taov.foundation.data.battles;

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

public class TaovBattleStorage extends SavedData {
   public static final String DATA_NAME = "taov_core_battle_storage";
   private final Long2ObjectOpenHashMap<TaovBattleData> map = new Long2ObjectOpenHashMap();
   private static final Serializer<Map<Long, TaovBattleData>> SER = SerializeUtils.ofMap(
      SerializeUtils.LONG, SerializeUtils.of(TaovBattleData::serialize, TaovBattleData::deserialize)
   );

   public TaovBattleData get(long id) {
      return (TaovBattleData)this.map.get(id);
   }

   public TaovBattleData getOrCreate(long id) {
      return (TaovBattleData)this.map.get(id);
   }

   public void put(long id, TaovBattleData battleInfo) {
      this.map.put(id, battleInfo);
      this.m_77762_();
   }

   public TaovBattleData remove(long id) {
      TaovBattleData old = (TaovBattleData)this.map.remove(id);
      if (old != null) {
         this.m_77762_();
      }

      return old;
   }

   public boolean contains(long id) {
      return this.map.containsKey(id);
   }

   public Long2ObjectOpenHashMap<TaovBattleData> getMap() {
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

   private static TaovBattleStorage deserialize(@NotNull CompoundTag tag) {
      TaovBattleStorage data = new TaovBattleStorage();
      data.map.putAll((Map)SER.deserialize(tag.m_128469_("map")));
      return data;
   }

   public static TaovBattleStorage get(ServerLevel level) {
      return (TaovBattleStorage)level.m_8895_().m_164861_(TaovBattleStorage::deserialize, TaovBattleStorage::new, "taov_core_battle_storage");
   }
}
