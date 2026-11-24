package com.verr1.taov.util;

public class TaovParseUtils {
   public static int tryParseInt(String s) {
      try {
         return Integer.parseInt(s);
      } catch (NumberFormatException var2) {
         return 0;
      }
   }
}
