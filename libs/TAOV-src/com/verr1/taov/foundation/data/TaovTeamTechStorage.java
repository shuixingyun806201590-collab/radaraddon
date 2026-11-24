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

public class TaovTeamTechStorage extends SavedData {
   public static final String DATA_NAME = "taov_core_tech_tree_storage";
   private final Object2ObjectOpenHashMap<String, TaovTeamTechTreeData> map = new Object2ObjectOpenHashMap();
   private static final Serializer<Map<String, TaovTeamTechTreeData>> SER = SerializeUtils.ofMap(SerializeUtils.STRING, TaovTeamTechTreeData.SER);

   public TaovTeamTechTreeData get(String id) {
      return (TaovTeamTechTreeData)this.map.get(id);
   }

   public TaovTeamTechTreeData getOrCreate(String id) {
      TaovTeamTechTreeData data = (TaovTeamTechTreeData)this.map.get(id);
      if (data == null) {
         data = TaovTeamTechTreeData.getDefault();
         this.put(id, data);
      }

      return data;
   }

   public void put(String id, TaovTeamTechTreeData playerInfo) {
      this.map.put(id, playerInfo);
      this.m_77762_();
   }

   public TaovTeamTechTreeData remove(String id) {
      TaovTeamTechTreeData old = (TaovTeamTechTreeData)this.map.remove(id);
      if (old != null) {
         this.m_77762_();
      }

      return old;
   }

   public boolean contains(String id) {
      return this.map.containsKey(id);
   }

   public Object2ObjectOpenHashMap<String, TaovTeamTechTreeData> getMap() {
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
      tag.m_128365_("team_tech_trees", SER.serialize(this.map));
      return tag;
   }

   private static TaovTeamTechStorage deserialize(@NotNull CompoundTag tag) {
      TaovTeamTechStorage data = new TaovTeamTechStorage();
      data.map.putAll((Map)SER.deserialize(tag.m_128469_("team_tech_trees")));
      return data;
   }

   public static TaovTeamTechStorage get(ServerLevel level) {
      return (TaovTeamTechStorage)level.m_8895_().m_164861_(TaovTeamTechStorage::deserialize, TaovTeamTechStorage::new, "taov_core_tech_tree_storage");
   }
}
