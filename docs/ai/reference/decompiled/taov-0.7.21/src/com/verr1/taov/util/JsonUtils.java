package com.verr1.taov.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Locale;

public final class JsonUtils {
   private JsonUtils() {
   }

   public static int getInt(JsonObject o, String key, int def) {
      JsonElement e = o.get(key);
      return e == null ? def : e.getAsInt();
   }

   public static double getDouble(JsonObject o, String key, double def) {
      JsonElement e = o.get(key);
      return e == null ? def : e.getAsDouble();
   }

   public static boolean getBool(JsonObject o, String key, boolean def) {
      JsonElement e = o.get(key);
      return e == null ? def : e.getAsBoolean();
   }

   public static String getString(JsonObject o, String key, String def) {
      JsonElement e = o.get(key);
      return e == null ? def : e.getAsString();
   }

   public static <E extends Enum<E>> E getEnum(JsonObject o, String key, Class<E> enumClass, E def) {
      JsonElement e = o.get(key);
      if (e == null) {
         return def;
      } else {
         try {
            return Enum.valueOf(enumClass, e.getAsString().toUpperCase(Locale.ROOT));
         } catch (IllegalArgumentException var6) {
            return def;
         }
      }
   }
}
