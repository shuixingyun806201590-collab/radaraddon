package com.verr1.taov.foundation.data;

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

public class TaovShipInfoStorage extends SavedData {
   public static final String DATA_NAME = "taov_core_ship_info_storage";
   private final Long2ObjectOpenHashMap<TaovShipInfoData> map = new Long2ObjectOpenHashMap();
   private static final Serializer<Map<Long, TaovShipInfoData>> SER = SerializeUtils.ofMap(
      SerializeUtils.LONG, SerializeUtils.of(TaovShipInfoData::serialize, TaovShipInfoData::deserialize)
   );

   public TaovShipInfoData get(long id) {
      return (TaovShipInfoData)this.map.get(id);
   }

   public void put(long id, TaovShipInfoData shipInfo) {
      this.map.put(id, shipInfo);
      this.m_77762_();
   }

   public TaovShipInfoData remove(long id) {
      TaovShipInfoData old = (TaovShipInfoData)this.map.remove(id);
      if (old != null) {
         this.m_77762_();
      }

      return old;
   }

   public boolean contains(long id) {
      return this.map.containsKey(id);
   }

   public Long2ObjectOpenHashMap<TaovShipInfoData> getMap() {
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

   private static TaovShipInfoStorage deserialize(@NotNull CompoundTag tag) {
      TaovShipInfoStorage data = new TaovShipInfoStorage();
      data.map.putAll((Map)SER.deserialize(tag.m_128469_("map")));
      return data;
   }

   public static TaovShipInfoStorage get(ServerLevel level) {
      return (TaovShipInfoStorage)level.m_8895_().m_164861_(TaovShipInfoStorage::deserialize, TaovShipInfoStorage::new, "taov_core_ship_info_storage");
   }
}
