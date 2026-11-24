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

public class TaovShipHelmPropertiesStorage extends SavedData {
   public static final String DATA_NAME = "taov_core_ship_helm_properties_storage";
   private final Long2ObjectOpenHashMap<TaovShipHelmPropertiesData> map = new Long2ObjectOpenHashMap();
   private static final Serializer<Map<Long, TaovShipHelmPropertiesData>> SER = SerializeUtils.ofMap(
      SerializeUtils.LONG, SerializeUtils.of(TaovShipHelmPropertiesData::serialize, TaovShipHelmPropertiesData::deserialize)
   );

   public TaovShipHelmPropertiesData get(long id) {
      return (TaovShipHelmPropertiesData)this.map.get(id);
   }

   public TaovShipHelmPropertiesData getOrCreate(long id) {
      TaovShipHelmPropertiesData data = (TaovShipHelmPropertiesData)this.map.get(id);
      if (data == null) {
         data = new TaovShipHelmPropertiesData(0);
         this.put(id, data);
      }

      return data;
   }

   public void put(long id, TaovShipHelmPropertiesData shipInfo) {
      this.map.put(id, shipInfo);
      this.m_77762_();
   }

   public void setFloaterNum(long id, int num) {
      ((TaovShipHelmPropertiesData)this.map.get(id)).floaterNum = num;
      this.m_77762_();
   }

   public void addFloaterNum(long id) {
      ((TaovShipHelmPropertiesData)this.map.get(id)).floaterNum++;
      this.m_77762_();
   }

   public void reduceFloaterNum(long id) {
      if (((TaovShipHelmPropertiesData)this.map.get(id)).floaterNum > 0) {
         ((TaovShipHelmPropertiesData)this.map.get(id)).floaterNum--;
         this.m_77762_();
      }
   }

   public TaovShipHelmPropertiesData remove(long id) {
      TaovShipHelmPropertiesData old = (TaovShipHelmPropertiesData)this.map.remove(id);
      if (old != null) {
         this.m_77762_();
      }

      return old;
   }

   public void createIfAbsence(long id) {
      if (!this.contains(id)) {
         this.put(id, new TaovShipHelmPropertiesData(0));
      }
   }

   public boolean contains(long id) {
      return this.map.containsKey(id);
   }

   public Long2ObjectOpenHashMap<TaovShipHelmPropertiesData> getMap() {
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

   private static TaovShipHelmPropertiesStorage deserialize(@NotNull CompoundTag tag) {
      TaovShipHelmPropertiesStorage data = new TaovShipHelmPropertiesStorage();
      data.map.putAll((Map)SER.deserialize(tag.m_128469_("map")));
      return data;
   }

   public static TaovShipHelmPropertiesStorage get(ServerLevel level) {
      return (TaovShipHelmPropertiesStorage)level.m_8895_()
         .m_164861_(TaovShipHelmPropertiesStorage::deserialize, TaovShipHelmPropertiesStorage::new, "taov_core_ship_helm_properties_storage");
   }
}
