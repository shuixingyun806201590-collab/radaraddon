package com.verr1.taov.foundation.ai.numeric.functions;

public interface DoubleFunction1N {
   double[] applyUnsafe(double var1);

   int size();

   default double[] apply(double value) {
      double[] result = this.applyUnsafe(value);
      if (result != null && result.length == this.size()) {
         return result;
      } else {
         throw new IllegalStateException("DoubleFunction13 must return an array of length 3.");
      }
   }
}
