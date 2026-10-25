package com.verr1.taov.foundation.ship_summarizer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.nbt.CollectionTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

public final class NbtPathResolver {
   private static final Pattern SEGMENT = Pattern.compile("^([^\\[\\]]+)((?:\\[\\d+])*)$");
   private static final Pattern INDEX = Pattern.compile("\\[(\\d+)]");

   @Nullable
   public static Tag resolve(CompoundTag root, String path) {
      Tag cur = root;
      String[] compound = path.split("\\.");
      int var4 = compound.length;
      int var5 = 0;

      while (var5 < var4) {
         String raw = compound[var5];
         Matcher segment = SEGMENT.matcher(raw);
         if (!segment.matches()) {
            return null;
         }

         String name = segment.group(1);

         while (cur instanceof CompoundTag) {
            CompoundTag compoundx = (CompoundTag)cur;
            if (compoundx.m_128441_(name) || !compoundx.m_128441_("value")) {
               break;
            }

            cur = compoundx.m_128423_("value");
         }

         if (cur instanceof CompoundTag compoundx && compoundx.m_128441_(name)) {
            cur = compoundx.m_128423_(name);
            Matcher index = INDEX.matcher(segment.group(2));

            while (index.find()) {
               int i = Integer.parseInt(index.group(1));
               if (!(cur instanceof ListTag list) || i >= list.size()) {
                  return null;
               }

               cur = list.get(i);
            }

            var5++;
            continue;
         }

         return null;
      }

      while (cur instanceof CompoundTag) {
         CompoundTag compoundx = (CompoundTag)cur;
         if (compoundx.m_128440_() != 1 || !compoundx.m_128441_("value")) {
            break;
         }

         cur = compoundx.m_128423_("value");
      }

      return cur;
   }

   public static JsonElement toJson(@Nullable Tag tag) {
      if (tag == null) {
         return JsonNull.INSTANCE;
      } else if (tag instanceof CompoundTag compound) {
         JsonObject obj = new JsonObject();

         for (String key : compound.m_128431_()) {
            obj.add(key, toJson(compound.m_128423_(key)));
         }

         return obj;
      } else if (!(tag instanceof CollectionTag<?> list)) {
         if (tag instanceof FloatTag || tag instanceof DoubleTag) {
            return new JsonPrimitive(((NumericTag)tag).m_7061_());
         } else if (tag instanceof NumericTag numeric) {
            return new JsonPrimitive(numeric.m_7046_());
         } else {
            return tag instanceof StringTag string ? new JsonPrimitive(string.m_7916_()) : new JsonPrimitive(tag.m_7916_());
         }
      } else {
         JsonArray arr = new JsonArray();

         for (Tag element : list) {
            arr.add(toJson(element));
         }

         return arr;
      }
   }

   private NbtPathResolver() {
   }
}
