package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.ControlCraftServer;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap.Entry;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

public class TaovSafeSpotStorage extends SavedData {
   public static final String DATA_NAME = "taov_core_safe_spot_storage";
   private static final String K_LIST = "Entries";
   private static final String K_POS = "Pos";
   private static final String K_VAL = "Val";
   private final Long2ObjectOpenHashMap<TaovSafeSpotData> map = new Long2ObjectOpenHashMap();

   public TaovSafeSpotData get(BlockPos pos) {
      return (TaovSafeSpotData)this.map.get(pos.m_121878_());
   }

   public void put(BlockPos pos, TaovSafeSpotData region) {
      this.map.put(pos.m_121878_(), region);
      this.m_77762_();
   }

   public TaovSafeSpotData remove(BlockPos pos) {
      TaovSafeSpotData old = (TaovSafeSpotData)this.map.remove(pos.m_121878_());
      if (old != null) {
         this.m_77762_();
      }

      return old;
   }

   public boolean contains(BlockPos pos) {
      return this.map.containsKey(pos.m_121878_());
   }

   public Long2ObjectOpenHashMap<TaovSafeSpotData> getMap() {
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
      ListTag list = new ListTag();
      ObjectIterator var3 = this.map.long2ObjectEntrySet().iterator();

      while (var3.hasNext()) {
         Entry<TaovSafeSpotData> e = (Entry<TaovSafeSpotData>)var3.next();
         CompoundTag entry = new CompoundTag();
         entry.m_128356_("Pos", e.getLongKey());
         entry.m_128365_("Val", ((TaovSafeSpotData)e.getValue()).serialize());
         list.add(entry);
      }

      tag.m_128365_("Entries", list);
      return tag;
   }

   private static TaovSafeSpotStorage load(@NotNull CompoundTag tag) {
      TaovSafeSpotStorage data = new TaovSafeSpotStorage();
      if (tag.m_128441_("Entries")) {
         ListTag list = tag.m_128437_("Entries", 10);

         for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.m_128728_(i);
            long packedPos = entry.m_128454_("Pos");
            CompoundTag valTag = entry.m_128469_("Val");
            TaovSafeSpotData value = TaovSafeSpotData.deserialize(valTag);
            if (value != null) {
               data.map.put(packedPos, value);
            }
         }
      }

      return data;
   }

   public static TaovSafeSpotStorage get(ServerLevel level) {
      return (TaovSafeSpotStorage)level.m_8895_().m_164861_(TaovSafeSpotStorage::load, TaovSafeSpotStorage::new, "taov_core_safe_spot_storage");
   }
}
