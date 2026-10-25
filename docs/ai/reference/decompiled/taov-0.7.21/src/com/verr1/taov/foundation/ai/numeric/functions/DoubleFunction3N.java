package com.verr1.taov.foundation.ai.numeric.functions;

public interface DoubleFunction3N {
   double[] applyUnsafe(double var1, double var3, double var5);

   int size();

   default double[] apply(double x, double y, double z) {
      double[] result = this.applyUnsafe(x, y, z);
      if (result != null && result.length == this.size()) {
         return result;
      } else {
         throw new IllegalStateException("DoubleFunction3N must return an array of length " + this.size());
      }
   }
}
