package com.verr1.controlcraft.content.links.computer.lua;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.EndTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

public class LuaNbtSerializer {
   public static Tag serialize(Object obj) {
      if (obj == null) {
         return EndTag.f_128534_;
      } else if (obj instanceof String str) {
         return StringTag.m_129297_(str);
      } else if (obj instanceof Double d) {
         return DoubleTag.m_128500_(d);
      } else if (obj instanceof Integer i) {
         return IntTag.m_128679_(i);
      } else if (obj instanceof Boolean b) {
         return ByteTag.m_128266_((byte)(b ? 1 : 0));
      } else if (obj instanceof Float f) {
         return FloatTag.m_128566_(f);
      } else if (obj instanceof Long l) {
         return LongTag.m_128882_(l);
      } else if (!(obj instanceof Byte) && !(obj instanceof Short)) {
         if (obj instanceof Map<?, ?> map) {
            CompoundTag compound = new CompoundTag();

            for (Entry<?, ?> entry : map.entrySet()) {
               String key = String.valueOf(entry.getKey());
               Tag valueTag = serialize(entry.getValue());
               if (valueTag != EndTag.f_128534_) {
                  compound.m_128365_(key, valueTag);
               }
            }

            return compound;
         } else if (obj instanceof List<?> list) {
            ListTag listTag = new ListTag();

            for (Object item : list) {
               Tag itemTag = serialize(item);
               if (itemTag != EndTag.f_128534_) {
                  listTag.add(itemTag);
               }
            }

            return listTag;
         } else {
            return StringTag.m_129297_(obj.toString());
         }
      } else {
         return IntTag.m_128679_(((Number)obj).intValue());
      }
   }

   public static Object deserialize(Tag tag) {
      if (tag == null || tag instanceof EndTag) {
         return null;
      } else if (tag instanceof StringTag strTag) {
         return strTag.m_7916_();
      } else if (tag instanceof NumericTag numTag) {
         if (tag instanceof DoubleTag) {
            return numTag.m_7061_();
         } else if (tag instanceof IntTag) {
            return numTag.m_7047_();
         } else if (tag instanceof ByteTag) {
            return numTag.m_7063_() != 0;
         } else if (tag instanceof FloatTag) {
            return numTag.m_7057_();
         } else {
            return tag instanceof LongTag ? numTag.m_7046_() : numTag.m_7061_();
         }
      } else if (tag instanceof CompoundTag compound) {
         Map<String, Object> map = new HashMap<>();

         for (String key : compound.m_128431_()) {
            map.put(key, deserialize(compound.m_128423_(key)));
         }

         return map;
      } else if (!(tag instanceof ListTag list)) {
         return tag.m_7916_();
      } else {
         List<Object> javaList = new ArrayList<>();

         for (Tag item : list) {
            javaList.add(deserialize(item));
         }

         return javaList;
      }
   }
}
