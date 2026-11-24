package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.ControlCraftServer;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap.Entry;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

public class TaovTradeInfoStorage extends SavedData {
   public static final String DATA_NAME = "taov_core_trade_info_storage";
   private static final String K_LIST = "Entries";
   private static final String K_ID = "Id";
   private static final String K_VAL = "Val";
   private static final String K_IDENTIFIER = "Identifier";
   private final Object2ObjectOpenHashMap<String, TaovTradeInfoData> map = new Object2ObjectOpenHashMap();
   private int identifier;

   public TaovTradeInfoStorage() {
      this(0);
   }

   public TaovTradeInfoStorage(int identifier) {
      this.identifier = identifier;
   }

   public int getIdentifier() {
      return this.identifier;
   }

   public void setIdentifier(int id) {
      if (this.identifier != id) {
         this.identifier = id;
         this.m_77762_();
      }
   }

   public void markDataUpdated() {
      this.identifier++;
      this.m_77762_();
   }

   public TaovTradeInfoData get(String item) {
      return (TaovTradeInfoData)this.map.get(item);
   }

   public void put(String item, TaovTradeInfoData tradeInfo) {
      this.map.put(item, tradeInfo);
      this.m_77762_();
   }

   public TaovTradeInfoData getOrCreate(String item) {
      TaovTradeInfoData data = (TaovTradeInfoData)this.map.get(item);
      if (data == null) {
         double phaseS = 2.0 * Math.random() * Math.PI;
         double rotS = 2.0 * Math.random() * Math.PI;
         double phaseC = 2.0 * Math.random() * Math.PI;
         double rotC = 2.0 * Math.random() * Math.PI;
         double phaseR = 2.0 * Math.random() * Math.PI;
         double rotR = 2.0 * Math.random() * Math.PI;
         data = new TaovTradeInfoData(phaseS, rotS, phaseC, rotC, phaseR, rotR);
         this.put(item, data);
      }

      return data;
   }

   public TaovTradeInfoData remove(String item) {
      TaovTradeInfoData old = (TaovTradeInfoData)this.map.remove(item);
      if (old != null) {
         this.m_77762_();
      }

      return old;
   }

   public boolean contains(String item) {
      return this.map.containsKey(item);
   }

   public Object2ObjectOpenHashMap<String, TaovTradeInfoData> getMap() {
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
      ObjectIterator var3 = this.map.object2ObjectEntrySet().iterator();

      while (var3.hasNext()) {
         Entry<String, TaovTradeInfoData> e = (Entry<String, TaovTradeInfoData>)var3.next();
         CompoundTag entry = new CompoundTag();
         entry.m_128359_("Id", (String)e.getKey());
         entry.m_128365_("Val", ((TaovTradeInfoData)e.getValue()).serialize());
         list.add(entry);
      }

      tag.m_128365_("Entries", list);
      tag.m_128405_("Identifier", this.identifier);
      return tag;
   }

   private static TaovTradeInfoStorage load(@NotNull CompoundTag tag) {
      int ident = tag.m_128441_("Identifier") ? tag.m_128451_("Identifier") : 0;
      TaovTradeInfoStorage data = new TaovTradeInfoStorage(ident);
      if (tag.m_128441_("Entries")) {
         ListTag list = tag.m_128437_("Entries", 10);

         for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.m_128728_(i);
            String key = entry.m_128461_("Id");
            CompoundTag valTag = entry.m_128469_("Val");
            TaovTradeInfoData value = TaovTradeInfoData.deserialize(valTag);
            if (value != null) {
               data.map.put(key, value);
            }
         }
      }

      if (tag.m_128441_("Identifier")) {
      }

      return data;
   }

   public static TaovTradeInfoStorage get(ServerLevel level) {
      return (TaovTradeInfoStorage)level.m_8895_().m_164861_(TaovTradeInfoStorage::load, TaovTradeInfoStorage::new, "taov_core_trade_info_storage");
   }
}
