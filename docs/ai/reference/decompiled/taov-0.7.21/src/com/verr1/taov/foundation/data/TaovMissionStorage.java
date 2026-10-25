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

public class TaovMissionStorage extends SavedData {
   public static final String DATA_NAME = "taov_core_mission_storage";
   private final Object2ObjectOpenHashMap<String, TaovMissionData> map = new Object2ObjectOpenHashMap();
   private static final Serializer<Map<String, TaovMissionData>> SER = SerializeUtils.ofMap(SerializeUtils.STRING, TaovMissionData.SER);

   public TaovMissionData get(String id) {
      return (TaovMissionData)this.map.get(id);
   }

   public TaovMissionData getOrCreate(String id) {
      TaovMissionData data = (TaovMissionData)this.map.get(id);
      if (data == null) {
         data = TaovMissionData.getDefault();
         this.put(id, data);
      }

      return data;
   }

   public void put(String id, TaovMissionData playerInfo) {
      this.map.put(id, playerInfo);
      this.m_77762_();
   }

   public TaovMissionData remove(String id) {
      TaovMissionData old = (TaovMissionData)this.map.remove(id);
      if (old != null) {
         this.m_77762_();
      }

      return old;
   }

   public boolean contains(String id) {
      return this.map.containsKey(id);
   }

   public Object2ObjectOpenHashMap<String, TaovMissionData> getMap() {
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
      tag.m_128365_("team_missions", SER.serialize(this.map));
      return tag;
   }

   private static TaovMissionStorage deserialize(@NotNull CompoundTag tag) {
      TaovMissionStorage data = new TaovMissionStorage();
      data.map.putAll((Map)SER.deserialize(tag.m_128469_("team_missions")));
      return data;
   }

   public static TaovMissionStorage get(ServerLevel level) {
      return (TaovMissionStorage)level.m_8895_().m_164861_(TaovMissionStorage::deserialize, TaovMissionStorage::new, "taov_core_mission_storage");
   }
}
