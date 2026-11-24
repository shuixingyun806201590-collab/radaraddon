package com.verr1.taov.experimental_ai.util;

public class Digest {
   private static final char[] BASE62 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz".toCharArray();
   private static final int LEN = 5;
   private static final long MOD = 916132832L;

   public static String digest(long value) {
      long x = mix64(value);
      long n = Long.remainderUnsigned(x, 916132832L);
      char[] out = new char[5];

      for (int i = 4; i >= 0; i--) {
         out[i] = BASE62[(int)(n % 62L)];
         n /= 62L;
      }

      return new String(out);
   }

   private static long mix64(long z) {
      z = (z ^ z >>> 33) * -49064778989728563L;
      z = (z ^ z >>> 33) * -4265267296055464877L;
      return z ^ z >>> 33;
   }
}
