package com.verr1.controlcraft.utils;

public class ParseUtils {
   public static boolean tryParseLongFilter(String s) {
      if (!s.isEmpty() && !s.equals("-")) {
         try {
            Long.parseLong(s);
            return true;
         } catch (NumberFormatException var2) {
            return false;
         }
      } else {
         return true;
      }
   }

   public static long tryParseLong(String s) {
      try {
         return Long.parseLong(s);
      } catch (NumberFormatException var2) {
         return 0L;
      }
   }

   public static boolean tryParseDoubleFilter(String s) {
      if (!s.isEmpty() && !s.equals("-")) {
         try {
            Double.parseDouble(s);
            return true;
         } catch (NumberFormatException var2) {
            return false;
         }
      } else {
         return true;
      }
   }

   public static boolean tryParseClampedDoubleFilter(String s, double threshold) {
      if (!s.isEmpty() && !s.equals("-")) {
         try {
            double d = Double.parseDouble(s);
            return Math.abs(d) < threshold;
         } catch (NumberFormatException var5) {
            return false;
         }
      } else {
         return true;
      }
   }

   public static double tryParseDouble(String s) {
      try {
         return Double.parseDouble(s);
      } catch (NumberFormatException var2) {
         return 0.0;
      }
   }
}
