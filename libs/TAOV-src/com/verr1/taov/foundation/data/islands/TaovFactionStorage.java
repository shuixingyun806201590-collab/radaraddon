package com.verr1.taov.foundation.data.islands;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.util.TaovTeamUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

public class TaovFactionStorage extends SavedData {
   public static final String DATA_NAME = "taov_core_faction_storage";
   private final Long2ObjectOpenHashMap<TaovFactionData> map = new Long2ObjectOpenHashMap();
   private static final Serializer<Map<Long, TaovFactionData>> SER = SerializeUtils.ofMap(
      SerializeUtils.LONG, SerializeUtils.of(TaovFactionData::serialize, TaovFactionData::deserialize)
   );

   public TaovFactionData get(long factionId) {
      return (TaovFactionData)this.map.get(factionId);
   }

   public TaovFactionData getOrCreate(long factionId) {
      TaovFactionData data = (TaovFactionData)this.map.get(factionId);
      if (data == null) {
         data = TaovFactionData.getDefault();
         this.put(factionId, data);
      }

      return data;
   }

   public void put(long factionId, TaovFactionData data) {
      this.map.put(factionId, data);
      this.m_77762_();
   }

   public TaovFactionData remove(long factionId) {
      TaovFactionData old = (TaovFactionData)this.map.remove(factionId);
      if (old != null) {
         this.m_77762_();
      }

      return old;
   }

   public boolean contains(long factionId) {
      return this.map.containsKey(factionId);
   }

   public Long2ObjectOpenHashMap<TaovFactionData> getMap() {
      return this.map;
   }

   public int size() {
      return this.map.size();
   }

   public void clearAll() {
      this.map.clear();
      this.m_77762_();
   }

   public void onServerStarted(ServerLevel level) {
      ObjectIterator var2 = this.map.values().iterator();

      while (var2.hasNext()) {
         TaovFactionData data = (TaovFactionData)var2.next();
         List<String> toRemove = new ArrayList<>();

         for (String key : data.playerRelations.keySet()) {
            if (TaovTeamUtils.isPlayerInAnyTeam(key, level)) {
               toRemove.add(key);
            }
         }

         for (String keyx : toRemove) {
            data.playerRelations.remove(keyx);
         }
      }
   }

   @NotNull
   public CompoundTag m_7176_(@NotNull CompoundTag tag) {
      tag.m_128365_("map", SER.serialize(this.map));
      return tag;
   }

   private static TaovFactionStorage deserialize(@NotNull CompoundTag tag) {
      TaovFactionStorage storage = new TaovFactionStorage();
      storage.map.putAll((Map)SER.deserialize(tag.m_128469_("map")));
      return storage;
   }

   public static TaovFactionStorage get(ServerLevel level) {
      return (TaovFactionStorage)level.m_8895_().m_164861_(TaovFactionStorage::deserialize, TaovFactionStorage::new, "taov_core_faction_storage");
   }
}
