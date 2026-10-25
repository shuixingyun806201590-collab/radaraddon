package com.verr1.taov.experimental_ai.debug;

public final class AirDebugLevels {
   public static final int TRACE = 0;
   public static final int DETAIL = 1;
   public static final int STATE = 2;
   public static final int EVENT = 3;

   private AirDebugLevels() {
   }

   public static int clamp(int level) {
      return Math.max(0, Math.min(3, level));
   }

   public static String nameOf(int level) {
      return switch (clamp(level)) {
         case 0 -> "trace";
         case 1 -> "detail";
         case 2 -> "state";
         case 3 -> "event";
         default -> "unknown";
      };
   }

   public static int parse(String raw) {
      if (raw == null) {
         return Integer.MIN_VALUE;
      } else {
         String var1 = raw.trim().toLowerCase();

         return switch (var1) {
            case "trace" -> 0;
            case "detail" -> 1;
            case "state" -> 2;
            case "event" -> 3;
            default -> Integer.MIN_VALUE;
         };
      }
   }

   public static String joinedIds() {
      return "trace, detail, state, event";
   }
}
