package com.verr1.taov.foundation.ai.numeric.functions;

public interface DoubleFunction2N {
   double[] applyUnsafe(double var1, double var3);

   int size();

   default double[] apply(double x, double y) {
      double[] result = this.applyUnsafe(x, y);
      if (result != null && result.length == this.size()) {
         return result;
      } else {
         throw new IllegalStateException("DoubleFunction13 must return an array of length " + this.size());
      }
   }
}
