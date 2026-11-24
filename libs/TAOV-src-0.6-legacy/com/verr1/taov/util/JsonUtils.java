package com.verr1.taov.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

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
}
