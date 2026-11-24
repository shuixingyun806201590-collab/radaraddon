package com.verr1.taov.items.economy_daily;

import it.unimi.dsi.fastutil.objects.Object2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import it.unimi.dsi.fastutil.objects.Object2DoubleMap.Entry;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

public final class PricingField {
   private final ObjectArrayList<String> keyOrder = new ObjectArrayList();
   private final Object2ObjectOpenHashMap<String, Object2DoubleOpenHashMap<BlockPos>> groups = new Object2ObjectOpenHashMap();

   public Object2DoubleOpenHashMap<BlockPos> group(String key) {
      Objects.requireNonNull(key, "key");
      Object2DoubleOpenHashMap<BlockPos> m = (Object2DoubleOpenHashMap<BlockPos>)this.groups.get(key);
      if (m != null) {
         return m;
      } else {
         this.keyOrder.add(key);
         m = new Object2DoubleOpenHashMap();
         this.groups.put(key, m);
         return m;
      }
   }

   public void putGroup(String key, Object2DoubleOpenHashMap<BlockPos> newGroup) {
      Objects.requireNonNull(key, "key");
      Objects.requireNonNull(newGroup, "newGroup");
      if (!this.groups.containsKey(key)) {
         this.keyOrder.add(key);
      }

      this.groups.put(key, newGroup);
   }

   public int keyCount() {
      return this.keyOrder.size();
   }

   public String keyAt(int index) {
      return index >= 0 && index < this.keyOrder.size() ? (String)this.keyOrder.get(index) : null;
   }

   public Object2DoubleOpenHashMap<BlockPos> groupAt(int index) {
      String key = this.keyAt(index);
      return key == null ? null : (Object2DoubleOpenHashMap)this.groups.get(key);
   }

   public int posCountAt(int index) {
      Object2DoubleOpenHashMap<BlockPos> m = this.groupAt(index);
      return m == null ? 0 : m.size();
   }

   public int posCountOf(String key) {
      Object2DoubleOpenHashMap<BlockPos> m = (Object2DoubleOpenHashMap<BlockPos>)this.groups.get(key);
      return m == null ? 0 : m.size();
   }

   public boolean remove(String key) {
      if (!this.groups.containsKey(key)) {
         return false;
      } else {
         this.groups.remove(key);
         this.keyOrder.remove(key);
         return true;
      }
   }

   public void writeToBuf(FriendlyByteBuf buf) {
      buf.m_130130_(this.keyOrder.size());

      for (int i = 0; i < this.keyOrder.size(); i++) {
         String key = (String)this.keyOrder.get(i);
         buf.m_130070_(key);
         Object2DoubleOpenHashMap<BlockPos> map = (Object2DoubleOpenHashMap<BlockPos>)this.groups.get(key);
         if (map == null) {
            buf.m_130130_(0);
         } else {
            buf.m_130130_(map.size());
            ObjectIterator var5 = map.object2DoubleEntrySet().iterator();

            while (var5.hasNext()) {
               Entry<BlockPos> e = (Entry<BlockPos>)var5.next();
               buf.m_130064_((BlockPos)e.getKey());
               buf.writeDouble(e.getDoubleValue());
            }
         }
      }
   }

   public static PricingField readFromBuf(FriendlyByteBuf buf) {
      PricingField field = new PricingField();
      int kCount = buf.m_130242_();

      for (int i = 0; i < kCount; i++) {
         String key = buf.m_130277_();
         int n = buf.m_130242_();
         Object2DoubleOpenHashMap<BlockPos> map = new Object2DoubleOpenHashMap(n);

         for (int j = 0; j < n; j++) {
            BlockPos pos = buf.m_130135_();
            double price = buf.readDouble();
            map.put(pos, price);
         }

         field.putGroup(key, map);
      }

      return field;
   }
}
