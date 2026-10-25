package com.verr1.taov.items.economy_daily;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.util.TaovGUIUtil;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;

public record NewsArgs(String value, boolean translatable, List<NewsArgs> subs) {
   public static final int MAX_DEPTH = 4;
   public static final Serializer<NewsArgs> SER = SerializeUtils.of(NewsArgs::serialize, NewsArgs::deserialize);

   public NewsArgs(String value, boolean translatable, List<NewsArgs> subs) {
      value = value == null ? "" : value;
      subs = subs == null ? List.of() : List.copyOf(subs);
      this.value = value;
      this.translatable = translatable;
      this.subs = subs;
   }

   public static NewsArgs raw(String text) {
      return new NewsArgs(text, false, List.of());
   }

   public static NewsArgs raw(int value) {
      return raw(String.valueOf(value));
   }

   public static NewsArgs raw(long value) {
      return raw(String.valueOf(value));
   }

   public static NewsArgs raw(double value) {
      return raw(String.format("%.1f", value));
   }

   public static NewsArgs lang(String key) {
      return new NewsArgs(key, true, List.of());
   }

   public static NewsArgs lang(String key, NewsArgs... subs) {
      return new NewsArgs(key, true, List.of(subs));
   }

   public static NewsArgs lang(String key, List<NewsArgs> subs) {
      return new NewsArgs(key, true, subs);
   }

   public static NewsArgs island(String a) {
      return lang("taov_names.single", name(a));
   }

   public static NewsArgs island(String a, String b) {
      return lang("taov_names.dual", name(a), name(b));
   }

   public static NewsArgs faction(String a, String b) {
      return lang("taov_names.faction.dual", name(a), name(b));
   }

   public static NewsArgs fleet(String a, String b) {
      return lang("taov_names.fleet.dual", name(a), name(b));
   }

   public static NewsArgs name(String a) {
      return lang("taov_names." + a);
   }

   public static NewsArgs ship(String namespace, String name) {
      return lang("ship." + namespace + "." + name);
   }

   public static NewsArgs team(String team) {
      return raw(TaovGUIUtil.limitLength(team, 6));
   }

   public Component toComponent() {
      return this.toComponent(0);
   }

   private Component toComponent(int depth) {
      if (!this.translatable) {
         return Component.m_237113_(this.value);
      } else if (!this.subs.isEmpty() && depth < 4) {
         Object[] inner = new Object[this.subs.size()];

         for (int i = 0; i < this.subs.size(); i++) {
            inner[i] = this.subs.get(i).toComponent(depth + 1);
         }

         return Component.m_237110_(this.value, inner);
      } else {
         return Component.m_237115_(this.value);
      }
   }

   public CompoundTag serialize() {
      return this.serialize(0);
   }

   private CompoundTag serialize(int depth) {
      CompoundTag tag = CompoundTagBuilder.create()
         .withCompound("value", SerializeUtils.STRING.serialize(this.value))
         .withCompound("translatable", SerializeUtils.BOOLEAN.serialize(this.translatable))
         .build();
      if (!this.subs.isEmpty() && depth < 4) {
         ListTag list = new ListTag();

         for (NewsArgs sub : this.subs) {
            list.add(sub.serialize(depth + 1));
         }

         tag.m_128365_("subs", list);
      }

      return tag;
   }

   public static NewsArgs deserialize(CompoundTag tag) {
      return deserialize(tag, 0);
   }

   private static NewsArgs deserialize(CompoundTag tag, int depth) {
      String value = (String)SerializeUtils.STRING.deserialize(tag.m_128469_("value"));
      boolean translatable = (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("translatable"));
      List<NewsArgs> subs = new ArrayList<>();
      if (depth < 4 && tag.m_128425_("subs", 9)) {
         ListTag list = tag.m_128437_("subs", 10);

         for (int i = 0; i < list.size(); i++) {
            subs.add(deserialize(list.m_128728_(i), depth + 1));
         }
      }

      return new NewsArgs(value, translatable, subs);
   }
}
